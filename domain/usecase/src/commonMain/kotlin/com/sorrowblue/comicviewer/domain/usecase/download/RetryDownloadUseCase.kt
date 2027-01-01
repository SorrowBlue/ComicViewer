/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.download

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.download.DownloadStatus
import com.sorrowblue.comicviewer.domain.repository.DownloadRepository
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
 * Re-queues a failed or cancelled download task and schedules queue execution.
 */
abstract class RetryDownloadUseCase : OneShotUseCase<RetryDownloadUseCase.Request, Unit, Unit>() {

    /**
     * Request identifying the task to retry.
     */
    data class Request(val sourceBookshelfId: BookshelfId, val sourcePath: String)
}

@Inject
@ContributesBinding(AppScope::class)
internal class RetryDownloadUseCaseImpl(
    private val downloadRepository: DownloadRepository,
    private val downloadManager: DownloadManager,
) : RetryDownloadUseCase() {

    override suspend fun run(request: Request): Resource<Unit, Unit> = runCatchingCancellable {
        val existing = downloadRepository.findBySource(
            request.sourceBookshelfId,
            request.sourcePath,
        ) ?: return@runCatchingCancellable
        if (existing.status == DownloadStatus.FAILED ||
            existing.status == DownloadStatus.CANCELLED
        ) {
            downloadRepository.updateStatus(
                bookshelfId = request.sourceBookshelfId,
                filePath = request.sourcePath,
                status = DownloadStatus.QUEUED,
                errorMessage = null,
            )
            downloadManager.enqueue()
        }
    }.fold(
        onSuccess = { Resource.Success(Unit) },
        onFailure = {
            logcat(LogPriority.ERROR) { it.asLog() }
            Resource.Error(Unit)
        },
    )
}
