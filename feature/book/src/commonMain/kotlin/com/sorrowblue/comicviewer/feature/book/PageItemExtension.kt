/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book

import com.sorrowblue.comicviewer.domain.model.book.BookPage
import com.sorrowblue.comicviewer.domain.model.book.NextPage
import com.sorrowblue.comicviewer.domain.model.book.PageItem

/**
 * Returns the 1-indexed display page number for this [PageItem].
 *
 * @param totalPageCount Total number of pages in the book.
 * @return `0` for previous-book sheet, `totalPageCount + 1` for next-book sheet, or 1-indexed page number.
 */
internal fun PageItem.toDisplayPage(totalPageCount: Int): Int = when (this) {
    is BookPage.Spread -> maxOf(index, nextIndex) + 1

    is BookPage.Single,
    is BookPage.Split,
    -> index + 1

    is NextPage if isNext -> totalPageCount + 1

    is NextPage -> 0
}

/**
 * Returns the clamped 0-indexed page index to persist as reading progress for this [PageItem].
 *
 * @param totalPageCount Total number of pages in the book.
 * @return Clamped page index in `0 .. maxOf(0, totalPageCount - 1)`.
 */
internal fun PageItem.toLastReadPage(totalPageCount: Int): Int = when (this) {
    is BookPage.Spread -> maxOf(index, nextIndex)

    is BookPage.Single,
    is BookPage.Split,
    -> index

    is NextPage if isNext -> maxOf(0, totalPageCount - 1)

    is NextPage -> 0
}.coerceIn(0, maxOf(0, totalPageCount - 1))

/**
 * Finds the pager index corresponding to the 1-indexed [targetPage].
 *
 * @param targetPage 1-indexed target page (`<= 0` for previous book, `> totalPageCount` for next book).
 * @param totalPageCount Total number of pages in the book.
 * @return Matching pager index in `0 .. lastIndex`.
 */
internal fun List<PageItem>.findPagerIndex(targetPage: Int, totalPageCount: Int): Int {
    if (isEmpty()) return 0
    return when {
        targetPage < 1 -> {
            val index = indexOfFirst { it is NextPage && !it.isNext }
            if (index != -1) index else 0
        }

        targetPage > totalPageCount -> {
            val index = indexOfFirst { it is NextPage && it.isNext }
            if (index != -1) index else lastIndex
        }

        else -> {
            val targetIndex = targetPage - 1
            val exactIndex = indexOfFirst { item -> item.containsPageIndex(targetIndex) }
            if (exactIndex != -1) {
                exactIndex
            } else {
                val fallback = indexOfFirst { item ->
                    item.maxPageIndexOrNull()?.let {
                        it >=
                            targetIndex
                    } ==
                        true
                }
                if (fallback != -1) fallback else lastIndex
            }
        }
    }
}

/**
 * Finds the pager index in an updated page list that preserves the user's current position.
 *
 * @param currentItem Currently visible [PageItem] before the list update, or `null`.
 * @param targetDisplayPage 1-indexed fallback display page when [currentItem] has no direct key match.
 * @param totalPageCount Total number of pages in the book.
 * @return Matching pager index in `0 .. lastIndex`.
 */
internal fun List<PageItem>.findPagerIndexFor(
    currentItem: PageItem?,
    targetDisplayPage: Int,
    totalPageCount: Int,
): Int {
    if (isEmpty()) return 0
    val matchedIndex = resolveItemIndex(currentItem)
    return if (matchedIndex != -1) {
        matchedIndex
    } else {
        findPagerIndex(targetDisplayPage, totalPageCount)
    }
}

private fun List<PageItem>.resolveItemIndex(currentItem: PageItem?): Int {
    if (currentItem == null) return -1
    val exactKeyIndex = indexOfFirst { it.key == currentItem.key }
    return if (exactKeyIndex != -1) {
        exactKeyIndex
    } else if (currentItem is BookPage) {
        indexOfFirst { item -> item.containsPageIndex(currentItem.index) }
    } else {
        -1
    }
}

private fun PageItem.containsPageIndex(targetIndex: Int): Boolean = when (this) {
    is BookPage.Spread -> index == targetIndex || nextIndex == targetIndex

    is BookPage.Single,
    is BookPage.Split,
    -> index == targetIndex

    is NextPage -> false
}

private fun PageItem.maxPageIndexOrNull(): Int? = when (this) {
    is BookPage.Spread -> maxOf(index, nextIndex)

    is BookPage.Single,
    is BookPage.Split,
    -> index

    is NextPage -> null
}
