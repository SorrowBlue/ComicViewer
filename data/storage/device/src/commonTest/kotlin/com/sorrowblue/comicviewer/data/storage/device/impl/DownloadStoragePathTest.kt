/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.device.impl

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import kotlin.test.Test
import kotlin.test.assertEquals

class DownloadStoragePathTest {

    @Test
    fun resolveLocalPath_separatesByBookshelfAndSanitizesTraversalAndInvalidChars() {
        val path = DownloadStoragePath.resolveLocalPath(
            rootPath = "/app/downloads/",
            sourceBookshelfId = BookshelfId(3),
            sourcePath = "/../series:1/vol*2?/ch<01>.. /",
        )
        assertEquals("/app/downloads/bookshelf_3/series_1/vol_2_/ch_01_", path)

        val otherShelf = DownloadStoragePath.resolveLocalPath(
            rootPath = "/app/downloads",
            sourceBookshelfId = BookshelfId(4),
            sourcePath = "/series/vol1.cbz",
        )
        assertEquals("/app/downloads/bookshelf_4/series/vol1.cbz", otherShelf)
    }

    @Test
    fun resolveLocalPath_usesFallbackWhenEmptyAndAppendsPartSuffix() {
        val fallback = DownloadStoragePath.resolveLocalPath(
            rootPath = "/app/downloads",
            sourceBookshelfId = BookshelfId(1),
            sourcePath = "/.././",
        )
        assertEquals("/app/downloads/bookshelf_1/book", fallback)
        assertEquals(
            "/app/downloads/bookshelf_1/book.part",
            DownloadStoragePath.partPath(fallback),
        )
    }
}
