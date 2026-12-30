/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.database.dao

import com.sorrowblue.comicviewer.data.database.DatabaseTest
import com.sorrowblue.comicviewer.data.database.entity.download.DownloadTaskEntity
import com.sorrowblue.comicviewer.data.database.entity.download.DownloadTaskWithFileEntity
import com.sorrowblue.comicviewer.data.database.entity.file.FileEntity
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.download.DownloadStatus
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.framework.test.MediumTest
import com.sorrowblue.comicviewer.framework.test.MultiplatformAndroidJUnit4
import com.sorrowblue.comicviewer.framework.test.MultiplatformRunWith
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

@OptIn(InternalDataApi::class)
@MediumTest
@MultiplatformRunWith(MultiplatformAndroidJUnit4::class)
internal class DownloadTaskDaoTest : DatabaseTest() {
    private val dao: DownloadTaskDao get() = database.downloadTaskDao()

    private suspend fun seedBook(
        bookshelfId: Int = 1,
        path: String,
        parent: String = "/a",
        totalPageCount: Int = 10,
        lastPageRead: Int = 0,
        lastReadTime: Long = 0L,
        lastModified: Long = 10L,
    ) {
        database.bookshelfDao().upsert(factory.createBookshelfEntity(id = bookshelfId))
        database.fileDao().upsert(
            FileEntity.fromModel(
                BookFile(
                    bookshelfId = BookshelfId(bookshelfId),
                    name = path.substringAfterLast('/'),
                    parent = parent,
                    path = path,
                    size = 1024L,
                    lastModifier = lastModified,
                    isHidden = false,
                    totalPageCount = totalPageCount,
                    lastPageRead = lastPageRead,
                    lastReadTime = lastReadTime,
                ),
            ),
        )
    }

    @Test
    fun upsertObserveAndQueueOrdering() = runTest {
        seedBook(path = "/a/1.cbz", lastModified = 111L)
        seedBook(path = "/a/2.cbz", lastModified = 222L)
        val older = createEntity(filePath = "/a/1.cbz", createdAt = 100L)
        val newer = createEntity(filePath = "/a/2.cbz", createdAt = 200L)
        dao.upsertAll(listOf(older, newer))

        val all = dao.observeAll().first()
        assertEquals(listOf("/a/2.cbz", "/a/1.cbz"), all.map(DownloadTaskWithFileEntity::filePath))
        assertEquals(222L, all.first().lastModified)

        val nextQueued = assertNotNull(dao.findNextQueued())
        assertEquals("/a/1.cbz", nextQueued.filePath)
    }

    @Test
    fun findCompletedReadTasksMarkCompletedAndCascadeDelete() = runTest {
        seedBook(path = "/a/read.cbz", totalPageCount = 20, lastPageRead = 19, lastReadTime = 500L)
        seedBook(
            path = "/a/reading.cbz",
            totalPageCount = 20,
            lastPageRead = 5,
            lastReadTime = 500L,
        )
        dao.upsertAll(
            listOf(
                createEntity(filePath = "/a/read.cbz", status = DownloadStatus.COMPLETED),
                createEntity(
                    filePath = "/a/reading.cbz",
                    status = DownloadStatus.DOWNLOADING,
                    size = 0L,
                ),
            ),
        )

        val completedRead = dao.findCompletedReadTasks()
        assertEquals(listOf("/a/read.cbz"), completedRead.map(DownloadTaskWithFileEntity::filePath))

        dao.markCompleted(1, "/a/reading.cbz", size = 2048L)
        val updated = assertNotNull(dao.findBySource(1, "/a/reading.cbz"))
        assertEquals(DownloadStatus.COMPLETED.name, updated.status)
        assertEquals(2048L, updated.size)
        assertNull(updated.errorMessage)

        dao.deleteByBookshelf(1)
        assertEquals(emptyList(), dao.observeAll().first())
    }

    @Test
    fun resetDownloadingToQueuedUpdatesOnlyDownloadingRows() = runTest {
        seedBook(path = "/a/downloading.cbz")
        seedBook(path = "/a/completed.cbz")
        seedBook(path = "/a/failed.cbz")
        dao.upsertAll(
            listOf(
                createEntity(filePath = "/a/downloading.cbz", status = DownloadStatus.DOWNLOADING),
                createEntity(filePath = "/a/completed.cbz", status = DownloadStatus.COMPLETED),
                createEntity(filePath = "/a/failed.cbz", status = DownloadStatus.FAILED),
            ),
        )

        val updatedCount = dao.resetDownloadingToQueued()
        assertEquals(1, updatedCount)

        val afterDownloading = assertNotNull(dao.findBySource(1, "/a/downloading.cbz"))
        assertEquals(DownloadStatus.QUEUED.name, afterDownloading.status)
        assertEquals(
            DownloadStatus.COMPLETED.name,
            dao.findBySource(1, "/a/completed.cbz")?.status,
        )
        assertEquals(
            DownloadStatus.FAILED.name,
            dao.findBySource(1, "/a/failed.cbz")?.status,
        )
        assertNull(dao.findCompletedBySource(1, "/a/downloading.cbz"))
        assertNotNull(dao.findCompletedBySource(1, "/a/completed.cbz"))
    }

    private fun createEntity(
        bookshelfId: Int = 1,
        filePath: String = "/a/vol1.cbz",
        status: DownloadStatus = DownloadStatus.QUEUED,
        size: Long = 1024L,
        createdAt: Long = 100L,
    ) = DownloadTaskEntity(
        bookshelfId = bookshelfId,
        filePath = filePath,
        status = status.name,
        size = size,
        errorMessage = null,
        createdAt = createdAt,
    )
}
