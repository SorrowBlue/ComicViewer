/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.download

import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.repository.DownloadRepository
import com.sorrowblue.comicviewer.domain.repository.download.DownloadFileStorage
import com.sorrowblue.comicviewer.domain.repository.download.DownloadManager
import com.sorrowblue.comicviewer.domain.usecase.OneShotUseCase
import com.sorrowblue.comicviewer.domain.usecase.runCatchingCancellable
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.first
import logcat.LogPriority
import logcat.asLog
import logcat.logcat

/**
 * Recovers interrupted download tasks after process termination by resetting stale `DOWNLOADING`
 * rows back to `QUEUED`, cleaning up orphaned `.part` artifacts, and resuming queue execution
 * when pending tasks remain.
 */
abstract class RecoverDownloadsUseCase : OneShotUseCase<Unit, Int, Unit>()

@Inject
@ContributesBinding(AppScope::class)
internal class RecoverDownloadsUseCaseImpl(
    private val downloadRepository: DownloadRepository,
    private val downloadFileStorage: DownloadFileStorage,
    private val downloadManager: DownloadManager,
) : RecoverDownloadsUseCase() {

    override suspend fun run(request: Unit): Resource<Int, Unit> = runCatchingCancellable {
        if (downloadManager.isRunning().first()) {
            return@runCatchingCancellable 0
        }
        val recoveredCount = downloadRepository.resetDownloadingToQueued()
        downloadFileStorage.cleanupOrphanedPartFiles()
        if (recoveredCount > 0 || downloadRepository.findNextQueued() != null) {
            downloadManager.enqueue()
        }
        recoveredCount
    }.fold(
        onSuccess = { Resource.Success(it) },
        onFailure = {
            logcat(LogPriority.ERROR) { it.asLog() }
            Resource.Error(Unit)
        },
    )
}
