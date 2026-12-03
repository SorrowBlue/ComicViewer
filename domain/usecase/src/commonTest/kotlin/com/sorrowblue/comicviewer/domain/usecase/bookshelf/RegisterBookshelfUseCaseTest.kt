/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.bookshelf

import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.bookshelf.DeviceStorage
import com.sorrowblue.comicviewer.domain.model.bookshelf.SmbServer
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.file.Folder
import com.sorrowblue.comicviewer.domain.model.file.IFolder
import com.sorrowblue.comicviewer.domain.model.storage.RemoteException
import com.sorrowblue.comicviewer.domain.repository.BookshelfRepository
import com.sorrowblue.comicviewer.domain.repository.storage.RemoteStorageClient
import com.sorrowblue.comicviewer.domain.usecase.StubBookshelfRepository
import com.sorrowblue.comicviewer.domain.usecase.StubImageCacheRepository
import com.sorrowblue.comicviewer.domain.usecase.StubRemoteStorageClient
import com.sorrowblue.comicviewer.domain.usecase.StubStorageConnectionManager
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

@OptIn(InternalDataApi::class)
class RegisterBookshelfUseCaseTest {

    @Test
    fun registerNewBookshelf_fetchesRemoteFileOnceAndUpsertsBookshelfWithRootFolder() = runTest {
        val initialBookshelf = DeviceStorage(displayName = "NewShelf")
        val assignedId = BookshelfId(42)
        val path = "/storage/emulated/0/Manga"

        var clientCreatedCount = 0
        var fileFetchedCount = 0
        var passedRootFolder: IFolder? = null
        var thumbnailsDeleted = false
        val connectionManager = StubStorageConnectionManager()

        val remoteClientFactory = object : RemoteStorageClient.Factory {
            override fun create(bookshelf: Bookshelf): RemoteStorageClient {
                clientCreatedCount++
                return object : StubRemoteStorageClient() {
                    override suspend fun file(path: String, resolveImageFolder: Boolean): File {
                        fileFetchedCount++
                        return Folder(
                            bookshelfId = bookshelf.id,
                            name = "Manga",
                            parent = "/storage/emulated/0",
                            path = path,
                            size = 0,
                            lastModifier = 100L,
                            isHidden = false,
                        )
                    }
                }
            }
        }

        val bookshelfRepository = object : StubBookshelfRepository() {
            override suspend fun upsertBookshelf(
                bookshelf: Bookshelf,
                rootFolder: IFolder,
            ): BookshelfRepository.UpsertResult {
                passedRootFolder = rootFolder
                val created = DeviceStorage(
                    id = assignedId,
                    displayName = bookshelf.displayName,
                    fileCount = bookshelf.fileCount,
                    isDeleted = bookshelf.isDeleted,
                )
                return BookshelfRepository.UpsertResult(
                    bookshelf = created,
                    removedCacheKeys = emptyList(),
                )
            }
        }

        val imageCacheRepository = object : StubImageCacheRepository() {
            override suspend fun deleteThumbnails(list: List<String>) {
                thumbnailsDeleted = true
            }
        }

        val useCase = RegisterBookshelfUseCaseImpl(
            bookshelfRepository = bookshelfRepository,
            remoteStorageClientFactory = remoteClientFactory,
            imageCacheRepository = imageCacheRepository,
            storageConnectionManager = connectionManager,
        )

        val result = useCase(RegisterBookshelfUseCase.Request(initialBookshelf, path))

        assertTrue(result is Resource.Success)
        assertEquals(assignedId, result.data.id)
        assertEquals(1, clientCreatedCount)
        assertEquals(1, fileFetchedCount)
        assertEquals(path, passedRootFolder?.path)
        assertFalse(thumbnailsDeleted)
        assertTrue(connectionManager.disconnectedBookshelves.isEmpty())
    }

    @Test
    fun registerBookshelf_whenFileCancelled_rethrowsCancellationException() = runTest {
        val initialBookshelf = DeviceStorage(displayName = "NewShelf")
        val remoteClientFactory = object : RemoteStorageClient.Factory {
            override fun create(bookshelf: Bookshelf): RemoteStorageClient =
                object : StubRemoteStorageClient() {
                    override suspend fun file(path: String, resolveImageFolder: Boolean): File =
                        throw CancellationException("Cancelled during file")
                }
        }

        val useCase = RegisterBookshelfUseCaseImpl(
            bookshelfRepository = StubBookshelfRepository(),
            remoteStorageClientFactory = remoteClientFactory,
            imageCacheRepository = StubImageCacheRepository(),
            storageConnectionManager = StubStorageConnectionManager(),
        )

        assertFailsWith<CancellationException> {
            useCase(RegisterBookshelfUseCase.Request(initialBookshelf, "/Manga"))
        }
    }

    @Test
    fun registerBookshelf_whenFileThrowsUnexpectedException_returnsSystemError() = runTest {
        val initialBookshelf = DeviceStorage(displayName = "NewShelf")
        val remoteClientFactory = object : RemoteStorageClient.Factory {
            override fun create(bookshelf: Bookshelf): RemoteStorageClient =
                object : StubRemoteStorageClient() {
                    override suspend fun file(path: String, resolveImageFolder: Boolean): File =
                        error("Unexpected failure")
                }
        }

        val useCase = RegisterBookshelfUseCaseImpl(
            bookshelfRepository = StubBookshelfRepository(),
            remoteStorageClientFactory = remoteClientFactory,
            imageCacheRepository = StubImageCacheRepository(),
            storageConnectionManager = StubStorageConnectionManager(),
        )

        val result = useCase(RegisterBookshelfUseCase.Request(initialBookshelf, "/Manga"))

        assertTrue(result is Resource.Error)
        assertEquals(RegisterBookshelfUseCase.Error.System, result.error)
    }

    @Test
    fun registerBookshelf_whenTargetIsNotFolder_returnsPathError() = runTest {
        val initialBookshelf = DeviceStorage(displayName = "NewShelf")
        val path = "/storage/emulated/0/Manga/vol1.cbz"
        val remoteClientFactory = object : RemoteStorageClient.Factory {
            override fun create(bookshelf: Bookshelf): RemoteStorageClient =
                object : StubRemoteStorageClient() {
                    override suspend fun file(path: String, resolveImageFolder: Boolean): File =
                        BookFile(
                            bookshelfId = bookshelf.id,
                            name = "vol1.cbz",
                            parent = "/storage/emulated/0/Manga",
                            path = path,
                            size = 1024L,
                            lastModifier = 100L,
                            isHidden = false,
                        )
                }
        }

        val useCase = RegisterBookshelfUseCaseImpl(
            bookshelfRepository = StubBookshelfRepository(),
            remoteStorageClientFactory = remoteClientFactory,
            imageCacheRepository = StubImageCacheRepository(),
            storageConnectionManager = StubStorageConnectionManager(),
        )

        val result = useCase(RegisterBookshelfUseCase.Request(initialBookshelf, path))

        assertTrue(result is Resource.Error)
        assertEquals(RegisterBookshelfUseCase.Error.Path, result.error)
    }

    @Test
    fun registerBookshelf_whenUpsertBookshelfReturnsNull_returnsSystemError() = runTest {
        val initialBookshelf = DeviceStorage(displayName = "NewShelf")
        val path = "/storage/emulated/0/Manga"
        val remoteClientFactory = object : RemoteStorageClient.Factory {
            override fun create(bookshelf: Bookshelf): RemoteStorageClient =
                object : StubRemoteStorageClient() {
                    override suspend fun file(path: String, resolveImageFolder: Boolean): File =
                        Folder(
                            bookshelfId = bookshelf.id,
                            name = "Manga",
                            parent = "/storage/emulated/0",
                            path = path,
                            size = 0,
                            lastModifier = 100L,
                            isHidden = false,
                        )
                }
        }

        val bookshelfRepository = object : StubBookshelfRepository() {
            override suspend fun upsertBookshelf(
                bookshelf: Bookshelf,
                rootFolder: IFolder,
            ): BookshelfRepository.UpsertResult? = null
        }

        val useCase = RegisterBookshelfUseCaseImpl(
            bookshelfRepository = bookshelfRepository,
            remoteStorageClientFactory = remoteClientFactory,
            imageCacheRepository = StubImageCacheRepository(),
            storageConnectionManager = StubStorageConnectionManager(),
        )

        val result = useCase(RegisterBookshelfUseCase.Request(initialBookshelf, path))

        assertTrue(result is Resource.Error)
        assertEquals(RegisterBookshelfUseCase.Error.System, result.error)
    }

    @Test
    fun registerBookshelf_whenClientFileThrowsNotFound_returnsPathError() = runTest {
        val initialBookshelf = DeviceStorage(displayName = "NewShelf")
        val path = "/storage/emulated/0/Missing"
        val remoteClientFactory = object : RemoteStorageClient.Factory {
            override fun create(bookshelf: Bookshelf): RemoteStorageClient =
                object : StubRemoteStorageClient() {
                    override suspend fun file(path: String, resolveImageFolder: Boolean): File =
                        throw RemoteException.NotFound()
                }
        }

        val useCase = RegisterBookshelfUseCaseImpl(
            bookshelfRepository = StubBookshelfRepository(),
            remoteStorageClientFactory = remoteClientFactory,
            imageCacheRepository = StubImageCacheRepository(),
            storageConnectionManager = StubStorageConnectionManager(),
        )

        val result = useCase(RegisterBookshelfUseCase.Request(initialBookshelf, path))

        assertTrue(result is Resource.Error)
        assertEquals(RegisterBookshelfUseCase.Error.Path, result.error)
    }

    @Test
    fun registerBookshelf_whenRepositoryThrowsException_returnsSystemError() = runTest {
        val initialBookshelf = DeviceStorage(displayName = "NewShelf")
        val path = "/storage/emulated/0/Manga"
        val remoteClientFactory = object : RemoteStorageClient.Factory {
            override fun create(bookshelf: Bookshelf): RemoteStorageClient =
                object : StubRemoteStorageClient() {
                    override suspend fun file(path: String, resolveImageFolder: Boolean): File =
                        Folder(
                            bookshelfId = bookshelf.id,
                            name = "Manga",
                            parent = "/storage/emulated/0",
                            path = path,
                            size = 0,
                            lastModifier = 100L,
                            isHidden = false,
                        )
                }
        }

        val bookshelfRepository = object : StubBookshelfRepository() {
            override suspend fun upsertBookshelf(
                bookshelf: Bookshelf,
                rootFolder: IFolder,
            ): BookshelfRepository.UpsertResult = error("Database failure")
        }

        val useCase = RegisterBookshelfUseCaseImpl(
            bookshelfRepository = bookshelfRepository,
            remoteStorageClientFactory = remoteClientFactory,
            imageCacheRepository = StubImageCacheRepository(),
            storageConnectionManager = StubStorageConnectionManager(),
        )

        val result = useCase(RegisterBookshelfUseCase.Request(initialBookshelf, path))

        assertTrue(result is Resource.Error)
        assertEquals(RegisterBookshelfUseCase.Error.System, result.error)
    }

    @Test
    fun registerBookshelf_whenRemovedCacheKeysNonEmpty_deletesThumbnails() = runTest {
        val existingBookshelf = DeviceStorage(
            id = BookshelfId(1),
            displayName = "ExistingShelf",
            fileCount = 10,
            isDeleted = false,
        )
        val newPath = "/storage/emulated/0/NewManga"
        var deletedKeys: List<String>? = null

        val useCase = RegisterBookshelfUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> =
                    flowOf(existingBookshelf)

                override suspend fun upsertBookshelf(
                    bookshelf: Bookshelf,
                    rootFolder: IFolder,
                ): BookshelfRepository.UpsertResult = BookshelfRepository.UpsertResult(
                    bookshelf = bookshelf,
                    removedCacheKeys = listOf("cache_1", "cache_2"),
                )
            },
            remoteStorageClientFactory = folderClientFactory(),
            imageCacheRepository = object : StubImageCacheRepository() {
                override suspend fun deleteThumbnails(list: List<String>) {
                    deletedKeys = list
                }
            },
            storageConnectionManager = StubStorageConnectionManager(),
        )

        val result = useCase(RegisterBookshelfUseCase.Request(existingBookshelf, newPath))

        assertTrue(result is Resource.Success)
        assertEquals(listOf("cache_1", "cache_2"), deletedKeys)
    }

    @Test
    fun registerBookshelf_whenRootPathChangedAndUpsertFails_doesNotDeleteThumbnailsOrDisconnect() =
        runTest {
            val previousSmb = SmbServer(
                id = BookshelfId(1),
                displayName = "ExistingNAS",
                host = "192.168.0.10",
                port = 445,
                auth = SmbServer.Auth.Guest,
            )
            val updatedSmb = previousSmb.copy(host = "192.168.0.99")
            var thumbnailsDeleted = false
            val connectionManager = StubStorageConnectionManager()

            val useCase = RegisterBookshelfUseCaseImpl(
                bookshelfRepository = object : StubBookshelfRepository() {
                    override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> =
                        flowOf(previousSmb)

                    override suspend fun upsertBookshelf(
                        bookshelf: Bookshelf,
                        rootFolder: IFolder,
                    ): BookshelfRepository.UpsertResult? = null
                },
                remoteStorageClientFactory = folderClientFactory(),
                imageCacheRepository = object : StubImageCacheRepository() {
                    override suspend fun deleteThumbnails(list: List<String>) {
                        thumbnailsDeleted = true
                    }
                },
                storageConnectionManager = connectionManager,
            )

            val result = useCase(RegisterBookshelfUseCase.Request(updatedSmb, "/NewShare/"))

            assertTrue(result is Resource.Error)
            assertEquals(RegisterBookshelfUseCase.Error.System, result.error)
            assertFalse(thumbnailsDeleted)
            assertTrue(connectionManager.disconnectedBookshelves.isEmpty())
        }

    @Test
    fun registerBookshelf_whenSmbTargetChanges_disconnectsPreviousConnection() = runTest {
        val bookshelfId = BookshelfId(5)
        val previousSmb = SmbServer(
            id = bookshelfId,
            displayName = "NAS",
            host = "192.168.0.10",
            port = 445,
            auth = SmbServer.Auth.UsernamePassword(
                domain = "WORKGROUP",
                username = "user",
                password = "pw",
            ),
        )
        val candidates = listOf(
            previousSmb.copy(host = "192.168.0.20"),
            previousSmb.copy(port = 1445),
            previousSmb.copy(auth = SmbServer.Auth.Guest),
            DeviceStorage(
                id = bookshelfId,
                displayName = "Local",
                fileCount = 0,
                isDeleted = false,
            ),
        )

        candidates.forEach { updated ->
            val connectionManager = StubStorageConnectionManager()
            val useCase = RegisterBookshelfUseCaseImpl(
                bookshelfRepository = object : StubBookshelfRepository() {
                    override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> =
                        flowOf(previousSmb)

                    override suspend fun upsertBookshelf(
                        bookshelf: Bookshelf,
                        rootFolder: IFolder,
                    ): BookshelfRepository.UpsertResult = BookshelfRepository.UpsertResult(
                        bookshelf = bookshelf,
                        removedCacheKeys = emptyList(),
                    )
                },
                remoteStorageClientFactory = folderClientFactory(),
                imageCacheRepository = StubImageCacheRepository(),
                storageConnectionManager = connectionManager,
            )

            val result = useCase(RegisterBookshelfUseCase.Request(updated, "/share/"))

            assertTrue(result is Resource.Success)
            assertEquals(listOf<Bookshelf>(previousSmb), connectionManager.disconnectedBookshelves)
        }
    }

    @Test
    fun registerBookshelf_whenSmbTargetUnchanged_doesNotDisconnect() = runTest {
        val previousSmb = SmbServer(
            id = BookshelfId(5),
            displayName = "NAS",
            host = "192.168.0.10",
            port = 445,
            auth = SmbServer.Auth.Guest,
        )
        val renamedSmb = previousSmb.copy(displayName = "NAS Renamed")
        val connectionManager = StubStorageConnectionManager()

        val useCase = RegisterBookshelfUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> = flowOf(previousSmb)

                override suspend fun upsertBookshelf(
                    bookshelf: Bookshelf,
                    rootFolder: IFolder,
                ): BookshelfRepository.UpsertResult = BookshelfRepository.UpsertResult(
                    bookshelf = bookshelf,
                    removedCacheKeys = emptyList(),
                )
            },
            remoteStorageClientFactory = folderClientFactory(),
            imageCacheRepository = StubImageCacheRepository(),
            storageConnectionManager = connectionManager,
        )

        val result = useCase(RegisterBookshelfUseCase.Request(renamedSmb, "/newShare/"))

        assertTrue(result is Resource.Success)
        assertTrue(connectionManager.disconnectedBookshelves.isEmpty())
    }

    private fun folderClientFactory(): RemoteStorageClient.Factory =
        object : RemoteStorageClient.Factory {
            override fun create(bookshelf: Bookshelf): RemoteStorageClient =
                object : StubRemoteStorageClient() {
                    override suspend fun file(path: String, resolveImageFolder: Boolean): File =
                        Folder(
                            bookshelfId = bookshelf.id,
                            name = path.trim('/').substringAfterLast('/'),
                            parent = "/",
                            path = path,
                            size = 0L,
                            lastModifier = 100L,
                            isHidden = false,
                        )
                }
        }
}
