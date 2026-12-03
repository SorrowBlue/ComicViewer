/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book

import com.sorrowblue.comicviewer.domain.model.book.BookPage
import com.sorrowblue.comicviewer.domain.model.book.NextPage
import com.sorrowblue.comicviewer.domain.model.book.PageItem
import com.sorrowblue.comicviewer.domain.model.book.SplitPart
import kotlin.test.Test
import kotlin.test.assertEquals

class PageItemExtensionTest {

    @Test
    fun toDisplayPageReturnsExpectedPage() {
        val totalPages = 100
        assertEquals(0, NextPage(isNext = false, emptyList()).toDisplayPage(totalPages))
        assertEquals(101, NextPage(isNext = true, emptyList()).toDisplayPage(totalPages))

        assertEquals(1, BookPage.Single(index = 0).toDisplayPage(totalPages))
        assertEquals(50, BookPage.Single(index = 49).toDisplayPage(totalPages))
        assertEquals(
            8,
            BookPage.Single(index = 7, isPendingSplitCheck = true).toDisplayPage(totalPages),
        )

        assertEquals(3, BookPage.Spread(index = 1, nextIndex = 2).toDisplayPage(totalPages))

        assertEquals(6, BookPage.Split(index = 5, part = SplitPart.Right).toDisplayPage(totalPages))
        assertEquals(6, BookPage.Split(index = 5, part = SplitPart.Left).toDisplayPage(totalPages))
    }

    @Test
    fun toLastReadPageReturnsClampedIndex() {
        val totalPages = 100
        assertEquals(0, NextPage(isNext = false, emptyList()).toLastReadPage(totalPages))
        assertEquals(99, NextPage(isNext = true, emptyList()).toLastReadPage(totalPages))

        assertEquals(0, BookPage.Single(index = 0).toLastReadPage(totalPages))
        assertEquals(49, BookPage.Single(index = 49).toLastReadPage(totalPages))

        assertEquals(2, BookPage.Spread(index = 1, nextIndex = 2).toLastReadPage(totalPages))
        assertEquals(99, BookPage.Spread(index = 99, nextIndex = 100).toLastReadPage(totalPages))

        assertEquals(
            5,
            BookPage.Split(index = 5, part = SplitPart.Right).toLastReadPage(totalPages),
        )
        assertEquals(5, BookPage.Split(index = 5, part = SplitPart.Left).toLastReadPage(totalPages))
    }

    @Test
    fun findPagerIndexEmptyListReturnsZero() {
        val list = emptyList<PageItem>()
        assertEquals(0, list.findPagerIndex(1, 10))
    }

    @Test
    fun findPagerIndexPrevAndNextBookBounds() {
        val list = listOf(
            NextPage(isNext = false, emptyList()),
            BookPage.Single(0),
            BookPage.Single(1),
            NextPage(isNext = true, emptyList()),
        )
        val totalPages = 2
        assertEquals(0, list.findPagerIndex(0, totalPages))
        assertEquals(0, list.findPagerIndex(-1, totalPages))
        assertEquals(3, list.findPagerIndex(3, totalPages))
        assertEquals(3, list.findPagerIndex(99, totalPages))
    }

    @Test
    fun findPagerIndexSingleFormatReturnsExactIndex() {
        val list = listOf(
            NextPage(isNext = false, emptyList()),
            BookPage.Single(0),
            BookPage.Single(1),
            BookPage.Single(2),
            NextPage(isNext = true, emptyList()),
        )
        val totalPages = 3
        assertEquals(1, list.findPagerIndex(1, totalPages))
        assertEquals(2, list.findPagerIndex(2, totalPages))
        assertEquals(3, list.findPagerIndex(3, totalPages))
    }

    @Test
    fun findPagerIndexSpreadFormatReturnsSpreadIndex() {
        val list = listOf(
            NextPage(isNext = false, emptyList()),
            BookPage.Single(0),
            BookPage.Spread(1, 2),
            BookPage.Spread(3, 4),
            NextPage(isNext = true, emptyList()),
        )
        val totalPages = 5
        assertEquals(1, list.findPagerIndex(1, totalPages))
        assertEquals(2, list.findPagerIndex(2, totalPages))
        assertEquals(2, list.findPagerIndex(3, totalPages))
        assertEquals(3, list.findPagerIndex(4, totalPages))
        assertEquals(3, list.findPagerIndex(5, totalPages))
    }

    @Test
    fun findPagerIndexSplitFormatReturnsFirstPart() {
        val list = listOf(
            NextPage(isNext = false, emptyList()),
            BookPage.Single(0),
            BookPage.Split(1, SplitPart.Right),
            BookPage.Split(1, SplitPart.Left),
            NextPage(isNext = true, emptyList()),
        )
        val totalPages = 2
        assertEquals(1, list.findPagerIndex(1, totalPages))
        assertEquals(2, list.findPagerIndex(2, totalPages))
    }

    @Test
    fun findPagerIndexForSplitLeftRetainsLeftPosition() {
        val list = listOf(
            BookPage.Single(0),
            BookPage.Split(1, SplitPart.Right),
            BookPage.Split(1, SplitPart.Left),
            BookPage.Single(2),
        )
        val totalPages = 3
        val currentItem = BookPage.Split(1, SplitPart.Left)
        assertEquals(
            2,
            list.findPagerIndexFor(
                currentItem = currentItem,
                targetDisplayPage = 2,
                totalPageCount = totalPages,
            ),
        )
    }

    @Test
    fun findPagerIndexForPendingSplitSingleResolvesToRightHalfFirst() {
        val list = listOf(
            BookPage.Single(0),
            BookPage.Split(1, SplitPart.Right),
            BookPage.Split(1, SplitPart.Left),
            BookPage.Single(2, isPendingSplitCheck = true),
        )
        val totalPages = 3
        val currentItem = BookPage.Single(1, isPendingSplitCheck = true)
        assertEquals(
            1,
            list.findPagerIndexFor(
                currentItem = currentItem,
                targetDisplayPage = 2,
                totalPageCount = totalPages,
            ),
        )
    }

    @Test
    fun findPagerIndexForSingleAbsorbedIntoSpreadNextIndexResolvesToSpread() {
        val list = listOf(
            BookPage.Single(0),
            BookPage.Spread(1, 2),
            BookPage.Single(3),
        )
        val currentItem = BookPage.Single(2)
        assertEquals(
            1,
            list.findPagerIndexFor(
                currentItem = currentItem,
                targetDisplayPage = 3,
                totalPageCount = 4,
            ),
        )
    }

    @Test
    fun findPagerIndexForNullCurrentItemFallsBackToDisplayPage() {
        val list = listOf(
            BookPage.Single(0),
            BookPage.Split(1, SplitPart.Right),
            BookPage.Split(1, SplitPart.Left),
        )
        assertEquals(
            1,
            list.findPagerIndexFor(
                currentItem = null,
                targetDisplayPage = 2,
                totalPageCount = 2,
            ),
        )
    }
}
