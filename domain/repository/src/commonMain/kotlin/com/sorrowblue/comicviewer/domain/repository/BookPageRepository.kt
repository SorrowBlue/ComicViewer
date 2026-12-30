/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.repository

import com.sorrowblue.comicviewer.domain.model.book.BookPageSession
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.file.Book

/**
 * Repository interface for opening a [BookPageSession] for reading comic book pages.
 */
interface BookPageRepository {

    /**
     * Opens a new [BookPageSession] for the specified [book].
     *
     * @param book The book to open a page reading session for.
     * @return A [BookPageSession] that must be closed when reading finishes.
     */
    suspend fun openSession(book: Book): BookPageSession

    /**
     * Closes currently idle page readers while keeping active screen sessions alive so readers
     * reopen cleanly on the next page request.
     */
    suspend fun closeIdleReaders()

    /**
     * Force-closes cached page readers and clears in-memory page caches for books in [bookshelfId]
     * matching [pathPrefix] (or all books in the bookshelf when [pathPrefix] is `null`), releasing
     * underlying OS file handles before deletion.
     *
     * @param bookshelfId The bookshelf containing the target books.
     * @param pathPrefix Optional file or directory path prefix; `null` closes all readers in the bookshelf.
     */
    suspend fun closeReadersFor(bookshelfId: BookshelfId, pathPrefix: String? = null)
}
