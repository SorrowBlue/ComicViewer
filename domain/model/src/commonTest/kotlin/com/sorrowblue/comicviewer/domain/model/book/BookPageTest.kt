/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.model.book

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.BookFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class BookPageTest {

    @Test
    fun singlePageExposesIndexPendingFlagAndUnifiedKey() {
        val page = BookPage.Single(index = 3)
        assertEquals(3, page.index)
        assertFalse(page.isPendingSplitCheck)
        assertEquals("page:3", page.key)

        val pendingSplit = BookPage.Single(index = 3, isPendingSplitCheck = true)
        assertTrue(pendingSplit.isPendingSplitCheck)
        assertEquals("page:3", pendingSplit.key)
    }

    @Test
    fun spreadPageExposesIndicesAndSharesPrimaryPageKey() {
        val combine = BookPage.Spread(index = 1, nextIndex = 2)
        assertEquals(1, combine.index)
        assertEquals(2, combine.nextIndex)
        assertEquals("page:1", combine.key)
    }

    @Test
    fun splitPagesExposePartAndDistinctRightLeftKeys() {
        val right = BookPage.Split(index = 1, part = SplitPart.Right)
        assertEquals(1, right.index)
        assertEquals(SplitPart.Right, right.part)
        assertEquals("page:1", right.key)

        val left = BookPage.Split(index = 1, part = SplitPart.Left)
        assertEquals(1, left.index)
        assertEquals(SplitPart.Left, left.part)
        assertEquals("page:1:left", left.key)
    }

    @Test
    fun nextPageFormatsKeyByNavigationDirection() {
        val next = NextPage(isNext = true, nextBooks = emptyList())
        val prev = NextPage(isNext = false, nextBooks = emptyList())

        assertEquals("next:true", next.key)
        assertEquals("next:false", prev.key)
    }

    @OptIn(InternalDataApi::class)
    @Test
    fun bookPageImageUsesPureValueEqualityAndIgnoresMutableReadingProgress() {
        val initialBook = BookFile(
            bookshelfId = BookshelfId(5),
            name = "vol1.cbz",
            parent = "/comic",
            path = "/comic/vol1.cbz",
            size = 8192L,
            lastModifier = 1700000000L,
            isHidden = false,
            lastPageRead = 0,
            lastReadTime = 100L,
        )
        val updatedProgressBook = BookFile(
            bookshelfId = BookshelfId(5),
            name = "vol1.cbz",
            parent = "/comic",
            path = "/comic/vol1.cbz",
            size = 8192L,
            lastModifier = 1700000000L,
            isHidden = false,
            lastPageRead = 12,
            lastReadTime = 999999L,
        )
        val modifiedFileBook = initialBook.copy(size = 16384L)
        val folderBook = BookFolder(
            bookshelfId = BookshelfId(5),
            name = "vol1",
            parent = "/comic",
            path = "/comic/vol1/",
            size = 0L,
            lastModifier = 1700000000L,
            isHidden = false,
        )

        val imageA = BookPageImage.from(initialBook, pageIndex = 2)
        val imageB = BookPageImage.from(updatedProgressBook, pageIndex = 2)
        val imageModified = BookPageImage.from(modifiedFileBook, pageIndex = 2)
        val imageFolder = BookPageImage.from(folderBook, pageIndex = 0)

        assertEquals(imageA, imageB)
        assertEquals(imageA.hashCode(), imageB.hashCode())
        assertEquals(imageA.cacheKey, imageB.cacheKey)
        assertEquals(
            "id:5,path:/comic/vol1.cbz,size:8192,mtime:1700000000,index:2",
            imageA.cacheKey,
        )
        assertFalse(imageA.isFolder)
        assertTrue(imageFolder.isFolder)
        assertNotEquals(imageA, imageModified)
        assertNotEquals(imageA.cacheKey, imageModified.cacheKey)
    }
}
