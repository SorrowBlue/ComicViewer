/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.coil.impl

import androidx.paging.PagingConfig
import androidx.paging.PagingData
import coil3.decode.DataSource
import coil3.fetch.SourceFetchResult
import com.sorrowblue.comicviewer.data.coil.fetcher.page.BookPageImageFetcher
import com.sorrowblue.comicviewer.domain.model.book.BookPageImage
import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfFolder
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.bookshelf.ShareContents
import com.sorrowblue.comicviewer.domain.model.bookshelf.SmbServer
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.download.DownloadStatus
import com.sorrowblue.comicviewer.domain.model.download.DownloadTask
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.file.FileAttribute
import com.sorrowblue.comicviewer.domain.model.file.Folder
import com.sorrowblue.comicviewer.domain.model.file.IFolder
import com.sorrowblue.comicviewer.domain.repository.BookshelfRepository
import com.sorrowblue.comicviewer.domain.repository.DownloadRepository
import com.sorrowblue.comicviewer.domain.repository.download.LocalDownloadReader
import com.sorrowblue.comicviewer.domain.repository.file.BookFileReader
import com.sorrowblue.comicviewer.domain.repository.storage.RemoteStorageClient
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.Sink
import kotlinx.io.Source

@OptIn(ExperimentalCoroutinesApi::class, InternalDataApi::class)
class BookPageRepositoryImplTest {

    private val book = BookFile(
        bookshelfId = BookshelfId(1),
        name = "vol1.cbz",
        parent = "/manga",
        path = "/manga/vol1.cbz",
        size = 4096L,
        lastModifier = 100L,
        isHidden = false,
        totalPageCount = 3,
    )

    @Test
    fun cacheMissOpensBookFileReaderOnceAcrossPagesAndCloseReleasesIt() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var readerOpenCount = 0
        var readerCloseCount = 0
        val pool = createPool(
            dispatcher = dispatcher,
            onCreateReader = {
                readerOpenCount++
                FakePageReader(onClose = { readerCloseCount++ })
            },
        )
        val repo = BookPageRepositoryImpl(pool)

        val session = repo.openSession(book)
        val page0 = fetchPageBytes(pool, book, 0)
        val page1 = fetchPageBytes(pool, book, 1)

        assertContentEquals(byteArrayOf(10, 20, 0), page0)
        assertContentEquals(byteArrayOf(10, 20, 1), page1)
        assertEquals(1, readerOpenCount)
        assertEquals(0, readerCloseCount)

        session.close()
        advanceUntilIdle()
        assertEquals(1, readerCloseCount)
    }

    @Test
    fun repeatedPageFetchHitsInMemoryLruAndExtractsOnlyOnce() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var extractCount = 0
        val pool = createPool(
            dispatcher = dispatcher,
            onCreateReader = {
                object : BookFileReader {
                    override suspend fun pageCount(): Int = 1
                    override suspend fun fileSize(pageIndex: Int): Long = 4L
                    override suspend fun fileName(pageIndex: Int): String = "0.jpg"
                    override suspend fun source(pageIndex: Int): Source = Buffer()
                    override suspend fun extractTo(pageIndex: Int, sink: Sink) {
                        extractCount++
                        sink.write(byteArrayOf(42, 43, 44, 45), 0, 4)
                    }

                    override fun close() = Unit
                }
            },
        )
        val repo = BookPageRepositoryImpl(pool)
        val session = repo.openSession(book)

        val first = fetchPageResult(pool, book, 0)
        val second = fetchPageResult(pool, book, 0)
        val third = fetchPageResult(pool, book, 0)

        assertEquals(DataSource.NETWORK, first.first)
        assertEquals(DataSource.MEMORY, second.first)
        assertEquals(DataSource.MEMORY, third.first)
        assertContentEquals(byteArrayOf(42, 43, 44, 45), first.second)
        assertContentEquals(byteArrayOf(42, 43, 44, 45), second.second)
        assertContentEquals(byteArrayOf(42, 43, 44, 45), third.second)
        assertEquals(1, extractCount)

        session.close()
        advanceUntilIdle()
    }

    @Test
    fun clearPageCacheClearsOnlyTargetBookInMemoryLru() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val otherBook = BookFile(
            bookshelfId = book.bookshelfId,
            name = "vol2.cbz",
            parent = book.parent,
            path = "/manga/vol2.cbz",
            size = book.size,
            lastModifier = book.lastModifier,
            isHidden = false,
            totalPageCount = book.totalPageCount,
        )
        val otherBookshelfBook = book.copy(bookshelfId = BookshelfId(2))
        val extractCounts = mutableMapOf<String, Int>()
        val pool = BookPageReaderPool(
            remoteStorageClientFactory = object : RemoteStorageClient.Factory {
                override fun create(bookshelf: Bookshelf): RemoteStorageClient =
                    object : RemoteStorageClient {
                        override suspend fun exists(path: String): Boolean = true
                        override suspend fun listFiles(
                            file: File,
                            resolveImageFolder: Boolean,
                            filter: (File) -> Boolean,
                        ): List<File> = emptyList()

                        override suspend fun file(
                            path: String,
                            resolveImageFolder: Boolean,
                        ): File = error("Unused")

                        override suspend fun pageCount(book: Book): Int = 1
                        override suspend fun fileReader(book: Book): BookFileReader =
                            object : BookFileReader {
                                override suspend fun pageCount(): Int = 1
                                override suspend fun fileSize(pageIndex: Int): Long = 2L
                                override suspend fun fileName(pageIndex: Int): String = "0.jpg"
                                override suspend fun source(pageIndex: Int): Source = Buffer()
                                override suspend fun extractTo(pageIndex: Int, sink: Sink) {
                                    val key = "${book.bookshelfId.value}:${book.path}"
                                    extractCounts[key] = (extractCounts[key] ?: 0) + 1
                                    sink.write(byteArrayOf(1, 2), 0, 2)
                                }

                                override fun close() = Unit
                            }

                        override suspend fun getAttribute(path: String): FileAttribute? = null
                        override suspend fun getFileSize(path: String): Long = 0L
                    }
            },
            bookshelfRepository = StubBookshelfRepository { flowOf(ShareContents) },
            downloadRepository = StubDownloadRepository(),
            localDownloadReader = StubLocalDownloadReader(),
            ioDispatcher = dispatcher,
        )
        val repo = BookPageRepositoryImpl(pool)
        val session1 = repo.openSession(book)
        val session2 = repo.openSession(otherBook)
        val session3 = repo.openSession(otherBookshelfBook)

        assertEquals(DataSource.NETWORK, fetchPageResult(pool, book, 0).first)
        assertEquals(DataSource.NETWORK, fetchPageResult(pool, otherBook, 0).first)
        assertEquals(DataSource.NETWORK, fetchPageResult(pool, otherBookshelfBook, 0).first)

        pool.clearPageCache(bookshelfId = book.bookshelfId, paths = setOf(book.path))

        assertEquals(DataSource.NETWORK, fetchPageResult(pool, book, 0).first)
        assertEquals(DataSource.MEMORY, fetchPageResult(pool, otherBook, 0).first)
        assertEquals(DataSource.MEMORY, fetchPageResult(pool, otherBookshelfBook, 0).first)
        assertEquals(2, extractCounts["1:/manga/vol1.cbz"])
        assertEquals(1, extractCounts["1:/manga/vol2.cbz"])
        assertEquals(1, extractCounts["2:/manga/vol1.cbz"])

        session1.close()
        session2.close()
        session3.close()
        advanceUntilIdle()
    }

    @Test
    fun pageByteLruCacheEvictsByEntryCountAndUpdatesMruOnAccess() {
        val cache = PageByteLruCache(maxEntries = 2, maxBytes = 100)
        cache.put(0, byteArrayOf(0))
        cache.put(1, byteArrayOf(1))
        // Access page 0 so page 1 becomes least recently used
        assertContentEquals(byteArrayOf(0), cache.get(0))

        cache.put(2, byteArrayOf(2))

        assertContentEquals(byteArrayOf(0), cache.get(0))
        assertNull(cache.get(1))
        assertContentEquals(byteArrayOf(2), cache.get(2))
    }

    @Test
    fun pageByteLruCacheEvictsByByteBudgetAndSkipsOversizedEntry() {
        val cache = PageByteLruCache(maxEntries = 10, maxBytes = 5)
        cache.put(0, byteArrayOf(1, 2, 3))
        cache.put(1, byteArrayOf(4, 5, 6))

        assertNull(cache.get(0))
        assertContentEquals(byteArrayOf(4, 5, 6), cache.get(1))

        cache.put(2, byteArrayOf(1, 2, 3, 4, 5, 6))
        assertNull(cache.get(2))
        assertContentEquals(byteArrayOf(4, 5, 6), cache.get(1))

        cache.clear()
        assertNull(cache.get(1))
    }

    @Test
    fun inFlightFetcherKeepsReaderAliveWhenScreenLeaseClosesMidRead() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val enteredExtract = CompletableDeferred<Unit>()
        val allowFinishExtract = CompletableDeferred<Unit>()
        var readerClosed = false

        val pool = createPool(
            dispatcher = dispatcher,
            onCreateReader = {
                object : BookFileReader {
                    override suspend fun pageCount(): Int = 1
                    override suspend fun fileSize(pageIndex: Int): Long = 3L
                    override suspend fun fileName(pageIndex: Int): String = "0.jpg"
                    override suspend fun source(pageIndex: Int): Source = Buffer()
                    override suspend fun extractTo(pageIndex: Int, sink: Sink) {
                        enteredExtract.complete(Unit)
                        allowFinishExtract.await()
                        check(!readerClosed) { "Use-after-close detected during extractTo" }
                        sink.write(byteArrayOf(1, 2, 3), 0, 3)
                    }

                    override fun close() {
                        readerClosed = true
                    }
                }
            },
        )
        val repo = BookPageRepositoryImpl(pool)
        val session = repo.openSession(book)

        val fetchJob = async {
            fetchPageBytes(pool, book, 0)
        }
        enteredExtract.await()

        // Screen navigates away while Fetcher is actively reading
        session.close()
        runCurrent()
        assertFalse(readerClosed)

        allowFinishExtract.complete(Unit)
        val bytes = fetchJob.await()
        advanceUntilIdle()

        assertContentEquals(byteArrayOf(1, 2, 3), bytes)
        assertTrue(readerClosed)
    }

    @Test
    fun deletedBookshelfFailsFastOnCacheMissWithoutCreatingRemoteStorageClient() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var clientCreated = false
        val deletedSmb = SmbServer(
            id = BookshelfId(1),
            displayName = "NAS",
            host = "192.168.1.10",
            port = 445,
            auth = SmbServer.Auth.Guest,
            isDeleted = true,
        )
        val pool = BookPageReaderPool(
            remoteStorageClientFactory = object : RemoteStorageClient.Factory {
                override fun create(bookshelf: Bookshelf): RemoteStorageClient {
                    clientCreated = true
                    error("Must not connect to deleted bookshelf")
                }
            },
            bookshelfRepository = StubBookshelfRepository { flowOf(deletedSmb) },
            downloadRepository = StubDownloadRepository(),
            localDownloadReader = StubLocalDownloadReader(),
            ioDispatcher = dispatcher,
        )

        assertFailsWith<IllegalStateException> {
            fetchPageBytes(pool, book, 0)
        }
        assertFalse(clientCreated)
    }

    @Test
    fun closeAllReleasesIdlePooledReadersImmediatelyAndDefersActiveOnes() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val enteredExtract = CompletableDeferred<Unit>()
        val allowFinishExtract = CompletableDeferred<Unit>()
        var idleBookClosed = false
        var activeBookClosed = false
        val activeBook = BookFile(
            bookshelfId = BookshelfId(1),
            name = "vol2.cbz",
            parent = "/manga",
            path = "/manga/vol2.cbz",
            size = 8192L,
            lastModifier = 200L,
            isHidden = false,
            totalPageCount = 1,
        )

        val pool = BookPageReaderPool(
            remoteStorageClientFactory = object : RemoteStorageClient.Factory {
                override fun create(bookshelf: Bookshelf): RemoteStorageClient =
                    object : RemoteStorageClient {
                        override suspend fun exists(path: String): Boolean = true
                        override suspend fun listFiles(
                            file: File,
                            resolveImageFolder: Boolean,
                            filter: (File) -> Boolean,
                        ): List<File> = emptyList()

                        override suspend fun file(
                            path: String,
                            resolveImageFolder: Boolean,
                        ): File = error("Unused")

                        override suspend fun pageCount(book: Book): Int = 1
                        override suspend fun fileReader(book: Book): BookFileReader =
                            if (book.path == activeBook.path) {
                                object : BookFileReader {
                                    override suspend fun pageCount(): Int = 1
                                    override suspend fun fileSize(pageIndex: Int): Long = 2L
                                    override suspend fun fileName(pageIndex: Int): String = "0.jpg"
                                    override suspend fun source(pageIndex: Int): Source = Buffer()
                                    override suspend fun extractTo(pageIndex: Int, sink: Sink) {
                                        enteredExtract.complete(Unit)
                                        allowFinishExtract.await()
                                        check(!activeBookClosed)
                                        sink.write(byteArrayOf(9, 9), 0, 2)
                                    }

                                    override fun close() {
                                        activeBookClosed = true
                                    }
                                }
                            } else {
                                FakePageReader(onClose = { idleBookClosed = true })
                            }

                        override suspend fun getAttribute(path: String): FileAttribute? = null
                        override suspend fun getFileSize(path: String): Long = 0L
                    }
            },
            bookshelfRepository = StubBookshelfRepository { flowOf(ShareContents) },
            downloadRepository = StubDownloadRepository(),
            localDownloadReader = StubLocalDownloadReader(),
            ioDispatcher = dispatcher,
        )
        val repo = BookPageRepositoryImpl(pool)

        val _ = repo.openSession(book)
        val _ = fetchPageBytes(pool, book, 0)
        assertFalse(idleBookClosed)

        val _ = repo.openSession(activeBook)
        val activeFetch = async { fetchPageBytes(pool, activeBook, 0) }
        enteredExtract.await()

        pool.closeAll()
        assertTrue(idleBookClosed)
        assertFalse(activeBookClosed)

        allowFinishExtract.complete(Unit)
        assertContentEquals(byteArrayOf(9, 9), activeFetch.await())
        assertTrue(activeBookClosed)
    }

    @Test
    fun externalShareContentsBookResolvesWithoutQueryingBookshelfRepository() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val externalBook = book.copy(bookshelfId = BookshelfId())
        var capturedBookshelf: Bookshelf? = null
        val pool = BookPageReaderPool(
            remoteStorageClientFactory = object : RemoteStorageClient.Factory {
                override fun create(bookshelf: Bookshelf): RemoteStorageClient {
                    capturedBookshelf = bookshelf
                    return FakeRemoteStorageClient { FakePageReader(onClose = {}) }
                }
            },
            bookshelfRepository = StubBookshelfRepository {
                error("BookshelfRepository must not be queried for ShareContents")
            },
            downloadRepository = StubDownloadRepository(),
            localDownloadReader = StubLocalDownloadReader(),
            ioDispatcher = dispatcher,
        )
        val repo = BookPageRepositoryImpl(pool)

        val session = repo.openSession(externalBook)
        val bytes = fetchPageBytes(pool, externalBook, 0)
        session.close()
        advanceUntilIdle()

        assertContentEquals(byteArrayOf(10, 20, 0), bytes)
        assertEquals(ShareContents, capturedBookshelf)
    }

    @Test
    fun closeIdleReadersClosesIdleReaderWhilePreservingScreenLeaseForSubsequentPages() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var readerOpenCount = 0
        var readerCloseCount = 0
        val pool = createPool(
            dispatcher = dispatcher,
            onCreateReader = {
                readerOpenCount++
                FakePageReader(onClose = { readerCloseCount++ })
            },
        )
        val repo = BookPageRepositoryImpl(pool)

        val session = repo.openSession(book)
        assertContentEquals(byteArrayOf(10, 20, 0), fetchPageBytes(pool, book, 0))
        assertEquals(1, readerOpenCount)
        assertEquals(0, readerCloseCount)

        // Simulates ON_STOP while BookScreen stays open
        repo.closeIdleReaders()
        assertEquals(1, readerCloseCount)

        // Returning to foreground and loading another uncached page reopens a fresh reader
        assertContentEquals(byteArrayOf(10, 20, 1), fetchPageBytes(pool, book, 1))
        assertEquals(2, readerOpenCount)
        assertEquals(1, readerCloseCount)

        // Active screen lease is preserved, so the next page reuses the reopened reader
        assertContentEquals(byteArrayOf(10, 20, 2), fetchPageBytes(pool, book, 2))
        assertEquals(2, readerOpenCount)
        assertEquals(1, readerCloseCount)

        session.close()
        advanceUntilIdle()
        assertEquals(2, readerCloseCount)
    }

    @Test
    fun closeIdleReadersDefersClosingActiveReaderUntilBorrowCompletes() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val enteredExtract = CompletableDeferred<Unit>()
        val allowFinishExtract = CompletableDeferred<Unit>()
        var readerOpenCount = 0
        var readerCloseCount = 0
        val pool = createPool(
            dispatcher = dispatcher,
            onCreateReader = {
                val id = ++readerOpenCount
                object : BookFileReader {
                    override suspend fun pageCount(): Int = 2
                    override suspend fun fileSize(pageIndex: Int): Long = 3L
                    override suspend fun fileName(pageIndex: Int): String = "$pageIndex.jpg"
                    override suspend fun source(pageIndex: Int): Source = Buffer()
                    override suspend fun extractTo(pageIndex: Int, sink: Sink) {
                        if (id == 1) {
                            enteredExtract.complete(Unit)
                            allowFinishExtract.await()
                        }
                        sink.write(byteArrayOf(id.toByte(), pageIndex.toByte()), 0, 2)
                    }

                    override fun close() {
                        readerCloseCount++
                    }
                }
            },
        )
        val repo = BookPageRepositoryImpl(pool)
        val session = repo.openSession(book)

        val activeFetch = async { fetchPageBytes(pool, book, 0) }
        enteredExtract.await()

        repo.closeIdleReaders()
        assertEquals(0, readerCloseCount)

        allowFinishExtract.complete(Unit)
        assertContentEquals(byteArrayOf(1, 0), activeFetch.await())
        assertEquals(1, readerCloseCount)

        assertContentEquals(byteArrayOf(2, 1), fetchPageBytes(pool, book, 1))
        assertEquals(2, readerOpenCount)

        session.close()
        advanceUntilIdle()
        assertEquals(2, readerCloseCount)
    }

    @Test
    fun staleReusedReaderFailureClosesOldReaderAndRetriesOnceWithFreshReader() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var readerOpenCount = 0
        var readerCloseCount = 0
        val pool = createPool(
            dispatcher = dispatcher,
            onCreateReader = {
                val id = ++readerOpenCount
                object : BookFileReader {
                    override suspend fun pageCount(): Int = 2
                    override suspend fun fileSize(pageIndex: Int): Long = 3L
                    override suspend fun fileName(pageIndex: Int): String = "$pageIndex.jpg"
                    override suspend fun source(pageIndex: Int): Source = Buffer()
                    override suspend fun extractTo(pageIndex: Int, sink: Sink) {
                        if (id == 1 && pageIndex == 1) {
                            // Simulate partial write before connection drop failure
                            sink.write(byteArrayOf(99, 98), 0, 2)
                            throw IOException("Connection reset by peer")
                        }
                        sink.write(byteArrayOf(id.toByte(), pageIndex.toByte(), 7), 0, 3)
                    }

                    override fun close() {
                        readerCloseCount++
                    }
                }
            },
        )
        val repo = BookPageRepositoryImpl(pool)
        val session = repo.openSession(book)

        assertContentEquals(byteArrayOf(1, 0, 7), fetchPageBytes(pool, book, 0))
        assertEquals(1, readerOpenCount)
        assertEquals(0, readerCloseCount)

        // Reused reader #1 fails mid-write on page 1; pool closes #1 and retries once with #2
        val page1Bytes = fetchPageBytes(pool, book, 1)
        assertContentEquals(byteArrayOf(2, 1, 7), page1Bytes)
        assertEquals(2, readerOpenCount)
        assertEquals(1, readerCloseCount)

        session.close()
        advanceUntilIdle()
        assertEquals(2, readerCloseCount)
    }

    @Test
    fun freshReaderFailureClosesBrokenReaderWithoutRetryingAndAllowsSubsequentReload() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var readerOpenCount = 0
        var readerCloseCount = 0
        val pool = createPool(
            dispatcher = dispatcher,
            onCreateReader = {
                val id = ++readerOpenCount
                object : BookFileReader {
                    override suspend fun pageCount(): Int = 1
                    override suspend fun fileSize(pageIndex: Int): Long = 3L
                    override suspend fun fileName(pageIndex: Int): String = "$pageIndex.jpg"
                    override suspend fun source(pageIndex: Int): Source = Buffer()
                    override suspend fun extractTo(pageIndex: Int, sink: Sink) {
                        if (id == 1) {
                            throw IOException("Transient read error on fresh reader")
                        }
                        sink.write(byteArrayOf(5, 6, 7), 0, 3)
                    }

                    override fun close() {
                        readerCloseCount++
                    }
                }
            },
        )
        val repo = BookPageRepositoryImpl(pool)
        val session = repo.openSession(book)

        assertFailsWith<IOException> {
            fetchPageBytes(pool, book, 0)
        }
        assertEquals(1, readerOpenCount)
        assertEquals(1, readerCloseCount)

        // Manual reload opens a new reader and succeeds
        assertContentEquals(byteArrayOf(5, 6, 7), fetchPageBytes(pool, book, 0))
        assertEquals(2, readerOpenCount)

        session.close()
        advanceUntilIdle()
        assertEquals(2, readerCloseCount)
    }

    @Test
    fun cancellationDuringReadDoesNotClosePooledReader() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var readerOpenCount = 0
        var readerCloseCount = 0
        val pool = createPool(
            dispatcher = dispatcher,
            onCreateReader = {
                readerOpenCount++
                object : BookFileReader {
                    override suspend fun pageCount(): Int = 2
                    override suspend fun fileSize(pageIndex: Int): Long = 3L
                    override suspend fun fileName(pageIndex: Int): String = "$pageIndex.jpg"
                    override suspend fun source(pageIndex: Int): Source = Buffer()
                    override suspend fun extractTo(pageIndex: Int, sink: Sink) {
                        if (pageIndex == 0) {
                            throw CancellationException("Page swipe cancelled")
                        }
                        sink.write(byteArrayOf(10, 20, pageIndex.toByte()), 0, 3)
                    }

                    override fun close() {
                        readerCloseCount++
                    }
                }
            },
        )
        val repo = BookPageRepositoryImpl(pool)
        val session = repo.openSession(book)

        assertFailsWith<CancellationException> {
            fetchPageBytes(pool, book, 0)
        }
        assertEquals(1, readerOpenCount)
        assertEquals(0, readerCloseCount)

        assertContentEquals(byteArrayOf(10, 20, 1), fetchPageBytes(pool, book, 1))
        assertEquals(1, readerOpenCount)
        assertEquals(0, readerCloseCount)

        session.close()
        advanceUntilIdle()
        assertEquals(1, readerCloseCount)
    }

    @OptIn(ExperimentalCoroutinesApi::class, InternalDataApi::class)
    @Test
    fun closeReadersForForceClosesMatchingReadersEvenWhileSessionIsActive() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val closedPaths = mutableListOf<String>()
        val pool = BookPageReaderPool(
            remoteStorageClientFactory = object : RemoteStorageClient.Factory {
                override fun create(bookshelf: Bookshelf): RemoteStorageClient =
                    object : RemoteStorageClient {
                        override suspend fun exists(path: String): Boolean = true
                        override suspend fun listFiles(
                            file: File,
                            resolveImageFolder: Boolean,
                            filter: (File) -> Boolean,
                        ): List<File> = emptyList()

                        override suspend fun file(path: String, resolveImageFolder: Boolean): File =
                            error("Unused")

                        override suspend fun pageCount(book: Book): Int = book.totalPageCount
                        override suspend fun fileReader(book: Book): BookFileReader =
                            FakePageReader(onClose = { closedPaths.add(book.path) })

                        override suspend fun getAttribute(path: String): FileAttribute? = null
                        override suspend fun getFileSize(path: String): Long = 0L
                    }
            },
            bookshelfRepository = StubBookshelfRepository { id ->
                flowOf(
                    SmbServer(
                        id = id,
                        displayName = "shelf",
                        host = "127.0.0.1",
                        port = 445,
                        auth = SmbServer.Auth.Guest,
                    ),
                )
            },
            downloadRepository = StubDownloadRepository(),
            localDownloadReader = StubLocalDownloadReader(),
            ioDispatcher = dispatcher,
        )
        val repo = BookPageRepositoryImpl(pool)
        val shelf1 = BookshelfId(1)
        val shelf2 = BookshelfId(2)
        val bookA = BookFile(shelf1, "a.cbz", "/dir", "/dir/a.cbz", 10L, 1L, false)
        val bookB = BookFile(shelf1, "b.cbz", "/dir/sub", "/dir/sub/b.cbz", 10L, 1L, false)
        val bookOtherDir = BookFile(shelf1, "c.cbz", "/dir2", "/dir2/c.cbz", 10L, 1L, false)
        val bookOtherShelf = BookFile(shelf2, "d.cbz", "/dir", "/dir/d.cbz", 10L, 1L, false)

        val sessionA = repo.openSession(bookA)
        val sessionB = repo.openSession(bookB)
        val sessionC = repo.openSession(bookOtherDir)
        val sessionD = repo.openSession(bookOtherShelf)
        fetchPageBytes(pool, bookA, 0)
        fetchPageBytes(pool, bookB, 0)
        fetchPageBytes(pool, bookOtherDir, 0)
        fetchPageBytes(pool, bookOtherShelf, 0)
        assertTrue(closedPaths.isEmpty())

        // Exact file close
        repo.closeReadersFor(shelf1, "/dir/a.cbz")
        assertEquals(listOf("/dir/a.cbz"), closedPaths)

        // Prefix close (/dir matches /dir/sub/b.cbz, NOT /dir2/c.cbz or shelf2)
        repo.closeReadersFor(shelf1, "/dir")
        assertEquals(listOf("/dir/a.cbz", "/dir/sub/b.cbz"), closedPaths)

        // Entire bookshelf close (null prefix closes /dir2/c.cbz, NOT shelf2)
        repo.closeReadersFor(shelf1, null)
        assertEquals(listOf("/dir/a.cbz", "/dir/sub/b.cbz", "/dir2/c.cbz"), closedPaths)

        // Other bookshelf reader remains unaffected until its session closes
        sessionA.close()
        sessionB.close()
        sessionC.close()
        advanceUntilIdle()
        assertEquals(listOf("/dir/a.cbz", "/dir/sub/b.cbz", "/dir2/c.cbz"), closedPaths)

        sessionD.close()
        advanceUntilIdle()
        assertEquals(
            listOf("/dir/a.cbz", "/dir/sub/b.cbz", "/dir2/c.cbz", "/dir/d.cbz"),
            closedPaths,
        )
    }

    private suspend fun fetchPageBytes(
        pool: BookPageReaderPool,
        targetBook: Book,
        pageIndex: Int,
    ): ByteArray = fetchPageResult(pool, targetBook, pageIndex).second

    private suspend fun fetchPageResult(
        pool: BookPageReaderPool,
        targetBook: Book,
        pageIndex: Int,
    ): Pair<DataSource, ByteArray> {
        val fetcher = BookPageImageFetcher(
            data = BookPageImage.from(targetBook, pageIndex),
            bookPageReaderPool = pool,
            semaphore = Semaphore(6),
        )
        val result = fetcher.fetch()
        assertIs<SourceFetchResult>(result)
        val bytes = result.source.use { imageSource ->
            imageSource.source().readByteArray()
        }
        return result.dataSource to bytes
    }

    private fun createPool(
        dispatcher: CoroutineDispatcher,
        onCreateReader: () -> BookFileReader,
    ): BookPageReaderPool = BookPageReaderPool(
        remoteStorageClientFactory = object : RemoteStorageClient.Factory {
            override fun create(bookshelf: Bookshelf): RemoteStorageClient =
                FakeRemoteStorageClient(onCreateReader)
        },
        bookshelfRepository = StubBookshelfRepository { flowOf(ShareContents) },
        downloadRepository = StubDownloadRepository(),
        localDownloadReader = StubLocalDownloadReader(),
        ioDispatcher = dispatcher,
    )

    private class FakePageReader(private val onClose: () -> Unit) : BookFileReader {
        override suspend fun pageCount(): Int = 3
        override suspend fun fileSize(pageIndex: Int): Long = 3L
        override suspend fun fileName(pageIndex: Int): String = "$pageIndex.jpg"
        override suspend fun source(pageIndex: Int): Source = Buffer().apply {
            write(byteArrayOf(10, 20, pageIndex.toByte()))
        }

        override suspend fun extractTo(pageIndex: Int, sink: Sink) {
            sink.write(byteArrayOf(10, 20, pageIndex.toByte()), 0, 3)
        }

        override fun close() {
            onClose()
        }
    }

    private class FakeRemoteStorageClient(private val onCreateReader: () -> BookFileReader) :
        RemoteStorageClient {
        override suspend fun exists(path: String): Boolean = true
        override suspend fun listFiles(
            file: File,
            resolveImageFolder: Boolean,
            filter: (File) -> Boolean,
        ): List<File> = emptyList()

        override suspend fun file(path: String, resolveImageFolder: Boolean): File = error("Unused")
        override suspend fun pageCount(book: Book): Int = book.totalPageCount
        override suspend fun fileReader(book: Book): BookFileReader = onCreateReader()
        override suspend fun getAttribute(path: String): FileAttribute? = null
        override suspend fun getFileSize(path: String): Long = 0L
    }

    private class StubBookshelfRepository(private val onFlow: (BookshelfId) -> Flow<Bookshelf?>) :
        BookshelfRepository {
        override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> = onFlow(bookshelfId)
        override suspend fun upsertBookshelf(
            bookshelf: Bookshelf,
            rootFolder: IFolder,
        ): BookshelfRepository.UpsertResult? = error("Unused")

        override fun pagingSource(pagingConfig: PagingConfig): Flow<PagingData<BookshelfFolder>> =
            error("Unused")

        override fun allBookshelf(): Resource<Flow<List<Bookshelf>>, Resource.SystemError> =
            error("Unused")

        override suspend fun updateDeleted(bookshelfId: BookshelfId, isDeleted: Boolean): Unit =
            error("Unused")
    }

    private class StubDownloadRepository : DownloadRepository {
        override fun observeAll(): Flow<List<DownloadTask>> = flowOf(emptyList())
        override fun observeByBookshelf(bookshelfId: BookshelfId): Flow<List<DownloadTask>> =
            flowOf(emptyList())
        override fun observeBySource(
            bookshelfId: BookshelfId,
            filePath: String,
        ): Flow<DownloadTask?> = flowOf(null)
        override suspend fun findBySource(
            bookshelfId: BookshelfId,
            filePath: String,
        ): DownloadTask? = null
        override suspend fun findCompletedBySource(
            bookshelfId: BookshelfId,
            filePath: String,
        ): DownloadTask? = null
        override suspend fun findNextQueued(): DownloadTask? = null
        override suspend fun findByStatuses(statuses: Set<DownloadStatus>): List<DownloadTask> =
            emptyList()
        override suspend fun findCompletedReadTasks(): List<DownloadTask> = emptyList()
        override suspend fun ensureSourceFilesExist(
            bookshelfId: BookshelfId,
            books: List<Book>,
            ancestorFolders: List<Folder>,
        ) = Unit
        override suspend fun upsert(task: DownloadTask) = Unit
        override suspend fun upsertAll(tasks: List<DownloadTask>) = Unit
        override suspend fun updateStatus(
            bookshelfId: BookshelfId,
            filePath: String,
            status: DownloadStatus,
            errorMessage: String?,
        ) = Unit
        override suspend fun markCompleted(bookshelfId: BookshelfId, filePath: String, size: Long) =
            Unit
        override suspend fun updateProgress(
            bookshelfId: BookshelfId,
            filePath: String,
            bytesDownloaded: Long,
            totalBytes: Long,
            filesDownloaded: Int,
            totalFiles: Int,
        ) = Unit
        override suspend fun resetDownloadingToQueued(): Int = 0
        override suspend fun deleteBySource(bookshelfId: BookshelfId, filePath: String) = Unit
        override suspend fun deleteByBookshelf(bookshelfId: BookshelfId) = Unit
        override suspend fun deleteAll() = Unit
    }

    private class StubLocalDownloadReader : LocalDownloadReader {
        override suspend fun exists(bookshelfId: BookshelfId, filePath: String): Boolean = false
        override suspend fun fileReader(
            bookshelfId: BookshelfId,
            filePath: String,
            isFolder: Boolean,
        ): BookFileReader = error("Unused")
        override suspend fun pageCount(
            bookshelfId: BookshelfId,
            filePath: String,
            isFolder: Boolean,
        ): Int = 0
    }
}
