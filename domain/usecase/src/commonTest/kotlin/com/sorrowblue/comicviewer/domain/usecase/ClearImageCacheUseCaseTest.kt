/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.cache.BookImageCacheTarget
import com.sorrowblue.comicviewer.domain.model.cache.BookPageImageCache
import com.sorrowblue.comicviewer.domain.model.cache.ImageCache
import com.sorrowblue.comicviewer.domain.model.cache.OtherImageCache
import com.sorrowblue.comicviewer.domain.model.cache.ThumbnailImageCache
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

@OptIn(InternalDataApi::class)
class ClearImageCacheUseCaseTest {

    @Test
    fun clearThumbnailImageCache_whenSuccess_clearsDbCacheKeysAndReturnsSuccess() = runTest {
        val bookshelfId = BookshelfId(1)
        val thumbnailCache = ThumbnailImageCache(size = 100L, maxSize = 1000L)
        var clearedBookshelfId: BookshelfId? = null

        val fileRepository = object : StubFileRepository() {
            override suspend fun clearCacheKey(bookshelfId: BookshelfId) {
                clearedBookshelfId = bookshelfId
            }
        }

        val useCase = ClearImageCacheUseCaseImpl(
            imageCacheRepository = StubImageCacheRepository(),
            fileRepository = fileRepository,
        )

        val result = useCase(
            ClearImageCacheUseCase.BookshelfRequest(bookshelfId, thumbnailCache),
        )

        assertTrue(result is Resource.Success)
        assertEquals(bookshelfId, clearedBookshelfId)
    }

    @Test
    fun clearThumbnailImageCache_whenRepositoryFails_doesNotClearDbCacheKeysAndReturnsError() =
        runTest {
            val bookshelfId = BookshelfId(1)
            val thumbnailCache = ThumbnailImageCache(size = 100L, maxSize = 1000L)
            var clearCacheKeyCalled = false

            val imageCacheRepository = object : StubImageCacheRepository() {
                override suspend fun clearImageCache(
                    bookshelfId: BookshelfId,
                    imageCache: ImageCache,
                ): Resource<Unit, Resource.SystemError> =
                    Resource.Error(Resource.SystemError(RuntimeException("Disk error")))
            }

            val fileRepository = object : StubFileRepository() {
                override suspend fun clearCacheKey(bookshelfId: BookshelfId) {
                    clearCacheKeyCalled = true
                }
            }

            val useCase = ClearImageCacheUseCaseImpl(
                imageCacheRepository = imageCacheRepository,
                fileRepository = fileRepository,
            )

            val result = useCase(
                ClearImageCacheUseCase.BookshelfRequest(bookshelfId, thumbnailCache),
            )

            assertTrue(result is Resource.Error)
            assertFalse(clearCacheKeyCalled)
        }

    @Test
    fun clearBookPageImageCache_whenSuccess_doesNotClearDbCacheKeysAndReturnsSuccess() = runTest {
        val bookshelfId = BookshelfId(1)
        val bookPageCache = BookPageImageCache(size = 200L, maxSize = 2000L)
        var clearCacheKeyCalled = false

        val fileRepository = object : StubFileRepository() {
            override suspend fun clearCacheKey(bookshelfId: BookshelfId) {
                clearCacheKeyCalled = true
            }
        }

        val useCase = ClearImageCacheUseCaseImpl(
            imageCacheRepository = StubImageCacheRepository(),
            fileRepository = fileRepository,
        )

        val result = useCase(
            ClearImageCacheUseCase.BookshelfRequest(bookshelfId, bookPageCache),
        )

        assertTrue(result is Resource.Success)
        assertFalse(clearCacheKeyCalled)
    }

    @Test
    fun clearOtherImageCache_clearsOtherCacheAndReturnsSuccess() = runTest {
        var otherCacheCleared = false
        val imageCacheRepository = object : StubImageCacheRepository() {
            override suspend fun clearImageCache() {
                otherCacheCleared = true
            }
        }

        val useCase = ClearImageCacheUseCaseImpl(
            imageCacheRepository = imageCacheRepository,
            fileRepository = StubFileRepository(),
        )

        val result = useCase(ClearImageCacheUseCase.OtherRequest)

        assertTrue(result is Resource.Success)
        assertTrue(otherCacheCleared)
    }

    @Test
    fun clearOtherImageCache_whenRepositoryThrowsException_returnsError() = runTest {
        val imageCacheRepository = object : StubImageCacheRepository() {
            override suspend fun clearImageCache(): Unit = error("Disk deletion failure")
        }

        val useCase = ClearImageCacheUseCaseImpl(
            imageCacheRepository = imageCacheRepository,
            fileRepository = StubFileRepository(),
        )

        val result = useCase(ClearImageCacheUseCase.OtherRequest)

        assertEquals(Resource.Error(Unit), result)
    }

    @Test
    fun clearOtherImageCache_whenCancelled_rethrowsCancellationException() = runTest {
        val imageCacheRepository = object : StubImageCacheRepository() {
            override suspend fun clearImageCache(): Unit = throw CancellationException("Cancelled")
        }

        val useCase = ClearImageCacheUseCaseImpl(
            imageCacheRepository = imageCacheRepository,
            fileRepository = StubFileRepository(),
        )

        assertFailsWith<CancellationException> {
            useCase(ClearImageCacheUseCase.OtherRequest)
        }
    }

    @Test
    fun getOtherImageCacheInfo_whenRepositoryThrowsUnexpectedException_reportsFatalErrorAndReturnsError() =
        runTest {
            val fatalErrorUseCase = StubSendFatalErrorUseCase()
            val expectedException = IllegalStateException("Unexpected exception")
            val useCase = GetOtherImageCacheInfoUseCaseImpl(
                imageCacheRepository = object : StubImageCacheRepository() {
                    override fun getOtherImageCache(): Resource<OtherImageCache, Resource.SystemError> =
                        throw expectedException
                },
                sendFatalErrorUseCase = fatalErrorUseCase,
            )

            val result = useCase(Unit)
            assertEquals(Resource.Error(Unit), result)
            assertEquals(listOf<Throwable>(expectedException), fatalErrorUseCase.reportedThrowables)
        }

    @Test
    fun clearBookImageCache_whenBookExistsInDb_clearsCacheAndDbKey() = runTest {
        val bookshelfId = BookshelfId(1)
        val path = "/manga/vol1.cbz"
        val book = BookFile(
            bookshelfId = bookshelfId,
            name = "vol1.cbz",
            parent = "/manga",
            path = path,
            size = 1024L,
            lastModifier = 100L,
            isHidden = false,
            cacheKey = "thumb_key",
            totalPageCount = 24,
        )
        var capturedBookshelfId: BookshelfId? = null
        var capturedTargets: List<BookImageCacheTarget>? = null
        var clearedKeyPair: Pair<BookshelfId, String>? = null

        val imageCacheRepository = object : StubImageCacheRepository() {
            override suspend fun clearBookImageCache(
                bookshelfId: BookshelfId,
                targets: List<BookImageCacheTarget>,
            ): Resource<Unit, Resource.SystemError> {
                capturedBookshelfId = bookshelfId
                capturedTargets = targets
                return Resource.Success(Unit)
            }
        }
        val fileRepository = object : StubFileRepository() {
            override suspend fun findBy(bookshelfId: BookshelfId, path: String): File = book
            override suspend fun clearCacheKey(bookshelfId: BookshelfId, path: String) {
                clearedKeyPair = bookshelfId to path
            }
        }

        val useCase = ClearImageCacheUseCaseImpl(
            imageCacheRepository = imageCacheRepository,
            fileRepository = fileRepository,
        )

        val result = useCase(ClearImageCacheUseCase.BookRequest(bookshelfId, path))

        assertTrue(result is Resource.Success)
        assertEquals(bookshelfId, capturedBookshelfId)
        assertEquals(
            listOf(BookImageCacheTarget(bookshelfId, path, "thumb_key", 24)),
            capturedTargets,
        )
        assertEquals(bookshelfId to path, clearedKeyPair)
    }

    @Test
    fun clearBookImageCache_whenExternalBookNotInDb_usesFallbackPageCountAndSkipsDbClear() =
        runTest {
            val bookshelfId = BookshelfId()
            val path = "content://book.cbz"
            var capturedTargets: List<BookImageCacheTarget>? = null
            var clearCacheKeyCalled = false

            val imageCacheRepository = object : StubImageCacheRepository() {
                override suspend fun clearBookImageCache(
                    bookshelfId: BookshelfId,
                    targets: List<BookImageCacheTarget>,
                ): Resource<Unit, Resource.SystemError> {
                    capturedTargets = targets
                    return Resource.Success(Unit)
                }
            }
            val fileRepository = object : StubFileRepository() {
                override suspend fun findBy(bookshelfId: BookshelfId, path: String): File? = null
                override suspend fun clearCacheKey(bookshelfId: BookshelfId, path: String) {
                    clearCacheKeyCalled = true
                }
            }

            val useCase = ClearImageCacheUseCaseImpl(
                imageCacheRepository = imageCacheRepository,
                fileRepository = fileRepository,
            )

            val result = useCase(
                ClearImageCacheUseCase.BookRequest(bookshelfId, path, totalPageCount = 12),
            )

            assertTrue(result is Resource.Success)
            assertEquals(
                listOf(BookImageCacheTarget(bookshelfId, path, "", 12)),
                capturedTargets,
            )
            assertFalse(clearCacheKeyCalled)
        }

    @Test
    fun clearBookImageCache_whenRepositoryFails_doesNotClearDbKeyAndReturnsError() = runTest {
        val bookshelfId = BookshelfId(1)
        val path = "/manga/vol1.cbz"
        val book = BookFile(
            bookshelfId = bookshelfId,
            name = "vol1.cbz",
            parent = "/manga",
            path = path,
            size = 1024L,
            lastModifier = 100L,
            isHidden = false,
            cacheKey = "thumb_key",
            totalPageCount = 10,
        )
        var clearCacheKeyCalled = false

        val imageCacheRepository = object : StubImageCacheRepository() {
            override suspend fun clearBookImageCache(
                bookshelfId: BookshelfId,
                targets: List<BookImageCacheTarget>,
            ): Resource<Unit, Resource.SystemError> =
                Resource.Error(Resource.SystemError(RuntimeException("Disk error")))
        }
        val fileRepository = object : StubFileRepository() {
            override suspend fun findBy(bookshelfId: BookshelfId, path: String): File = book
            override suspend fun clearCacheKey(bookshelfId: BookshelfId, path: String) {
                clearCacheKeyCalled = true
            }
        }

        val useCase = ClearImageCacheUseCaseImpl(
            imageCacheRepository = imageCacheRepository,
            fileRepository = fileRepository,
        )

        val result = useCase(ClearImageCacheUseCase.BookRequest(bookshelfId, path))

        assertTrue(result is Resource.Error)
        assertFalse(clearCacheKeyCalled)
    }

    @Test
    fun clearBookImageCache_whenCancelled_rethrowsCancellationException() = runTest {
        val bookshelfId = BookshelfId(1)
        val path = "/manga/vol1.cbz"
        val imageCacheRepository = object : StubImageCacheRepository() {
            override suspend fun clearBookImageCache(
                bookshelfId: BookshelfId,
                targets: List<BookImageCacheTarget>,
            ): Resource<Unit, Resource.SystemError> = throw CancellationException("Cancelled")
        }
        val fileRepository = object : StubFileRepository() {
            override suspend fun findBy(bookshelfId: BookshelfId, path: String): File? = null
        }

        val useCase = ClearImageCacheUseCaseImpl(
            imageCacheRepository = imageCacheRepository,
            fileRepository = fileRepository,
        )

        assertFailsWith<CancellationException> {
            useCase(ClearImageCacheUseCase.BookRequest(bookshelfId, path))
        }
    }

    @Test
    fun clearFolderImageCache_whenDirectOnly_clearsDirectBooksAndKeys() = runTest {
        val bookshelfId = BookshelfId(2)
        val folderPath = "/manga"
        val books = listOf(
            BookFile(
                bookshelfId = bookshelfId,
                name = "a.cbz",
                parent = folderPath,
                path = "$folderPath/a.cbz",
                size = 100L,
                lastModifier = 10L,
                isHidden = false,
                cacheKey = "k1",
                totalPageCount = 5,
            ),
        )
        var capturedIncludeSubfolders: Boolean? = null
        var capturedTargets: List<BookImageCacheTarget>? = null
        var clearedFolderScope: Triple<BookshelfId, String, Boolean>? = null

        val imageCacheRepository = object : StubImageCacheRepository() {
            override suspend fun clearBookImageCache(
                bookshelfId: BookshelfId,
                targets: List<BookImageCacheTarget>,
            ): Resource<Unit, Resource.SystemError> {
                capturedTargets = targets
                return Resource.Success(Unit)
            }
        }
        val fileRepository = object : StubFileRepository() {
            override suspend fun findBooksInFolder(
                bookshelfId: BookshelfId,
                parent: String,
                includeSubfolders: Boolean,
            ): List<Book> {
                capturedIncludeSubfolders = includeSubfolders
                return books
            }

            override suspend fun clearCacheKeysInFolder(
                bookshelfId: BookshelfId,
                parent: String,
                includeSubfolders: Boolean,
            ) {
                clearedFolderScope = Triple(bookshelfId, parent, includeSubfolders)
            }
        }

        val useCase = ClearImageCacheUseCaseImpl(
            imageCacheRepository = imageCacheRepository,
            fileRepository = fileRepository,
        )

        val result = useCase(
            ClearImageCacheUseCase.FolderRequest(
                bookshelfId = bookshelfId,
                path = folderPath,
                includeSubfolders = false,
            ),
        )

        assertTrue(result is Resource.Success)
        assertEquals(false, capturedIncludeSubfolders)
        assertEquals(
            listOf(BookImageCacheTarget(bookshelfId, "$folderPath/a.cbz", "k1", 5)),
            capturedTargets,
        )
        assertEquals(Triple(bookshelfId, folderPath, false), clearedFolderScope)
    }

    @Test
    fun clearFolderImageCache_whenIncludeSubfolders_clearsRecursiveBooksAndKeys() = runTest {
        val bookshelfId = BookshelfId(2)
        val folderPath = "/manga"
        val books = listOf(
            BookFile(
                bookshelfId = bookshelfId,
                name = "a.cbz",
                parent = folderPath,
                path = "$folderPath/a.cbz",
                size = 100L,
                lastModifier = 10L,
                isHidden = false,
                cacheKey = "k1",
                totalPageCount = 5,
            ),
            BookFile(
                bookshelfId = bookshelfId,
                name = "b.cbz",
                parent = "$folderPath/sub",
                path = "$folderPath/sub/b.cbz",
                size = 200L,
                lastModifier = 20L,
                isHidden = false,
                cacheKey = "k2",
                totalPageCount = 8,
            ),
        )
        var capturedIncludeSubfolders: Boolean? = null
        var clearedFolderScope: Triple<BookshelfId, String, Boolean>? = null

        val fileRepository = object : StubFileRepository() {
            override suspend fun findBooksInFolder(
                bookshelfId: BookshelfId,
                parent: String,
                includeSubfolders: Boolean,
            ): List<Book> {
                capturedIncludeSubfolders = includeSubfolders
                return books
            }

            override suspend fun clearCacheKeysInFolder(
                bookshelfId: BookshelfId,
                parent: String,
                includeSubfolders: Boolean,
            ) {
                clearedFolderScope = Triple(bookshelfId, parent, includeSubfolders)
            }
        }

        val useCase = ClearImageCacheUseCaseImpl(
            imageCacheRepository = StubImageCacheRepository(),
            fileRepository = fileRepository,
        )

        val result = useCase(
            ClearImageCacheUseCase.FolderRequest(
                bookshelfId = bookshelfId,
                path = folderPath,
                includeSubfolders = true,
            ),
        )

        assertTrue(result is Resource.Success)
        assertEquals(true, capturedIncludeSubfolders)
        assertEquals(Triple(bookshelfId, folderPath, true), clearedFolderScope)
    }

    @Test
    fun clearFolderImageCache_whenRepositoryFails_doesNotClearDbKeysAndReturnsError() = runTest {
        val bookshelfId = BookshelfId(2)
        val folderPath = "/manga"
        var clearDbCalled = false

        val imageCacheRepository = object : StubImageCacheRepository() {
            override suspend fun clearBookImageCache(
                bookshelfId: BookshelfId,
                targets: List<BookImageCacheTarget>,
            ): Resource<Unit, Resource.SystemError> =
                Resource.Error(Resource.SystemError(RuntimeException("Disk error")))
        }
        val fileRepository = object : StubFileRepository() {
            override suspend fun findBooksInFolder(
                bookshelfId: BookshelfId,
                parent: String,
                includeSubfolders: Boolean,
            ): List<Book> = emptyList()

            override suspend fun clearCacheKeysInFolder(
                bookshelfId: BookshelfId,
                parent: String,
                includeSubfolders: Boolean,
            ) {
                clearDbCalled = true
            }
        }

        val useCase = ClearImageCacheUseCaseImpl(
            imageCacheRepository = imageCacheRepository,
            fileRepository = fileRepository,
        )

        val result = useCase(
            ClearImageCacheUseCase.FolderRequest(bookshelfId, folderPath, includeSubfolders = true),
        )

        assertTrue(result is Resource.Error)
        assertFalse(clearDbCalled)
    }

    @Test
    fun clearFolderImageCache_whenCancelled_rethrowsCancellationException() = runTest {
        val bookshelfId = BookshelfId(2)
        val folderPath = "/manga"
        val fileRepository = object : StubFileRepository() {
            override suspend fun findBooksInFolder(
                bookshelfId: BookshelfId,
                parent: String,
                includeSubfolders: Boolean,
            ): List<Book> = throw CancellationException("Cancelled")
        }

        val useCase = ClearImageCacheUseCaseImpl(
            imageCacheRepository = StubImageCacheRepository(),
            fileRepository = fileRepository,
        )

        assertFailsWith<CancellationException> {
            useCase(
                ClearImageCacheUseCase.FolderRequest(
                    bookshelfId,
                    folderPath,
                    includeSubfolders = false,
                ),
            )
        }
    }
}
