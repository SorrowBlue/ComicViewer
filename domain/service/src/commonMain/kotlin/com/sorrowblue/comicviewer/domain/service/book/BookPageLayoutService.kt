/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.service.book

import com.sorrowblue.comicviewer.domain.model.book.BookPage
import com.sorrowblue.comicviewer.domain.model.book.PageAspectRatio
import com.sorrowblue.comicviewer.domain.model.book.SplitPart
import com.sorrowblue.comicviewer.domain.model.settings.BookSettings
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject

/**
 * Stateless domain service that builds comic page layouts for single, spread, and split display modes.
 */
interface BookPageLayoutService {

    /**
     * Builds the list of [BookPage] items from total page count, format setting, and known aspect ratios.
     *
     * @param totalPageCount Total number of pages in the book.
     * @param pageFormat Page display format setting.
     * @param isCompactWindow Whether the current window is compact (resolves [BookSettings.PageFormat.Auto]).
     * @param aspectRatios Measured aspect ratios keyed by zero-based page index.
     * @return Ordered list of [BookPage] items.
     */
    fun buildPages(
        totalPageCount: Int,
        pageFormat: BookSettings.PageFormat,
        isCompactWindow: Boolean,
        aspectRatios: Map<Int, PageAspectRatio> = emptyMap(),
    ): List<BookPage>
}

@Inject
@ContributesBinding(AppScope::class)
internal class BookPageLayoutServiceImpl : BookPageLayoutService {

    override fun buildPages(
        totalPageCount: Int,
        pageFormat: BookSettings.PageFormat,
        isCompactWindow: Boolean,
        aspectRatios: Map<Int, PageAspectRatio>,
    ): List<BookPage> {
        if (totalPageCount <= 0) return emptyList()

        val effectiveFormat = when (pageFormat) {
            BookSettings.PageFormat.Auto -> if (isCompactWindow) {
                BookSettings.PageFormat.Split
            } else {
                BookSettings.PageFormat.Spread
            }

            else -> pageFormat
        }

        return when (effectiveFormat) {
            BookSettings.PageFormat.Default -> List(totalPageCount) { BookPage.Single(index = it) }

            BookSettings.PageFormat.Split -> buildSplitPages(totalPageCount, aspectRatios)

            BookSettings.PageFormat.Spread,
            BookSettings.PageFormat.Auto,
            -> buildSpreadPages(totalPageCount, aspectRatios)
        }
    }

    private fun buildSplitPages(
        totalPageCount: Int,
        aspectRatios: Map<Int, PageAspectRatio>,
    ): List<BookPage> = buildList(totalPageCount) {
        for (index in 0 until totalPageCount) {
            when (aspectRatios[index]) {
                null -> add(BookPage.Single(index = index, isPendingSplitCheck = true))

                PageAspectRatio.Portrait -> add(BookPage.Single(index = index))

                PageAspectRatio.Landscape -> {
                    add(BookPage.Split(index = index, part = SplitPart.Right))
                    add(BookPage.Split(index = index, part = SplitPart.Left))
                }
            }
        }
    }

    private fun buildSpreadPages(
        totalPageCount: Int,
        aspectRatios: Map<Int, PageAspectRatio>,
    ): List<BookPage> = buildList(totalPageCount) {
        var page = 0
        while (page < totalPageCount) {
            val r1 = aspectRatios[page]
            when {
                page == 0 || r1 == PageAspectRatio.Landscape || page + 1 >= totalPageCount -> {
                    add(BookPage.Single(index = page))
                    page += 1
                }

                r1 == PageAspectRatio.Portrait &&
                    aspectRatios[page + 1] == PageAspectRatio.Portrait -> {
                    add(BookPage.Spread(index = page, nextIndex = page + 1))
                    page += 2
                }

                else -> {
                    add(BookPage.Single(index = page))
                    add(BookPage.Single(index = page + 1))
                    page += 2
                }
            }
        }
    }
}
