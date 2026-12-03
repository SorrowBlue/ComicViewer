/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.model.book

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.BookFolder

/**
 * Pure immutable value reference identifying a single comic page image within a book.
 *
 * Contains only storage coordinates and cache-validation metadata; holds no live session,
 * network connection, stream, or archive reader instances.
 *
 * @property bookshelfId Identifier of the bookshelf containing the book (`BookshelfId()` for external files).
 * @property path Path of the book within the bookshelf.
 * @property name Display file or folder name of the book.
 * @property parent Parent directory path of the book.
 * @property size File size of the book in bytes (`0` for folders).
 * @property lastModifier Last modified epoch millisecond timestamp of the book.
 * @property isFolder `true` when the book is an image folder ([BookFolder]); `false` for archive/document files.
 * @property pageIndex Zero-based index of the page within the book.
 */
data class BookPageImage(
    val bookshelfId: BookshelfId,
    val path: String,
    val name: String,
    val parent: String,
    val size: Long,
    val lastModifier: Long,
    val isFolder: Boolean,
    val pageIndex: Int,
) {
    /**
     * Deterministic cache key derived exclusively from immutable coordinates and file metadata.
     */
    val cacheKey: String
        get() = "id:${bookshelfId.value},path:$path,size:$size,mtime:$lastModifier,index:$pageIndex"

    companion object {
        /**
         * Creates a pure [BookPageImage] value reference from the immutable file metadata of [book].
         *
         * Mutable reading-progress fields on [Book] (such as `lastPageRead` and `lastReadTime`) are
         * intentionally excluded so structural equality and cache keys remain stable across page turns.
         *
         * @param book Target book entity.
         * @param pageIndex Zero-based index of the page within [book].
         * @return Immutable [BookPageImage] value object.
         */
        fun from(book: Book, pageIndex: Int): BookPageImage = BookPageImage(
            bookshelfId = book.bookshelfId,
            path = book.path,
            name = book.name,
            parent = book.parent,
            size = book.size,
            lastModifier = book.lastModifier,
            isFolder = book is BookFolder,
            pageIndex = pageIndex,
        )
    }
}
