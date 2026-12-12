/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.repository

import com.sorrowblue.comicviewer.domain.model.book.BookPageSession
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
}
