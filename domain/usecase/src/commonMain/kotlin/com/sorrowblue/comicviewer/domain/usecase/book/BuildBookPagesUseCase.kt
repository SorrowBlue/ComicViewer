/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.book

import com.sorrowblue.comicviewer.domain.model.book.BookPage
import com.sorrowblue.comicviewer.domain.model.book.PageAspectRatio
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.settings.BookSettings
import com.sorrowblue.comicviewer.domain.service.book.BookPageLayoutService
import com.sorrowblue.comicviewer.domain.usecase.OneShotUseCase
import com.sorrowblue.comicviewer.domain.usecase.runCatchingCancellable
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject

/**
 * Use case that builds the ordered list of [BookPage] items for a comic book.
 */
abstract class BuildBookPagesUseCase :
    OneShotUseCase<BuildBookPagesUseCase.Request, List<BookPage>, Unit>() {

    /**
     * Request parameters for building the page list.
     *
     * @property totalPageCount Total number of pages in the book.
     * @property pageFormat Page display format setting.
     * @property isCompactWindow Whether the current window is compact (e.g., smartphones).
     * @property aspectRatios Measured aspect ratios keyed by zero-based page index.
     */
    data class Request(
        val totalPageCount: Int,
        val pageFormat: BookSettings.PageFormat,
        val isCompactWindow: Boolean,
        val aspectRatios: Map<Int, PageAspectRatio> = emptyMap(),
    )
}

@Inject
@ContributesBinding(AppScope::class)
internal class BuildBookPagesUseCaseImpl(private val service: BookPageLayoutService) :
    BuildBookPagesUseCase() {

    override suspend fun run(request: Request): Resource<List<BookPage>, Unit> =
        runCatchingCancellable {
            service.buildPages(
                totalPageCount = request.totalPageCount,
                pageFormat = request.pageFormat,
                isCompactWindow = request.isCompactWindow,
                aspectRatios = request.aspectRatios,
            )
        }.fold(
            onSuccess = { Resource.Success(it) },
            onFailure = { Resource.Error(Unit) },
        )
}
