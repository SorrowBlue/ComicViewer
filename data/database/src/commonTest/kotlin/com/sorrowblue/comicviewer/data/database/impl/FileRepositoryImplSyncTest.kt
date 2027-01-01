/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.database.impl

import com.sorrowblue.comicviewer.data.database.DatabaseTest
import com.sorrowblue.comicviewer.data.database.FileModelRemoteMediator
import com.sorrowblue.comicviewer.data.database.entity.file.FileEntity
import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.bookshelf.DeviceStorage
import com.sorrowblue.comicviewer.domain.model.bookshelf.ShareContents
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.download.DownloadStatus
import com.sorrowblue.comicviewer.domain.model.download.DownloadTask
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.BookFolder
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.file.FileAttribute
import com.sorrowblue.comicviewer.domain.model.file.Folder
import com.sorrowblue.comicviewer.domain.model.settings.BookSettings
import com.sorrowblue.comicviewer.domain.model.settings.CollectionSettings
import com.sorrowblue.comicviewer.domain.model.settings.DisplaySettings
import com.sorrowblue.comicviewer.domain.model.settings.FolderSettings
import com.sorrowblue.comicviewer.domain.model.settings.SecuritySettings
import com.sorrowblue.comicviewer.domain.model.settings.Settings
import com.sorrowblue.comicviewer.domain.model.settings.ViewerSettings
import com.sorrowblue.comicviewer.domain.model.settings.folder.FolderDisplaySettings
import com.sorrowblue.comicviewer.domain.model.storage.RemoteException
import com.sorrowblue.comicviewer.domain.repository.DownloadRepository
import com.sorrowblue.comicviewer.domain.repository.FileRepositoryQueryError
import com.sorrowblue.comicviewer.domain.repository.SettingsRepository
import com.sorrowblue.comicviewer.domain.repository.download.LocalDownloadReader
import com.sorrowblue.comicviewer.domain.repository.file.BookFileReader
import com.sorrowblue.comicviewer.domain.repository.storage.RemoteStorageClient
import com.sorrowblue.comicviewer.framework.test.MediumTest
import com.sorrowblue.comicviewer.framework.test.MultiplatformAndroidJUnit4
import com.sorrowblue.comicviewer.framework.test.MultiplatformRunWith
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class, InternalDataApi::class)
@MediumTest
@MultiplatformRunWith(MultiplatformAndroidJUnit4::class)
internal class FileRepositoryImplSyncTest : DatabaseTest() {

    private suspend fun insertBookshelf(id: Int = 1): DeviceStorage {
        database.bookshelfDao().upsert(factory.createBookshelfEntity(id = id))
        return DeviceStorage(
            id = BookshelfId(id),
            displayName = "Bookshelf$id",
            fileCount = 0,
            isDeleted = false,
        )
    }

    @Test
    fun syncBook_updatesTotalPageCountAndPreservesHistory() = runTest {
        val bookshelf = insertBookshelf(1)
        val persistedBook = BookFile(
            bookshelfId = bookshelf.id,
            name = "vol1.cbz",
            parent = "/comics/",
            path = "/comics/vol1.cbz",
            size = 1024L,
            lastModifier = 100L,
            isHidden = false,
            cacheKey = "thumb-key",
            totalPageCount = 0,
            lastPageRead = 7,
            lastReadTime = 5000L,
        )
        database.fileDao().upsert(FileEntity.fromModel(persistedBook))

        var capturedResolveImageFolder = false
        val client = object : FakeRemoteStorageClient() {
            override suspend fun file(path: String, resolveImageFolder: Boolean): File {
                capturedResolveImageFolder = resolveImageFolder
                return BookFile(
                    bookshelfId = bookshelf.id,
                    name = "vol1.cbz",
                    parent = "/comics/",
                    path = path,
                    size = 2048L,
                    lastModifier = 200L,
                    isHidden = false,
                )
            }

            override suspend fun pageCount(book: Book): Int = 42
        }
        val repo = FileRepositoryImpl(
            dao = database.fileDao(),
            factory = FileModelRemoteMediator.Factory { _, _ -> error("Unused") },
            remoteStorageClientFactory = fakeRemoteStorageClientFactory { client },
            settingsRepository = FakeSettingsRepository(FolderSettings(resolveImageFolder = true)),
            downloadRepository = createDownloadRepository(testScheduler),
            localDownloadReader = FakeLocalDownloadReader(),
            dispatcher = UnconfinedTestDispatcher(testScheduler),
        )

        val result = repo.syncBook(bookshelf, "/comics/vol1.cbz")

        assertTrue(capturedResolveImageFolder)
        val success = assertIs<Resource.Success<Book>>(result)
        val updated = assertIs<BookFile>(success.data)
        assertEquals(42, updated.totalPageCount)
        assertEquals(7, updated.lastPageRead)
        assertEquals(5000L, updated.lastReadTime)
        assertEquals("thumb-key", updated.cacheKey)
        assertEquals(2048L, updated.size)

        val inDb = database.fileDao().find(bookshelf.id.value, "/comics/vol1.cbz")?.toModel()
        assertEquals(updated, inDb)
    }

    @Test
    fun syncBook_whenRemoteReturnsFolder_revertsToFolderAndReturnsNotFound() = runTest {
        val bookshelf = insertBookshelf(1)
        val persistedBookFolder = BookFolder(
            bookshelfId = bookshelf.id,
            name = "chapter",
            parent = "/comics/",
            path = "/comics/chapter/",
            size = 0L,
            lastModifier = 100L,
            isHidden = false,
            cacheKey = "folder-thumb",
            totalPageCount = 12,
        )
        database.fileDao().upsert(FileEntity.fromModel(persistedBookFolder))

        val client = object : FakeRemoteStorageClient() {
            override suspend fun file(path: String, resolveImageFolder: Boolean): File = Folder(
                bookshelfId = bookshelf.id,
                name = "chapter",
                parent = "/comics/",
                path = path,
                size = 0L,
                lastModifier = 150L,
                isHidden = false,
            )
        }
        val repo = FileRepositoryImpl(
            dao = database.fileDao(),
            factory = FileModelRemoteMediator.Factory { _, _ -> error("Unused") },
            remoteStorageClientFactory = fakeRemoteStorageClientFactory { client },
            settingsRepository = FakeSettingsRepository(FolderSettings(resolveImageFolder = false)),
            downloadRepository = createDownloadRepository(testScheduler),
            localDownloadReader = FakeLocalDownloadReader(),
            dispatcher = UnconfinedTestDispatcher(testScheduler),
        )

        val result = repo.syncBook(bookshelf, "/comics/chapter/")

        val error = assertIs<Resource.Error<FileRepositoryQueryError>>(result)
        assertEquals(FileRepositoryQueryError.NotFound, error.error)
        val stored = assertNotNull(database.fileDao().find(bookshelf.id.value, "/comics/chapter/"))
        assertIs<Folder>(stored.toModel())
        assertEquals("", stored.fileEntity.info.cacheKey)
        assertEquals(0, stored.fileEntity.info.totalPageCount)
    }

    @Test
    fun syncBook_whenBookFolderHasZeroPages_revertsToFolderAndReturnsNotFound() = runTest {
        val bookshelf = insertBookshelf(1)
        val persistedBookFolder = BookFolder(
            bookshelfId = bookshelf.id,
            name = "empty",
            parent = "/comics/",
            path = "/comics/empty/",
            size = 0L,
            lastModifier = 100L,
            isHidden = false,
            cacheKey = "empty-thumb",
            totalPageCount = 5,
        )
        database.fileDao().upsert(FileEntity.fromModel(persistedBookFolder))

        val client = object : FakeRemoteStorageClient() {
            override suspend fun file(path: String, resolveImageFolder: Boolean): File = BookFolder(
                bookshelfId = bookshelf.id,
                name = "empty",
                parent = "/comics/",
                path = path,
                size = 0L,
                lastModifier = 150L,
                isHidden = false,
            )

            override suspend fun pageCount(book: Book): Int = 0
        }
        val repo = FileRepositoryImpl(
            dao = database.fileDao(),
            factory = FileModelRemoteMediator.Factory { _, _ -> error("Unused") },
            remoteStorageClientFactory = fakeRemoteStorageClientFactory { client },
            settingsRepository = FakeSettingsRepository(FolderSettings(resolveImageFolder = true)),
            downloadRepository = createDownloadRepository(testScheduler),
            localDownloadReader = FakeLocalDownloadReader(),
            dispatcher = UnconfinedTestDispatcher(testScheduler),
        )

        val result = repo.syncBook(bookshelf, "/comics/empty/")

        val error = assertIs<Resource.Error<FileRepositoryQueryError>>(result)
        assertEquals(FileRepositoryQueryError.NotFound, error.error)
        val stored = database.fileDao().find(bookshelf.id.value, "/comics/empty/")
        assertIs<Folder>(stored?.toModel())
    }

    @Test
    fun syncBook_mapsRemoteNotFoundAndSystemErrors() = runTest {
        val bookshelf = insertBookshelf(1)

        val notFoundRepo = FileRepositoryImpl(
            dao = database.fileDao(),
            factory = FileModelRemoteMediator.Factory { _, _ -> error("Unused") },
            remoteStorageClientFactory = fakeRemoteStorageClientFactory {
                object : FakeRemoteStorageClient() {
                    override suspend fun file(path: String, resolveImageFolder: Boolean): File =
                        throw RemoteException.NotFound()
                }
            },
            settingsRepository = FakeSettingsRepository(),
            downloadRepository = createDownloadRepository(testScheduler),
            localDownloadReader = FakeLocalDownloadReader(),
            dispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        val notFoundResult = notFoundRepo.syncBook(bookshelf, "/missing.cbz")
        assertEquals(
            FileRepositoryQueryError.NotFound,
            assertIs<Resource.Error<FileRepositoryQueryError>>(notFoundResult).error,
        )

        val serverErrorRepo = FileRepositoryImpl(
            dao = database.fileDao(),
            factory = FileModelRemoteMediator.Factory { _, _ -> error("Unused") },
            remoteStorageClientFactory = fakeRemoteStorageClientFactory {
                object : FakeRemoteStorageClient() {
                    override suspend fun file(path: String, resolveImageFolder: Boolean): File =
                        throw RemoteException.InvalidServer()
                }
            },
            settingsRepository = FakeSettingsRepository(),
            downloadRepository = createDownloadRepository(testScheduler),
            localDownloadReader = FakeLocalDownloadReader(),
            dispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        val serverErrorResult = serverErrorRepo.syncBook(bookshelf, "/err.cbz")
        val systemError = assertIs<FileRepositoryQueryError.SystemError>(
            assertIs<Resource.Error<FileRepositoryQueryError>>(serverErrorResult).error,
        )
        assertIs<RemoteException.InvalidServer>(systemError.throwable)
    }

    @Test
    fun resolveShareBook_returnsBookFileOrNotFoundForFolder() = runTest {
        var requestedBookshelf: Bookshelf? = null
        val client = object : FakeRemoteStorageClient() {
            override suspend fun file(path: String, resolveImageFolder: Boolean): File =
                if (path.endsWith(".cbz")) {
                    BookFile(
                        bookshelfId = ShareContents.id,
                        name = "shared.cbz",
                        parent = "",
                        path = path,
                        size = 512L,
                        lastModifier = 10L,
                        isHidden = false,
                    )
                } else {
                    Folder(
                        bookshelfId = ShareContents.id,
                        name = "dir",
                        parent = "",
                        path = path,
                        size = 0L,
                        lastModifier = 10L,
                        isHidden = false,
                    )
                }

            override suspend fun pageCount(book: Book): Int = 15
        }
        val repo = FileRepositoryImpl(
            dao = database.fileDao(),
            factory = FileModelRemoteMediator.Factory { _, _ -> error("Unused") },
            remoteStorageClientFactory = fakeRemoteStorageClientFactory { bookshelf ->
                requestedBookshelf = bookshelf
                client
            },
            settingsRepository = FakeSettingsRepository(),
            downloadRepository = createDownloadRepository(testScheduler),
            localDownloadReader = FakeLocalDownloadReader(),
            dispatcher = UnconfinedTestDispatcher(testScheduler),
        )

        val bookResult = assertIs<Resource.Success<BookFile>>(
            repo.resolveShareBook("content://example/shared.cbz"),
        )
        assertEquals(ShareContents, requestedBookshelf)
        assertEquals(15, bookResult.data.totalPageCount)

        val folderResult = assertIs<Resource.Error<FileRepositoryQueryError>>(
            repo.resolveShareBook("content://example/dir/"),
        )
        assertEquals(FileRepositoryQueryError.NotFound, folderResult.error)
    }

    @Test
    fun getAttributeAndGetFileSize_delegateAndMapErrors() = runTest {
        val bookshelf = DeviceStorage(displayName = "Local")
        val expectedAttr = FileAttribute(directory = false, readonly = true)
        val repo = FileRepositoryImpl(
            dao = database.fileDao(),
            factory = FileModelRemoteMediator.Factory { _, _ -> error("Unused") },
            remoteStorageClientFactory = fakeRemoteStorageClientFactory {
                object : FakeRemoteStorageClient() {
                    override suspend fun getAttribute(path: String): FileAttribute? = when (path) {
                        "/ok.cbz" -> expectedAttr
                        "/null.cbz" -> null
                        else -> throw RemoteException.InvalidAuth()
                    }

                    override suspend fun getFileSize(path: String): Long = when (path) {
                        "/ok.cbz" -> 4096L
                        "/missing.cbz" -> throw RemoteException.NotFound()
                        else -> throw RemoteException.NoNetwork()
                    }
                }
            },
            settingsRepository = FakeSettingsRepository(),
            downloadRepository = createDownloadRepository(testScheduler),
            localDownloadReader = FakeLocalDownloadReader(),
            dispatcher = UnconfinedTestDispatcher(testScheduler),
        )

        assertEquals(
            expectedAttr,
            assertIs<Resource.Success<FileAttribute>>(
                repo.getAttribute(bookshelf, "/ok.cbz"),
            ).data,
        )
        assertEquals(
            FileRepositoryQueryError.NotFound,
            assertIs<Resource.Error<FileRepositoryQueryError>>(
                repo.getAttribute(bookshelf, "/null.cbz"),
            ).error,
        )
        val authErr = assertIs<FileRepositoryQueryError.SystemError>(
            assertIs<Resource.Error<FileRepositoryQueryError>>(
                repo.getAttribute(bookshelf, "/err.cbz"),
            ).error,
        )
        assertIs<RemoteException.InvalidAuth>(authErr.throwable)

        assertEquals(
            4096L,
            assertIs<Resource.Success<Long>>(repo.getFileSize(bookshelf, "/ok.cbz")).data,
        )
        assertEquals(
            FileRepositoryQueryError.NotFound,
            assertIs<Resource.Error<FileRepositoryQueryError>>(
                repo.getFileSize(bookshelf, "/missing.cbz"),
            ).error,
        )
        val netErr = assertIs<FileRepositoryQueryError.SystemError>(
            assertIs<Resource.Error<FileRepositoryQueryError>>(
                repo.getFileSize(bookshelf, "/err.cbz"),
            ).error,
        )
        assertIs<RemoteException.NoNetwork>(netErr.throwable)
    }

    private fun fakeRemoteStorageClientFactory(
        createClient: (Bookshelf) -> RemoteStorageClient,
    ): RemoteStorageClient.Factory = object : RemoteStorageClient.Factory {
        override fun create(bookshelf: Bookshelf): RemoteStorageClient = createClient(bookshelf)
    }

    private open class FakeRemoteStorageClient : RemoteStorageClient {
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

    private class FakeSettingsRepository(folderSettingsValue: FolderSettings = FolderSettings()) :
        SettingsRepository {
        override val settings: Flow<Settings> get() = flowOf(Settings())

        override suspend fun updateSettings(transform: suspend (Settings) -> Settings) = Unit

        override val displaySettings: Flow<DisplaySettings> get() = flowOf(DisplaySettings())

        override suspend fun updateDisplaySettings(
            transform: suspend (DisplaySettings) -> DisplaySettings,
        ) = Unit

        override val viewerSettings: Flow<ViewerSettings> get() = flowOf(ViewerSettings())

        override suspend fun updateViewerSettings(
            transform: suspend (ViewerSettings) -> ViewerSettings,
        ) = Unit

        override val bookSettings: Flow<BookSettings> get() = flowOf(BookSettings())

        override suspend fun updateBookSettings(
            transform: suspend (BookSettings) -> BookSettings,
        ) = Unit

        override val folderDisplaySettings: Flow<FolderDisplaySettings>
            get() = flowOf(FolderDisplaySettings())

        override suspend fun updateFolderDisplaySettings(
            transform: suspend (FolderDisplaySettings) -> FolderDisplaySettings,
        ) = Unit

        override val folderSettings: Flow<FolderSettings> = flowOf(folderSettingsValue)

        override suspend fun updateFolderSettings(
            transform: suspend (FolderSettings) -> FolderSettings,
        ) = Unit

        override val securitySettings: Flow<SecuritySettings> get() = flowOf(SecuritySettings())

        override suspend fun updateSecuritySettings(
            transform: suspend (SecuritySettings) -> SecuritySettings,
        ) = Unit

        override val collectionSettings: Flow<CollectionSettings>
            get() = flowOf(CollectionSettings())

        override suspend fun updateCollectionSettings(
            transform: suspend (CollectionSettings) -> CollectionSettings,
        ) = Unit
    }

    @Test
    fun syncBookUsesLocalDownloadWithoutRemoteCall() = runTest {
        val bookshelf = insertBookshelf(1)
        val book = BookFile(
            bookshelfId = bookshelf.id,
            name = "offline.cbz",
            parent = "/comics/",
            path = "/comics/offline.cbz",
            size = 1024L,
            lastModifier = 100L,
            isHidden = false,
            totalPageCount = 0,
            lastPageRead = 3,
            lastReadTime = 999L,
        )
        database.fileDao().upsert(FileEntity.fromModel(book))
        val downloadRepo = createDownloadRepository(testScheduler)
        downloadRepo.upsert(
            DownloadTask(
                bookshelfId = bookshelf.id,
                filePath = book.path,
                fileName = book.name,
                isFolder = false,
                status = DownloadStatus.COMPLETED,
            ),
        )
        var remoteCalled = false
        val repo = FileRepositoryImpl(
            dao = database.fileDao(),
            factory = FileModelRemoteMediator.Factory { _, _ -> error("Unused") },
            remoteStorageClientFactory = fakeRemoteStorageClientFactory {
                remoteCalled = true
                error("Should not hit remote")
            },
            settingsRepository = FakeSettingsRepository(),
            downloadRepository = downloadRepo,
            localDownloadReader = FakeLocalDownloadReader(
                existingBooks = setOf(bookshelf.id to book.path),
                pageCountValue = 25,
            ),
            dispatcher = UnconfinedTestDispatcher(testScheduler),
        )

        val result = repo.syncBook(bookshelf, book.path)
        val synced = assertIs<Resource.Success<Book>>(result).data
        assertEquals(25, synced.totalPageCount)
        assertEquals(3, synced.lastPageRead)
        assertEquals(false, remoteCalled)
    }

    private fun createDownloadRepository(
        scheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
    ): DownloadRepository = DownloadRepositoryImpl(
        downloadTaskDao = database.downloadTaskDao(),
        bookshelfDao = database.bookshelfDao(),
        fileDao = database.fileDao(),
        dispatcher = UnconfinedTestDispatcher(scheduler),
    )

    private class FakeLocalDownloadReader(
        private val existingBooks: Set<Pair<BookshelfId, String>> = emptySet(),
        private val pageCountValue: Int = 0,
    ) : LocalDownloadReader {
        override suspend fun exists(bookshelfId: BookshelfId, filePath: String): Boolean =
            (bookshelfId to filePath) in existingBooks

        override suspend fun fileReader(
            bookshelfId: BookshelfId,
            filePath: String,
            isFolder: Boolean,
        ): BookFileReader = error("Unused")

        override suspend fun pageCount(
            bookshelfId: BookshelfId,
            filePath: String,
            isFolder: Boolean,
        ): Int = pageCountValue
    }
}
