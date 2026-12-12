/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.coil.impl

import androidx.paging.PagingConfig
import androidx.paging.PagingData
import coil3.PlatformContext
import coil3.decode.DataSource
import coil3.disk.DiskCache
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import com.sorrowblue.comicviewer.data.coil.fetcher.page.BookPageImageFetcher
import com.sorrowblue.comicviewer.domain.model.book.BookPageImage
import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfFolder
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.bookshelf.ShareContents
import com.sorrowblue.comicviewer.domain.model.bookshelf.SmbServer
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.file.FileAttribute
import com.sorrowblue.comicviewer.domain.model.file.IFolder
import com.sorrowblue.comicviewer.domain.model.settings.BookSettings
import com.sorrowblue.comicviewer.domain.model.settings.CollectionSettings
import com.sorrowblue.comicviewer.domain.model.settings.DisplaySettings
import com.sorrowblue.comicviewer.domain.model.settings.FolderSettings
import com.sorrowblue.comicviewer.domain.model.settings.SecuritySettings
import com.sorrowblue.comicviewer.domain.model.settings.Settings
import com.sorrowblue.comicviewer.domain.model.settings.ViewerSettings
import com.sorrowblue.comicviewer.domain.model.settings.folder.FolderDisplaySettings
import com.sorrowblue.comicviewer.domain.model.settings.folder.ImageFormat
import com.sorrowblue.comicviewer.domain.repository.BookshelfRepository
import com.sorrowblue.comicviewer.domain.repository.SettingsRepository
import com.sorrowblue.comicviewer.domain.repository.file.BookFileReader
import com.sorrowblue.comicviewer.domain.repository.storage.RemoteStorageClient
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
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
import okio.FileSystem as OkioFileSystem
import okio.Path
import okio.SYSTEM

@OptIn(ExperimentalCoroutinesApi::class, InternalDataApi::class)
class BookPageRepositoryImplTest {

    private lateinit var cacheDir: Path
    private lateinit var diskCache: DiskCache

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

    @BeforeTest
    fun setUp() {
        cacheDir = OkioFileSystem.SYSTEM_TEMPORARY_DIRECTORY.resolve(
            "book_page_repo_test_${Random.nextLong().toULong()}",
        )
        diskCache = DiskCache.Builder()
            .directory(cacheDir)
            .build()
    }

    @AfterTest
    fun tearDown() {
        diskCache.shutdown()
        OkioFileSystem.SYSTEM.deleteRecursively(cacheDir)
    }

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
    fun cacheHitReturnsBytesWithoutOpeningRemoteStorageClientEvenWhenDisconnected() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val seedPool = createPool(
            dispatcher = dispatcher,
            onCreateReader = {
                object : BookFileReader {
                    override suspend fun pageCount(): Int = 1
                    override suspend fun fileSize(pageIndex: Int): Long = 4L
                    override suspend fun fileName(pageIndex: Int): String = "0.jpg"
                    override suspend fun source(pageIndex: Int): Source = Buffer()
                    override suspend fun extractTo(pageIndex: Int, sink: Sink) {
                        sink.write(byteArrayOf(42, 43, 44, 45), 0, 4)
                    }

                    override fun close() = Unit
                }
            },
        )
        assertContentEquals(byteArrayOf(42, 43, 44, 45), fetchPageBytes(seedPool, book, 0))
        advanceUntilIdle()

        var clientCreated = false
        val offlinePool = BookPageReaderPool(
            remoteStorageClientFactory = object : RemoteStorageClient.Factory {
                override fun create(bookshelf: Bookshelf): RemoteStorageClient {
                    clientCreated = true
                    error("Should not create storage client on disk cache hit")
                }
            },
            bookshelfRepository = StubBookshelfRepository {
                error("Should not query bookshelf on disk cache hit")
            },
            ioDispatcher = dispatcher,
        )

        val fetcher = BookPageImageFetcher(
            data = BookPageImage.from(book, 0),
            options = Options(PlatformContext.INSTANCE),
            diskCacheLazy = lazyOf(diskCache),
            bookPageReaderPool = offlinePool,
            settingsRepository = StubSettingsRepository(),
            semaphore = Semaphore(6),
        )
        val fetchResult = fetcher.fetch()
        assertIs<SourceFetchResult>(fetchResult)
        assertEquals(DataSource.DISK, fetchResult.dataSource)
        val bytes = fetchResult.source.use { imageSource ->
            imageSource.source().readByteArray()
        }

        assertContentEquals(byteArrayOf(42, 43, 44, 45), bytes)
        assertFalse(clientCreated)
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

    private suspend fun fetchPageBytes(
        pool: BookPageReaderPool,
        targetBook: Book,
        pageIndex: Int,
    ): ByteArray {
        val fetcher = BookPageImageFetcher(
            data = BookPageImage.from(targetBook, pageIndex),
            options = Options(PlatformContext.INSTANCE),
            diskCacheLazy = lazyOf(diskCache),
            bookPageReaderPool = pool,
            settingsRepository = StubSettingsRepository(),
            semaphore = Semaphore(6),
        )
        val result = fetcher.fetch()
        assertIs<SourceFetchResult>(result)
        return result.source.use { imageSource ->
            imageSource.source().readByteArray()
        }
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

    private class StubSettingsRepository : SettingsRepository {
        override val viewerSettings: Flow<ViewerSettings> = flowOf(
            ViewerSettings(imageFormat = ImageFormat.ORIGINAL),
        )
        override val settings: Flow<Settings> get() = error("Unused")
        override suspend fun updateSettings(transform: suspend (Settings) -> Settings) = Unit
        override val displaySettings: Flow<DisplaySettings> get() = error("Unused")
        override suspend fun updateDisplaySettings(
            transform: suspend (DisplaySettings) -> DisplaySettings,
        ) = Unit

        override suspend fun updateViewerSettings(
            transform: suspend (ViewerSettings) -> ViewerSettings,
        ) = Unit

        override val bookSettings: Flow<BookSettings> get() = error("Unused")
        override suspend fun updateBookSettings(
            transform: suspend (BookSettings) -> BookSettings,
        ) = Unit

        override val folderDisplaySettings: Flow<FolderDisplaySettings> get() = error("Unused")
        override suspend fun updateFolderDisplaySettings(
            transform: suspend (FolderDisplaySettings) -> FolderDisplaySettings,
        ) = Unit

        override val folderSettings: Flow<FolderSettings> get() = error("Unused")
        override suspend fun updateFolderSettings(
            transform: suspend (FolderSettings) -> FolderSettings,
        ) = Unit

        override val securitySettings: Flow<SecuritySettings> get() = error("Unused")
        override suspend fun updateSecuritySettings(
            transform: suspend (SecuritySettings) -> SecuritySettings,
        ) = Unit

        override val collectionSettings: Flow<CollectionSettings> get() = error("Unused")
        override suspend fun updateCollectionSettings(
            transform: suspend (CollectionSettings) -> CollectionSettings,
        ) = Unit
    }
}
