/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.database.impl

import androidx.paging.PagingSource
import com.sorrowblue.comicviewer.data.database.DatabaseTest
import com.sorrowblue.comicviewer.data.database.dao.pagingSourceFileSearch
import com.sorrowblue.comicviewer.data.database.entity.file.FileEntity
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.download.DownloadStatus
import com.sorrowblue.comicviewer.domain.model.download.DownloadTask
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.Folder
import com.sorrowblue.comicviewer.domain.model.search.SearchCondition
import com.sorrowblue.comicviewer.framework.test.MediumTest
import com.sorrowblue.comicviewer.framework.test.MultiplatformAndroidJUnit4
import com.sorrowblue.comicviewer.framework.test.MultiplatformRunWith
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

@OptIn(ExperimentalCoroutinesApi::class, InternalDataApi::class)
@MediumTest
@MultiplatformRunWith(MultiplatformAndroidJUnit4::class)
internal class DownloadRepositoryImplTest : DatabaseTest() {

    @Test
    fun ensureSourceFilesExistPreservesExistingProgressAndSupportsJoinQueries() = runTest {
        val repository = DownloadRepositoryImpl(
            downloadTaskDao = database.downloadTaskDao(),
            bookshelfDao = database.bookshelfDao(),
            fileDao = database.fileDao(),
            dispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        val shelfId = BookshelfId(1)
        database.bookshelfDao().upsert(factory.createBookshelfEntity(id = shelfId.value))
        val folder = Folder(shelfId, "manga", "", "/manga", 0L, 1L, false)
        val existingBook = BookFile(
            bookshelfId = shelfId,
            name = "vol1.cbz",
            parent = "/manga",
            path = "/manga/vol1.cbz",
            size = 100L,
            lastModifier = 1L,
            isHidden = false,
            totalPageCount = 10,
            lastPageRead = 9,
            lastReadTime = 500L,
        )
        database.fileDao().upsert(FileEntity.fromModel(folder))
        database.fileDao().upsert(FileEntity.fromModel(existingBook))

        val incomingDuplicate = BookFile(
            bookshelfId = shelfId,
            name = "vol1.cbz",
            parent = "/manga",
            path = "/manga/vol1.cbz",
            size = 100L,
            lastModifier = 1L,
            isHidden = false,
            totalPageCount = 10,
            lastPageRead = 0,
            lastReadTime = 0L,
        )
        val incomingNew = BookFile(
            bookshelfId = shelfId,
            name = "vol2.cbz",
            parent = "/manga",
            path = "/manga/vol2.cbz",
            size = 200L,
            lastModifier = 2L,
            isHidden = false,
        )
        repository.ensureSourceFilesExist(
            bookshelfId = shelfId,
            books = listOf(incomingDuplicate, incomingNew),
            ancestorFolders = listOf(folder),
        )

        val persisted = database.fileDao().find(shelfId.value, existingBook.path)?.toModel()
        assertIs<BookFile>(persisted)
        assertEquals(9, persisted.lastPageRead)
        assertEquals(500L, persisted.lastReadTime)

        repository.upsertAll(
            listOf(
                DownloadTask(
                    bookshelfId = shelfId,
                    filePath = existingBook.path,
                    fileName = existingBook.name,
                    isFolder = false,
                    status = DownloadStatus.COMPLETED,
                ),
                DownloadTask(
                    bookshelfId = shelfId,
                    filePath = incomingNew.path,
                    fileName = incomingNew.name,
                    isFolder = false,
                    status = DownloadStatus.DOWNLOADING,
                ),
            ),
        )

        val completedRead = repository.findCompletedReadTasks()
        assertEquals(listOf(existingBook.path), completedRead.map(DownloadTask::filePath))
        assertEquals(1, repository.resetDownloadingToQueued())
        assertEquals(
            DownloadStatus.QUEUED,
            repository.findBySource(shelfId, incomingNew.path)?.status,
        )
    }

    @Test
    fun downloadedOnlySearchReturnsCompletedBooksAndAncestorFoldersOnly() = runTest {
        val repository = DownloadRepositoryImpl(
            downloadTaskDao = database.downloadTaskDao(),
            bookshelfDao = database.bookshelfDao(),
            fileDao = database.fileDao(),
            dispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        val shelfId = BookshelfId(1)
        database.bookshelfDao().upsert(factory.createBookshelfEntity(id = shelfId.value))
        val root = Folder(shelfId, "root", "", "/root", 0L, 1L, false)
        val dirWithDl = Folder(shelfId, "series_a", "/root", "/root/series_a", 0L, 1L, false)
        val dirWithoutDl = Folder(shelfId, "series_b", "/root", "/root/series_b", 0L, 1L, false)
        val dlBook = BookFile(
            shelfId,
            "1.cbz",
            "/root/series_a",
            "/root/series_a/1.cbz",
            10L,
            1L,
            false,
        )
        val onlineBook = BookFile(shelfId, "2.cbz", "/root", "/root/2.cbz", 10L, 1L, false)
        repository.ensureSourceFilesExist(
            bookshelfId = shelfId,
            books = listOf(dlBook, onlineBook),
            ancestorFolders = listOf(root, dirWithDl, dirWithoutDl),
        )
        repository.upsert(
            DownloadTask(
                bookshelfId = shelfId,
                filePath = dlBook.path,
                fileName = dlBook.name,
                isFolder = false,
                status = DownloadStatus.COMPLETED,
            ),
        )

        val pagingSource = database.fileDao().pagingSourceFileSearch(
            bookshelfId = shelfId,
            searchCondition = SearchCondition(
                range = SearchCondition.Range.InFolder("/root"),
                downloadedOnly = true,
            ),
        )
        val loadResult = pagingSource.load(
            PagingSource.LoadParams.Refresh(key = null, loadSize = 20, placeholdersEnabled = false),
        )
        val page = assertIs<PagingSource.LoadResult.Page<Int, *>>(loadResult)
        assertEquals(1, page.data.size)
        assertNotNull(database.fileDao().find(shelfId.value, dirWithDl.path))
    }

    @Suppress("InjectDispatcher")
    @Test
    fun downloadedOnlyPagingSourceInvalidatesOnCompleteAndDeleteButNotOnProgress() = runTest {
        val repository = DownloadRepositoryImpl(
            downloadTaskDao = database.downloadTaskDao(),
            bookshelfDao = database.bookshelfDao(),
            fileDao = database.fileDao(),
            dispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        val shelfId = BookshelfId(1)
        database.bookshelfDao().upsert(factory.createBookshelfEntity(id = shelfId.value))
        val root = Folder(shelfId, "root", "", "/root", 0L, 1L, false)
        val book1 = BookFile(shelfId, "1.cbz", "/root", "/root/1.cbz", 100L, 1L, false)
        val book2 = BookFile(shelfId, "2.cbz", "/root", "/root/2.cbz", 200L, 2L, false)
        repository.ensureSourceFilesExist(
            bookshelfId = shelfId,
            books = listOf(book1, book2),
            ancestorFolders = listOf(root),
        )
        repository.upsertAll(
            listOf(
                DownloadTask(
                    bookshelfId = shelfId,
                    filePath = book1.path,
                    fileName = book1.name,
                    isFolder = false,
                    status = DownloadStatus.COMPLETED,
                    totalBytes = 100L,
                ),
                DownloadTask(
                    bookshelfId = shelfId,
                    filePath = book2.path,
                    fileName = book2.name,
                    isFolder = false,
                    status = DownloadStatus.DOWNLOADING,
                    totalBytes = 200L,
                ),
            ),
        )

        val condition = SearchCondition(
            range = SearchCondition.Range.InFolder("/root"),
            downloadedOnly = true,
        )
        val pagingSource1 = database.fileDao().pagingSourceFileSearch(shelfId, condition)
        val invalidated1 = CompletableDeferred<Unit>()
        pagingSource1.registerInvalidatedCallback { invalidated1.complete(Unit) }

        val initialPage = assertIs<PagingSource.LoadResult.Page<Int, *>>(
            pagingSource1.load(
                PagingSource.LoadParams.Refresh(null, loadSize = 20, placeholdersEnabled = false),
            ),
        )
        assertEquals(1, initialPage.data.size)

        repository.updateProgress(
            bookshelfId = shelfId,
            filePath = book2.path,
            bytesDownloaded = 120L,
            totalBytes = 200L,
            filesDownloaded = 0,
            totalFiles = 1,
        )
        val observed = repository.observeBySource(shelfId, book2.path).first()
        assertEquals(120L, observed?.bytesDownloaded)
        assertEquals(200L, observed?.totalBytes)
        assertFalse(pagingSource1.invalid)

        repository.markCompleted(shelfId, book2.path, size = 200L)
        withContext(Dispatchers.Default) {
            withTimeout(5_000L) { invalidated1.await() }
        }
        assertTrue(pagingSource1.invalid)

        val pagingSource2 = database.fileDao().pagingSourceFileSearch(shelfId, condition)
        val invalidated2 = CompletableDeferred<Unit>()
        pagingSource2.registerInvalidatedCallback { invalidated2.complete(Unit) }

        val completedPage = assertIs<PagingSource.LoadResult.Page<Int, *>>(
            pagingSource2.load(
                PagingSource.LoadParams.Refresh(null, loadSize = 20, placeholdersEnabled = false),
            ),
        )
        assertEquals(2, completedPage.data.size)

        repository.deleteBySource(shelfId, book1.path)
        withContext(Dispatchers.Default) {
            withTimeout(5_000L) { invalidated2.await() }
        }
        assertTrue(pagingSource2.invalid)

        val pagingSource3 = database.fileDao().pagingSourceFileSearch(shelfId, condition)
        val afterDeletePage = assertIs<PagingSource.LoadResult.Page<Int, *>>(
            pagingSource3.load(
                PagingSource.LoadParams.Refresh(null, loadSize = 20, placeholdersEnabled = false),
            ),
        )
        assertEquals(1, afterDeletePage.data.size)
    }

    @Test
    fun ensureSourceFilesExistNeverDuplicatesBookshelfRootAndPreservesSingleBookshelfRow() =
        runTest {
            val repository = DownloadRepositoryImpl(
                downloadTaskDao = database.downloadTaskDao(),
                bookshelfDao = database.bookshelfDao(),
                fileDao = database.fileDao(),
                dispatcher = UnconfinedTestDispatcher(testScheduler),
            )
            val shelfId = BookshelfId(1)
            database.bookshelfDao().upsert(factory.createBookshelfEntity(id = shelfId.value))
            val existingRoot = Folder(shelfId, "comic", "", "/comic/", 0L, 1L, false)
            database.fileDao().upsert(FileEntity.fromModel(existingRoot))

            val duplicateRootNoSlash = Folder(shelfId, "comic", "", "/comic", 0L, 2L, false)
            val aboveRoot = Folder(shelfId, "/", "", "/", 0L, 2L, false)
            val childSeries = Folder(shelfId, "series", "/comic/", "/comic/series/", 0L, 2L, false)
            val book = BookFile(
                bookshelfId = shelfId,
                name = "1.cbz",
                parent = "/comic/series/",
                path = "/comic/series/1.cbz",
                size = 100L,
                lastModifier = 2L,
                isHidden = false,
            )
            repository.ensureSourceFilesExist(
                bookshelfId = shelfId,
                books = listOf(book),
                ancestorFolders = listOf(aboveRoot, duplicateRootNoSlash, childSeries),
            )

            val bookshelfPage = assertIs<PagingSource.LoadResult.Page<Int, *>>(
                database.bookshelfDao().pagingSourceNoDeleted().load(
                    PagingSource.LoadParams.Refresh(
                        null,
                        loadSize = 20,
                        placeholdersEnabled = false,
                    ),
                ),
            )
            assertEquals(1, bookshelfPage.data.size)
            assertNotNull(database.fileDao().find(shelfId.value, "/comic/"))
            assertEquals(null, database.fileDao().find(shelfId.value, "/comic"))
            assertEquals(null, database.fileDao().find(shelfId.value, "/"))
            assertNotNull(database.fileDao().find(shelfId.value, "/comic/series/"))
            assertNotNull(database.fileDao().find(shelfId.value, book.path))
        }
}
