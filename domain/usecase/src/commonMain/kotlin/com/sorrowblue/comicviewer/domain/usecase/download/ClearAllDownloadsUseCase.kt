/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.download

import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.download.DownloadStatus
import com.sorrowblue.comicviewer.domain.repository.BookPageRepository
import com.sorrowblue.comicviewer.domain.repository.DownloadRepository
import com.sorrowblue.comicviewer.domain.repository.download.DownloadFileStorage
import com.sorrowblue.comicviewer.domain.repository.download.DownloadManager
import com.sorrowblue.comicviewer.domain.usecase.OneShotUseCase
import com.sorrowblue.comicviewer.domain.usecase.runCatchingCancellable
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import logcat.LogPriority
import logcat.asLog
import logcat.logcat

/**
 * Cancels active downloads and removes all downloaded local files and task records.
 */
abstract class ClearAllDownloadsUseCase : OneShotUseCase<Unit, Unit, Unit>()

@Inject
@ContributesBinding(AppScope::class)
internal class ClearAllDownloadsUseCaseImpl(
    private val downloadManager: DownloadManager,
    private val downloadFileStorage: DownloadFileStorage,
    private val downloadRepository: DownloadRepository,
    private val bookPageRepository: BookPageRepository,
) : ClearAllDownloadsUseCase() {

    override suspend fun run(request: Unit): Resource<Unit, Unit> = runCatchingCancellable {
        downloadManager.cancelAll()
        val bookshelfIds = downloadRepository
            .findByStatuses(DownloadStatus.entries.toSet())
            .map { it.bookshelfId }
            .distinct()
        bookshelfIds.forEach { bookshelfId ->
            bookPageRepository.closeReadersFor(bookshelfId)
        }
        downloadFileStorage.deleteAll()
        downloadRepository.deleteAll()
    }.fold(
        onSuccess = { Resource.Success(Unit) },
        onFailure = {
            logcat(LogPriority.ERROR) { it.asLog() }
            Resource.Error(Unit)
        },
    )
}
