/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.download

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.download.DownloadTask
import com.sorrowblue.comicviewer.domain.repository.DownloadRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow

/**
 * Observes the download task status for a single remote source book.
 */
interface ObserveBookDownloadTaskUseCase {
    /**
     * Returns a [Flow] emitting the download task for ([bookshelfId], [path]), or `null` if none exists.
     */
    operator fun invoke(bookshelfId: BookshelfId, path: String): Flow<DownloadTask?>
}

@Inject
@ContributesBinding(AppScope::class)
internal class ObserveBookDownloadTaskUseCaseImpl(
    private val downloadRepository: DownloadRepository,
) : ObserveBookDownloadTaskUseCase {
    override fun invoke(bookshelfId: BookshelfId, path: String): Flow<DownloadTask?> =
        downloadRepository.observeBySource(bookshelfId, path)
}
