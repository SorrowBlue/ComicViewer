/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.download

import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.repository.BookPageRepository
import com.sorrowblue.comicviewer.domain.repository.DownloadRepository
import com.sorrowblue.comicviewer.domain.repository.download.DownloadFileStorage
import com.sorrowblue.comicviewer.domain.usecase.OneShotUseCase
import com.sorrowblue.comicviewer.domain.usecase.runCatchingCancellable
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import logcat.LogPriority
import logcat.asLog
import logcat.logcat

/**
 * Deletes local copies and download tasks for all completed downloads whose books are fully read.
 */
abstract class DeleteCompletedDownloadsUseCase : OneShotUseCase<Unit, Int, Unit>()

@Inject
@ContributesBinding(AppScope::class)
internal class DeleteCompletedDownloadsUseCaseImpl(
    private val downloadRepository: DownloadRepository,
    private val downloadFileStorage: DownloadFileStorage,
    private val bookPageRepository: BookPageRepository,
) : DeleteCompletedDownloadsUseCase() {

    override suspend fun run(request: Unit): Resource<Int, Unit> = runCatchingCancellable {
        val completedRead = downloadRepository.findCompletedReadTasks()
        completedRead.forEach { task ->
            val localPath = downloadFileStorage.resolveLocalPath(task.bookshelfId, task.filePath)
            bookPageRepository.closeReadersFor(task.bookshelfId, task.filePath)
            downloadFileStorage.deletePathAndPruneEmptyParents(localPath)
            downloadRepository.deleteBySource(task.bookshelfId, task.filePath)
        }
        completedRead.size
    }.fold(
        onSuccess = { Resource.Success(it) },
        onFailure = {
            logcat(LogPriority.ERROR) { it.asLog() }
            Resource.Error(Unit)
        },
    )
}
