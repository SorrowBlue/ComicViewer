/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.download

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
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
 * Deletes the local downloaded copy and task entry for a single book without deleting the source
 * book metadata or reading history.
 */
abstract class DeleteDownloadedBookUseCase :
    OneShotUseCase<DeleteDownloadedBookUseCase.Request, Unit, Unit>() {

    /**
     * Request identifying the source book whose downloaded copy should be removed.
     */
    data class Request(val bookshelfId: BookshelfId, val filePath: String)
}

@Inject
@ContributesBinding(AppScope::class)
internal class DeleteDownloadedBookUseCaseImpl(
    private val downloadRepository: DownloadRepository,
    private val downloadFileStorage: DownloadFileStorage,
    private val bookPageRepository: BookPageRepository,
) : DeleteDownloadedBookUseCase() {

    override suspend fun run(request: Request): Resource<Unit, Unit> = runCatchingCancellable {
        val _ = downloadRepository.findBySource(
            request.bookshelfId,
            request.filePath,
        ) ?: return@runCatchingCancellable
        val localPath = downloadFileStorage.resolveLocalPath(request.bookshelfId, request.filePath)
        bookPageRepository.closeReadersFor(request.bookshelfId, request.filePath)
        downloadFileStorage.deletePathAndPruneEmptyParents(localPath)
        downloadRepository.deleteBySource(request.bookshelfId, request.filePath)
    }.fold(
        onSuccess = { Resource.Success(Unit) },
        onFailure = {
            logcat(LogPriority.ERROR) { it.asLog() }
            Resource.Error(Unit)
        },
    )
}
