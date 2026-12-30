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
 * Cancels either a single download task or all queued/active download tasks.
 */
abstract class CancelDownloadUseCase : OneShotUseCase<CancelDownloadUseCase.Request, Unit, Unit>() {

    /**
     * Request variants for [CancelDownloadUseCase].
     */
    sealed interface Request

    /**
     * Cancels a single download task identified by its source book coordinates.
     */
    data class TaskRequest(val sourceBookshelfId: BookshelfId, val sourcePath: String) : Request

    /**
     * Cancels all queued and downloading tasks and stops background execution.
     */
    data object AllRequest : Request
}

@Inject
@ContributesBinding(AppScope::class)
internal class CancelDownloadUseCaseImpl(
    private val downloadRepository: DownloadRepository,
    private val downloadManager: DownloadManager,
) : CancelDownloadUseCase() {

    override suspend fun run(request: Request): Resource<Unit, Unit> = runCatchingCancellable {
        when (request) {
            is TaskRequest -> {
                downloadRepository.updateStatus(
                    bookshelfId = request.sourceBookshelfId,
                    filePath = request.sourcePath,
                    status = DownloadStatus.CANCELLED,
                    errorMessage = null,
                )
            }

            AllRequest -> {
                val activeTasks = downloadRepository.findByStatuses(
                    setOf(DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING),
                )
                activeTasks.forEach { task ->
                    downloadRepository.updateStatus(
                        bookshelfId = task.bookshelfId,
                        filePath = task.filePath,
                        status = DownloadStatus.CANCELLED,
                        errorMessage = null,
                    )
                }
                downloadManager.cancelAll()
            }
        }
    }.fold(
        onSuccess = { Resource.Success(Unit) },
        onFailure = {
            logcat(LogPriority.ERROR) { it.asLog() }
            Resource.Error(Unit)
        },
    )
}
