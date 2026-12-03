/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.model.book

import com.sorrowblue.comicviewer.domain.model.file.Book

/**
 * Base interface representing a page item displayed in the viewer.
 */
sealed interface PageItem {
    /** Unique key identifying this page item in the viewer list. */
    val key: String
}

/**
 * Navigation transition page to the previous or next book.
 *
 * @property isNext `true` if navigating to the next book, `false` if navigating to the previous book.
 * @property nextBooks Candidate books to transition to.
 */
data class NextPage(val isNext: Boolean, val nextBooks: List<NextBook>) : PageItem {
    override val key: String get() = "next:$isNext"
}

/**
 * Represents a previous or next book candidate.
 */
sealed interface NextBook {
    /** The target book candidate. */
    val book: Book

    /** Previous or next book within a folder. */
    data class Folder(override val book: Book) : NextBook

    /** Previous or next book within a collection. */
    data class Collection(override val book: Book) : NextBook
}

/**
 * Aspect ratio classification of a comic page image.
 */
enum class PageAspectRatio {
    /** Portrait or square page (`width <= height`). */
    Portrait,

    /** Landscape page (`width > height`). */
    Landscape,
}

/**
 * Horizontal half of a split landscape page.
 */
enum class SplitPart {
    /** Right half of the page (read first in right-to-left manga). */
    Right,

    /** Left half of the page (read second in right-to-left manga). */
    Left,
}

/**
 * Represents an individual visual page item of a comic book.
 */
sealed interface BookPage : PageItem {
    /** Primary zero-based page index in the book. */
    val index: Int

    /**
     * Single full-page item (used for default pages, unpaired or landscape spread pages,
     * and portrait or not-yet-measured split pages).
     *
     * @property index Zero-based page index.
     * @property isPendingSplitCheck `true` when in split mode before aspect ratio is known,
     * so landscape pages can split into [Split] halves without flashing unsplit.
     */
    data class Single(override val index: Int, val isPendingSplitCheck: Boolean = false) :
        BookPage {
        override val key: String get() = "page:$index"
    }

    /**
     * Two consecutive portrait pages combined side-by-side into a single spread.
     *
     * @property index Zero-based index of the first page (displayed on the right in RTL).
     * @property nextIndex Zero-based index of the second page (displayed on the left in RTL).
     */
    data class Spread(override val index: Int, val nextIndex: Int) : BookPage {
        override val key: String get() = "page:$index"
    }

    /**
     * Right or left half of a landscape page in split display mode.
     *
     * @property index Zero-based page index.
     * @property part Which horizontal half to display.
     */
    data class Split(override val index: Int, val part: SplitPart) : BookPage {
        override val key: String
            get() = when (part) {
                SplitPart.Right -> "page:$index"
                SplitPart.Left -> "page:$index:left"
            }
    }
}
