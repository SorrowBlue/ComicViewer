/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.repository.download

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.repository.file.BookFileReader

/**
 * Provides direct local filesystem access for downloaded comic copies resolved from source
 * bookshelf coordinates without depending on a dedicated `Bookshelf` entry.
 */
interface LocalDownloadReader {

    /**
     * Returns `true` if a downloaded file or directory exists for ([bookshelfId], [filePath]).
     */
    suspend fun exists(bookshelfId: BookshelfId, filePath: String): Boolean

    /**
     * Opens a [BookFileReader] for the downloaded copy of ([bookshelfId], [filePath]).
     */
    suspend fun fileReader(
        bookshelfId: BookshelfId,
        filePath: String,
        isFolder: Boolean,
    ): BookFileReader

    /**
     * Counts the readable pages inside the downloaded copy of ([bookshelfId], [filePath]).
     */
    suspend fun pageCount(bookshelfId: BookshelfId, filePath: String, isFolder: Boolean): Int
}
