/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.coil.fetcher.book

import androidx.paging.PagingConfig
import androidx.paging.PagingData
import coil3.PlatformContext
import coil3.disk.DiskCache
import coil3.request.Options
import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfFolder
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.bookshelf.DeviceStorage
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.download.DownloadStatus
import com.sorrowblue.comicviewer.domain.model.download.DownloadTask
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.BookFolder
import com.sorrowblue.comicviewer.domain.model.file.BookThumbnail
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.file.FileAttribute
import com.sorrowblue.comicviewer.domain.model.file.Folder
import com.sorrowblue.comicviewer.domain.model.file.IFolder
import com.sorrowblue.comicviewer.domain.model.search.SearchCondition
import com.sorrowblue.comicviewer.domain.model.settings.BookSettings
import com.sorrowblue.comicviewer.domain.model.settings.CollectionSettings
import com.sorrowblue.comicviewer.domain.model.settings.DisplaySettings
import com.sorrowblue.comicviewer.domain.model.settings.FolderSettings
import com.sorrowblue.comicviewer.domain.model.settings.SecuritySettings
import com.sorrowblue.comicviewer.domain.model.settings.Settings
import com.sorrowblue.comicviewer.domain.model.settings.ViewerSettings
import com.sorrowblue.comicviewer.domain.model.settings.folder.FolderDisplaySettings
import com.sorrowblue.comicviewer.domain.model.settings.folder.FolderThumbnailOrder
import com.sorrowblue.comicviewer.domain.model.settings.folder.SortType
import com.sorrowblue.comicviewer.domain.repository.BookshelfRepository
import com.sorrowblue.comicviewer.domain.repository.DownloadRepository
import com.sorrowblue.comicviewer.domain.repository.FileRepository
import com.sorrowblue.comicviewer.domain.repository.FileRepositoryQueryError
import com.sorrowblue.comicviewer.domain.repository.SettingsRepository
import com.sorrowblue.comicviewer.domain.repository.download.LocalDownloadReader
import com.sorrowblue.comicviewer.domain.repository.file.BookFileReader
import com.sorrowblue.comicviewer.domain.repository.storage.RemoteStorageClient
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.Sink
import kotlinx.io.Source
import okio.FileSystem as OkioFileSystem
import okio.Path
import okio.SYSTEM

@OptIn(InternalDataApi::class)
class BookThumbnailFetcherTest {

    private lateinit var cacheDir: Path
    private lateinit var diskCache: DiskCache

    @BeforeTest
    fun setUp() {
        cacheDir = OkioFileSystem.SYSTEM_TEMPORARY_DIRECTORY.resolve(
            "book_thumbnail_fetcher_test_${Random.nextLong().toULong()}",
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
    fun fetchWhenResolveImageFolderDisabledRevertsBookFolderToFolder() = runTest {
        val bookshelfId = BookshelfId(1)
        val bookFolder = BookFolder(
            bookshelfId = bookshelfId,
            name = "BLOODY MONDAY",
            parent = "/comic/",
            path = "/comic/BLOODY MONDAY/",
            size = 0L,
            lastModifier = 100L,
            isHidden = false,
            totalPageCount = 10,
        )
        var updatedFile: File? = null

        val fileRepository = object : StubFileRepositoryForThumbnailTest() {
            override suspend fun findBy(bookshelfId: BookshelfId, path: String): File = bookFolder
            override suspend fun updateFileType(file: File) {
                updatedFile = file
            }
        }
        val settingsRepository = StubSettingsRepositoryForThumbnailTest(
            FolderSettings(resolveImageFolder = false),
        )

        val fetcher = BookThumbnailFetcher(
            data = BookThumbnail.from(bookFolder),
            options = Options(PlatformContext.INSTANCE),
            diskCache = lazyOf(diskCache),
            remoteStorageClientFactory = object : RemoteStorageClient.Factory {
                override fun create(bookshelf: Bookshelf): RemoteStorageClient =
                    error("Should not contact remote storage")
            },
            bookshelfRepository = StubBookshelfRepositoryForThumbnailTest(null),
            fileRepository = fileRepository,
            settingsRepository = settingsRepository,
            downloadRepository = StubDownloadRepositoryForThumbnailTest(),
            localDownloadReader = StubLocalDownloadReaderForThumbnailTest(),
        )

        assertFailsWith<IllegalStateException> {
            fetcher.fetch()
        }
        assertEquals(bookFolder.toFolder(), updatedFile)
    }

    @Test
    fun fetchWhenBookFolderHasZeroPagesRevertsBookFolderToFolder() = runTest {
        val bookshelfId = BookshelfId(1)
        val bookshelf = DeviceStorage(bookshelfId, "Local", 0, false)
        val bookFolder = BookFolder(
            bookshelfId = bookshelfId,
            name = "EmptyFolder",
            parent = "/comic/",
            path = "/comic/EmptyFolder/",
            size = 0L,
            lastModifier = 100L,
            isHidden = false,
            totalPageCount = 0,
        )
        var updatedFile: File? = null

        val fileRepository = object : StubFileRepositoryForThumbnailTest() {
            override suspend fun findBy(bookshelfId: BookshelfId, path: String): File = bookFolder
            override suspend fun updateFileType(file: File) {
                updatedFile = file
            }
        }
        val settingsRepository = StubSettingsRepositoryForThumbnailTest(
            FolderSettings(resolveImageFolder = true),
        )
        val remoteStorageClient = object : StubRemoteStorageClientForThumbnailTest() {
            override suspend fun exists(path: String): Boolean = true
            override suspend fun fileReader(book: Book): BookFileReader = object : BookFileReader {
                override suspend fun source(pageIndex: Int): Source = error("Unexpected")
                override suspend fun extractTo(pageIndex: Int, sink: Sink): Unit =
                    error("Unexpected")
                override suspend fun fileName(pageIndex: Int): String = error("Unexpected")
                override suspend fun fileSize(pageIndex: Int): Long = error("Unexpected")
                override suspend fun pageCount(): Int = 0
                override fun close() = Unit
            }
        }

        val fetcher = BookThumbnailFetcher(
            data = BookThumbnail.from(bookFolder),
            options = Options(PlatformContext.INSTANCE),
            diskCache = lazyOf(diskCache),
            remoteStorageClientFactory = object : RemoteStorageClient.Factory {
                override fun create(bookshelf: Bookshelf): RemoteStorageClient = remoteStorageClient
            },
            bookshelfRepository = StubBookshelfRepositoryForThumbnailTest(bookshelf),
            fileRepository = fileRepository,
            settingsRepository = settingsRepository,
            downloadRepository = StubDownloadRepositoryForThumbnailTest(),
            localDownloadReader = StubLocalDownloadReaderForThumbnailTest(),
        )

        assertFailsWith<IllegalStateException> {
            fetcher.fetch()
        }
        assertEquals(bookFolder.toFolder(), updatedFile)
    }

    @Test
    fun fetchUsesLocalDownloadReaderWhenCompletedCopyExists() = runTest {
        val bookshelfId = BookshelfId(1)
        val bookFile = BookFile(
            bookshelfId = bookshelfId,
            name = "offline.cbz",
            parent = "/comic/",
            path = "/comic/offline.cbz",
            size = 100L,
            lastModifier = 100L,
            isHidden = false,
            totalPageCount = 0,
        )
        var localReaderUsed = false
        val fetcher = BookThumbnailFetcher(
            data = BookThumbnail.from(bookFile),
            options = Options(PlatformContext.INSTANCE),
            diskCache = lazyOf(diskCache),
            remoteStorageClientFactory = object : RemoteStorageClient.Factory {
                override fun create(bookshelf: Bookshelf): RemoteStorageClient =
                    error("Should not contact remote storage")
            },
            bookshelfRepository = StubBookshelfRepositoryForThumbnailTest(null),
            fileRepository = object : StubFileRepositoryForThumbnailTest() {
                override suspend fun findBy(bookshelfId: BookshelfId, path: String): File = bookFile
                override suspend fun updateAdditionalInfo(
                    path: String,
                    bookshelfId: BookshelfId,
                    cacheKey: String,
                    totalPage: Int,
                ) = Unit
            },
            settingsRepository = StubSettingsRepositoryForThumbnailTest(
                FolderSettings(resolveImageFolder = true),
            ),
            downloadRepository = StubDownloadRepositoryForThumbnailTest(
                completedTask = DownloadTask(
                    bookshelfId = bookshelfId,
                    filePath = bookFile.path,
                    fileName = bookFile.name,
                    isFolder = false,
                    status = DownloadStatus.COMPLETED,
                ),
            ),
            localDownloadReader = object : LocalDownloadReader {
                override suspend fun exists(bookshelfId: BookshelfId, filePath: String): Boolean =
                    true
                override suspend fun fileReader(
                    bookshelfId: BookshelfId,
                    filePath: String,
                    isFolder: Boolean,
                ): BookFileReader {
                    localReaderUsed = true
                    return object : BookFileReader {
                        override suspend fun source(pageIndex: Int): Source = kotlinx.io.Buffer()
                        override suspend fun extractTo(pageIndex: Int, sink: Sink) = Unit
                        override suspend fun fileName(pageIndex: Int): String = "0.jpg"
                        override suspend fun fileSize(pageIndex: Int): Long = 0L
                        override suspend fun pageCount(): Int = 10
                        override fun close() = Unit
                    }
                }
                override suspend fun pageCount(
                    bookshelfId: BookshelfId,
                    filePath: String,
                    isFolder: Boolean,
                ): Int = 10
            },
        )

        runCatching { fetcher.fetch() }
        assertEquals(true, localReaderUsed)
    }
}

private class StubDownloadRepositoryForThumbnailTest(
    private val completedTask: DownloadTask? = null,
) : DownloadRepository {
    override fun observeAll(): Flow<List<DownloadTask>> = flowOf(emptyList())
    override fun observeByBookshelf(bookshelfId: BookshelfId): Flow<List<DownloadTask>> =
        flowOf(emptyList())
    override fun observeBySource(bookshelfId: BookshelfId, filePath: String): Flow<DownloadTask?> =
        flowOf(completedTask)
    override suspend fun findBySource(bookshelfId: BookshelfId, filePath: String): DownloadTask? =
        completedTask
    override suspend fun findCompletedBySource(
        bookshelfId: BookshelfId,
        filePath: String,
    ): DownloadTask? = completedTask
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

private class StubLocalDownloadReaderForThumbnailTest : LocalDownloadReader {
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

private class StubBookshelfRepositoryForThumbnailTest(private val bookshelf: Bookshelf?) :
    BookshelfRepository {
    override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> = flowOf(bookshelf)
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

private class StubSettingsRepositoryForThumbnailTest(folderSettingsValue: FolderSettings) :
    SettingsRepository {
    override val settings: Flow<Settings> = flowOf(Settings())
    override suspend fun updateSettings(transform: suspend (Settings) -> Settings) = Unit
    override val displaySettings: Flow<DisplaySettings> = flowOf(DisplaySettings())
    override suspend fun updateDisplaySettings(
        transform: suspend (DisplaySettings) -> DisplaySettings,
    ) = Unit
    override val viewerSettings: Flow<ViewerSettings> = flowOf(ViewerSettings())
    override suspend fun updateViewerSettings(
        transform: suspend (ViewerSettings) -> ViewerSettings,
    ) = Unit
    override val bookSettings: Flow<BookSettings> = flowOf(BookSettings())
    override suspend fun updateBookSettings(transform: suspend (BookSettings) -> BookSettings) =
        Unit
    override val folderDisplaySettings: Flow<FolderDisplaySettings> =
        flowOf(FolderDisplaySettings())
    override suspend fun updateFolderDisplaySettings(
        transform: suspend (FolderDisplaySettings) -> FolderDisplaySettings,
    ) = Unit
    override val folderSettings: Flow<FolderSettings> = flowOf(folderSettingsValue)
    override suspend fun updateFolderSettings(
        transform: suspend (FolderSettings) -> FolderSettings,
    ) = Unit
    override val collectionSettings: Flow<CollectionSettings> = flowOf(CollectionSettings())
    override suspend fun updateCollectionSettings(
        transform: suspend (CollectionSettings) -> CollectionSettings,
    ) = Unit
    override val securitySettings: Flow<SecuritySettings> = flowOf(SecuritySettings())
    override suspend fun updateSecuritySettings(
        transform: suspend (SecuritySettings) -> SecuritySettings,
    ) = Unit
}

private open class StubRemoteStorageClientForThumbnailTest : RemoteStorageClient {
    override suspend fun exists(path: String): Boolean = error("Unused")
    override suspend fun listFiles(
        file: File,
        resolveImageFolder: Boolean,
        filter: (File) -> Boolean,
    ): List<File> = error("Unused")
    override suspend fun file(path: String, resolveImageFolder: Boolean): File = error("Unused")
    override suspend fun pageCount(book: Book): Int = error("Unused")
    override suspend fun fileReader(book: Book): BookFileReader = error("Unused")
    override suspend fun getAttribute(path: String): FileAttribute? = error("Unused")
    override suspend fun getFileSize(path: String): Long = error("Unused")
}

private open class StubFileRepositoryForThumbnailTest : FileRepository {
    override fun pagingDataFlow(
        pagingConfig: PagingConfig,
        bookshelf: Bookshelf,
        file: File,
        searchCondition: () -> SearchCondition,
    ): Flow<PagingData<File>> = error("Unused")
    override fun pagingSourceBookThumbnail(
        pagingConfig: PagingConfig,
        bookshelf: Bookshelf,
        file: File,
        searchCondition: () -> SearchCondition,
    ): Flow<PagingData<BookThumbnail>> = error("Unused")
    override fun pagingDataFlow(
        pagingConfig: PagingConfig,
        bookshelfId: BookshelfId?,
        searchCondition: () -> SearchCondition,
    ): Flow<PagingData<File>> = error("Unused")
    override suspend fun addUpdate(file: File): Unit = error("Unused")
    override suspend fun updateHistory(
        path: String,
        bookshelfId: BookshelfId,
        lastReadPage: Int,
        lastReading: Long,
    ): Unit = error("Unused")
    override suspend fun updateAdditionalInfo(
        path: String,
        bookshelfId: BookshelfId,
        cacheKey: String,
        totalPage: Int,
    ): Unit = error("Unused")
    override suspend fun updateSimple(file: File): Resource<File, FileRepositoryQueryError> =
        error("Unused")
    override fun pagingSource(
        bookshelfId: BookshelfId,
        pagingConfig: PagingConfig,
    ): Flow<PagingData<BookThumbnail>> = error("Unused")
    override fun flow(bookshelfId: BookshelfId, path: String): Flow<File?> = error("Unused")
    override suspend fun findBy(bookshelfId: BookshelfId, path: String): File? = error("Unused")
    override fun nextFile(bookshelfId: BookshelfId, path: String, sortType: SortType): Flow<File?> =
        error("Unused")
    override fun nextFile(
        bookshelfId: BookshelfId,
        path: String,
        searchCondition: SearchCondition,
        sortType: SortType,
    ): Flow<File?> = error("Unused")
    override fun prevFile(bookshelfId: BookshelfId, path: String, sortType: SortType): Flow<File?> =
        error("Unused")
    override fun prevFile(
        bookshelfId: BookshelfId,
        path: String,
        searchCondition: SearchCondition,
        sortType: SortType,
    ): Flow<File?> = error("Unused")
    override suspend fun getCacheKeys(
        bookshelfId: BookshelfId,
        parent: String,
        limit: Int,
        folderThumbnailOrder: FolderThumbnailOrder,
    ): List<String> = error("Unused")
    override suspend fun removeCacheKey(diskCacheKey: String): Unit = error("Unused")
    override suspend fun root(id: BookshelfId): Folder? = error("Unused")
    override fun pagingHistoryBookSource(pagingConfig: PagingConfig): Flow<PagingData<Book>> =
        error("Unused")
    override suspend fun clearCacheKey(bookshelfId: BookshelfId): Unit = error("Unused")
    override suspend fun deleteAllHistory(): Unit = error("Unused")
    override suspend fun syncFolderFiles(file: File, files: List<File>): Unit = error("Unused")
    override suspend fun deleteAll(bookshelfId: BookshelfId): Unit = error("Unused")
    override suspend fun getCacheKeyList(bookshelfId: BookshelfId): List<String> = error("Unused")
    override fun lastHistory(): Flow<File?> = error("Unused")
    override suspend fun fileList(bookshelfId: BookshelfId, limit: Int, offset: Long): List<File> =
        error("Unused")
    override suspend fun count(bookshelfId: BookshelfId): Long = error("Unused")
    override suspend fun updateFileType(file: File): Unit = error("Unused")
    override suspend fun resetImageFolders(): Unit = error("Unused")
    override suspend fun syncBook(
        bookshelf: Bookshelf,
        path: String,
    ): Resource<Book, FileRepositoryQueryError> = error("Unused")

    override suspend fun resolveShareBook(
        uri: String,
    ): Resource<BookFile, FileRepositoryQueryError> = error("Unused")

    override suspend fun getAttribute(
        bookshelf: Bookshelf,
        path: String,
    ): Resource<FileAttribute, FileRepositoryQueryError> = error("Unused")

    override suspend fun getFileSize(
        bookshelf: Bookshelf,
        path: String,
    ): Resource<Long, FileRepositoryQueryError> = error("Unused")

    override suspend fun findBooksInFolder(
        bookshelfId: BookshelfId,
        parent: String,
        includeSubfolders: Boolean,
    ): List<Book> = error("Unused")

    override suspend fun clearCacheKey(bookshelfId: BookshelfId, path: String): Unit =
        error("Unused")

    override suspend fun clearCacheKeysInFolder(
        bookshelfId: BookshelfId,
        parent: String,
        includeSubfolders: Boolean,
    ): Unit = error("Unused")
}
