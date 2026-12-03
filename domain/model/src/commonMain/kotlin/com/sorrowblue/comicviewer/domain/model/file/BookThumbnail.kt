/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.model.file

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId

/**
 * Thumbnail metadata for a [Book].
 *
 * @property bookshelfId The identifier of the bookshelf containing the book.
 * @property path The path of the book within the bookshelf.
 * @property lastModifier The last modified epoch millisecond timestamp of the book.
 * @property size The file size of the book in bytes.
 * @property totalPageCount The total number of pages in the book.
 * @property isFolder Whether the book represents an image folder ([BookFolder]).
 */
data class BookThumbnail private constructor(
    override val bookshelfId: BookshelfId,
    override val path: String,
    override val lastModifier: Long,
    override val size: Long,
    val totalPageCount: Int,
    val isFolder: Boolean = false,
) : FileThumbnail {

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BookThumbnail) return false

        if (lastModifier != other.lastModifier) return false
        if (size != other.size) return false
        if (bookshelfId != other.bookshelfId) return false
        if (path != other.path) return false
        if (isFolder != other.isFolder) return false

        return true
    }

    override fun hashCode(): Int {
        var result = lastModifier.hashCode()
        result = 31 * result + size.hashCode()
        result = 31 * result + bookshelfId.hashCode()
        result = 31 * result + path.hashCode()
        result = 31 * result + isFolder.hashCode()
        return result
    }

    companion object {

        /**
         * Creates a [BookThumbnail] from the given [book].
         */
        fun from(book: Book) = BookThumbnail(
            bookshelfId = book.bookshelfId,
            path = book.path,
            lastModifier = book.lastModifier,
            size = book.size,
            totalPageCount = book.totalPageCount,
            isFolder = book is BookFolder,
        )
    }
}
