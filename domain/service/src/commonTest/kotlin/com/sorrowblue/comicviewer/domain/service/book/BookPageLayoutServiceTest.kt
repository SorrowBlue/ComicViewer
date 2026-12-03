/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.service.book

import com.sorrowblue.comicviewer.domain.model.book.BookPage
import com.sorrowblue.comicviewer.domain.model.book.PageAspectRatio
import com.sorrowblue.comicviewer.domain.model.book.SplitPart
import com.sorrowblue.comicviewer.domain.model.settings.BookSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BookPageLayoutServiceTest {

    private val service = BookPageLayoutServiceImpl()

    @Test
    fun buildPagesWithZeroOrNegativeCountReturnsEmptyList() {
        assertTrue(service.buildPages(0, BookSettings.PageFormat.Default, false).isEmpty())
        assertTrue(service.buildPages(-1, BookSettings.PageFormat.Spread, false).isEmpty())
    }

    @Test
    fun buildPagesDefaultFormatReturnsSinglePages() {
        val pages = service.buildPages(
            totalPageCount = 3,
            pageFormat = BookSettings.PageFormat.Default,
            isCompactWindow = false,
            aspectRatios = mapOf(
                0 to PageAspectRatio.Landscape,
                1 to PageAspectRatio.Portrait,
                2 to PageAspectRatio.Portrait,
            ),
        )
        assertEquals(
            listOf(
                BookPage.Single(0),
                BookPage.Single(1),
                BookPage.Single(2),
            ),
            pages,
        )
    }

    @Test
    fun buildPagesSplitFormatMarksUnmeasuredAsPendingAndSplitsLandscapes() {
        val pages = service.buildPages(
            totalPageCount = 3,
            pageFormat = BookSettings.PageFormat.Split,
            isCompactWindow = false,
            aspectRatios = mapOf(
                0 to PageAspectRatio.Landscape,
                1 to PageAspectRatio.Portrait,
            ),
        )
        assertEquals(
            listOf(
                BookPage.Split(index = 0, part = SplitPart.Right),
                BookPage.Split(index = 0, part = SplitPart.Left),
                BookPage.Single(index = 1, isPendingSplitCheck = false),
                BookPage.Single(index = 2, isPendingSplitCheck = true),
            ),
            pages,
        )
    }

    @Test
    fun buildPagesAutoFormatResolvesSplitOnCompactAndSpreadOnExpanded() {
        val ratios = mapOf(
            0 to PageAspectRatio.Portrait,
            1 to PageAspectRatio.Portrait,
            2 to PageAspectRatio.Landscape,
        )
        val compactPages = service.buildPages(
            totalPageCount = 3,
            pageFormat = BookSettings.PageFormat.Auto,
            isCompactWindow = true,
            aspectRatios = ratios,
        )
        assertEquals(
            listOf(
                BookPage.Single(0),
                BookPage.Single(1),
                BookPage.Split(2, SplitPart.Right),
                BookPage.Split(2, SplitPart.Left),
            ),
            compactPages,
        )

        val expandedPages = service.buildPages(
            totalPageCount = 3,
            pageFormat = BookSettings.PageFormat.Auto,
            isCompactWindow = false,
            aspectRatios = ratios,
        )
        assertEquals(
            listOf(
                BookPage.Single(0),
                BookPage.Single(1),
                BookPage.Single(2),
            ),
            expandedPages,
        )
    }

    @Test
    fun buildPagesSpreadFormatKeepsCoverSingleAndCombinesConsecutivePortraits() {
        val pages = service.buildPages(
            totalPageCount = 4,
            pageFormat = BookSettings.PageFormat.Spread,
            isCompactWindow = false,
            aspectRatios = mapOf(
                0 to PageAspectRatio.Portrait,
                1 to PageAspectRatio.Portrait,
                2 to PageAspectRatio.Portrait,
                3 to PageAspectRatio.Portrait,
            ),
        )
        assertEquals(
            listOf(
                BookPage.Single(0),
                BookPage.Spread(1, 2),
                BookPage.Single(3),
            ),
            pages,
        )
    }

    @Test
    fun buildPagesSpreadFormatDoesNotCombineAcrossUnmeasuredSlotBoundaries() {
        // Pages 2 and 3 measured first while page 1 is still loading
        val beforePage1Loads = service.buildPages(
            totalPageCount = 4,
            pageFormat = BookSettings.PageFormat.Spread,
            isCompactWindow = false,
            aspectRatios = mapOf(
                2 to PageAspectRatio.Portrait,
                3 to PageAspectRatio.Portrait,
            ),
        )
        assertEquals(
            listOf(
                BookPage.Single(0),
                BookPage.Single(1),
                BookPage.Single(2),
                BookPage.Single(3),
            ),
            beforePage1Loads,
        )

        // Page 1 finishes loading as Portrait -> pairs with 2, leaving 3 single
        val afterPage1Portrait = service.buildPages(
            totalPageCount = 4,
            pageFormat = BookSettings.PageFormat.Spread,
            isCompactWindow = false,
            aspectRatios = mapOf(
                1 to PageAspectRatio.Portrait,
                2 to PageAspectRatio.Portrait,
                3 to PageAspectRatio.Portrait,
            ),
        )
        assertEquals(
            listOf(
                BookPage.Single(0),
                BookPage.Spread(1, 2),
                BookPage.Single(3),
            ),
            afterPage1Portrait,
        )

        // If Page 1 instead finishes loading as Landscape -> shifts slot so 2 and 3 pair
        val afterPage1Landscape = service.buildPages(
            totalPageCount = 4,
            pageFormat = BookSettings.PageFormat.Spread,
            isCompactWindow = false,
            aspectRatios = mapOf(
                1 to PageAspectRatio.Landscape,
                2 to PageAspectRatio.Portrait,
                3 to PageAspectRatio.Portrait,
            ),
        )
        assertEquals(
            listOf(
                BookPage.Single(0),
                BookPage.Single(1),
                BookPage.Spread(2, 3),
            ),
            afterPage1Landscape,
        )
    }

    @Test
    fun buildPagesSpreadFormatHandlesPortraitFollowedByLandscapeAndResumesPairing() {
        val pages = service.buildPages(
            totalPageCount = 5,
            pageFormat = BookSettings.PageFormat.Spread,
            isCompactWindow = false,
            aspectRatios = mapOf(
                0 to PageAspectRatio.Portrait,
                1 to PageAspectRatio.Portrait,
                2 to PageAspectRatio.Landscape,
                3 to PageAspectRatio.Portrait,
                4 to PageAspectRatio.Portrait,
            ),
        )
        assertEquals(
            listOf(
                BookPage.Single(0),
                BookPage.Single(1),
                BookPage.Single(2),
                BookPage.Spread(3, 4),
            ),
            pages,
        )
    }
}
