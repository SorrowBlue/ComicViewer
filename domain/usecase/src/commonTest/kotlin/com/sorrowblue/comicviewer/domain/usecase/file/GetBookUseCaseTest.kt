/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.file

import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.bookshelf.DeviceStorage
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.storage.RemoteException
import com.sorrowblue.comicviewer.domain.repository.FileRepositoryQueryError
import com.sorrowblue.comicviewer.domain.usecase.StubBookshelfRepository
import com.sorrowblue.comicviewer.domain.usecase.StubFileRepository
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

@OptIn(InternalDataApi::class)
class GetBookUseCaseTest {

    @Test
    fun getBook_delegatesToFileRepositorySyncBookAndReturnsSuccess() = runTest {
        val bookshelfId = BookshelfId(1)
        val bookshelf = DeviceStorage(
            id = bookshelfId,
            displayName = "Test",
            fileCount = 0,
            isDeleted = false,
        )
        val path = "/manga/vol1.cbz"
        val syncedBook = BookFile(
            bookshelfId = bookshelfId,
            name = "vol1.cbz",
            parent = "/manga",
            path = path,
            size = 2048L,
            lastModifier = 500L,
            isHidden = false,
            totalPageCount = 180,
        )
        var syncedBookshelf: Bookshelf? = null
        var syncedPath: String? = null

        val useCase = GetBookUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> = flowOf(bookshelf)
            },
            fileRepository = object : StubFileRepository() {
                override suspend fun syncBook(
                    bookshelf: Bookshelf,
                    path: String,
                ): Resource<Book, FileRepositoryQueryError> {
                    syncedBookshelf = bookshelf
                    syncedPath = path
                    return Resource.Success(syncedBook)
                }
            },
        )

        val result = useCase(GetBookUseCase.Request(bookshelfId, path)).first()

        assertTrue(result is Resource.Success)
        assertEquals(syncedBook, result.data)
        assertEquals(bookshelf, syncedBookshelf)
        assertEquals(path, syncedPath)
    }

    @Test
    fun getBook_whenBookshelfMissing_returnsNotFoundError() = runTest {
        val bookshelfId = BookshelfId(1)
        val useCase = GetBookUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> = flowOf(null)
            },
            fileRepository = StubFileRepository(),
        )

        val result = useCase(GetBookUseCase.Request(bookshelfId, "/manga/vol1.cbz")).first()

        assertEquals(Resource.Error(GetBookUseCase.Error.NotFound), result)
    }

    @Test
    fun getBook_whenSyncBookReturnsNotFound_returnsNotFoundError() = runTest {
        val bookshelfId = BookshelfId(1)
        val bookshelf = DeviceStorage(bookshelfId, "Test", 0, false)
        val useCase = GetBookUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> = flowOf(bookshelf)
            },
            fileRepository = object : StubFileRepository() {
                override suspend fun syncBook(
                    bookshelf: Bookshelf,
                    path: String,
                ): Resource<Book, FileRepositoryQueryError> =
                    Resource.Error(FileRepositoryQueryError.NotFound)
            },
        )

        val result = useCase(GetBookUseCase.Request(bookshelfId, "/manga/missing.cbz")).first()

        assertEquals(Resource.Error(GetBookUseCase.Error.NotFound), result)
    }

    @Test
    fun getBook_whenSyncBookReturnsSystemError_returnsReportedSystemError() = runTest {
        val bookshelfId = BookshelfId(1)
        val bookshelf = DeviceStorage(bookshelfId, "Test", 0, false)
        val useCase = GetBookUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> = flowOf(bookshelf)
            },
            fileRepository = object : StubFileRepository() {
                override suspend fun syncBook(
                    bookshelf: Bookshelf,
                    path: String,
                ): Resource<Book, FileRepositoryQueryError> = Resource.Error(
                    FileRepositoryQueryError.SystemError(RemoteException.NoNetwork()),
                )
            },
        )

        val result = useCase(GetBookUseCase.Request(bookshelfId, "/manga/vol1.cbz")).first()

        assertEquals(Resource.Error(GetBookUseCase.Error.ReportedSystemError), result)
    }

    @Test
    fun getBook_whenSyncBookCancelled_rethrowsCancellationException() = runTest {
        val bookshelfId = BookshelfId(1)
        val bookshelf = DeviceStorage(bookshelfId, "Test", 0, false)
        val useCase = GetBookUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> = flowOf(bookshelf)
            },
            fileRepository = object : StubFileRepository() {
                override suspend fun syncBook(
                    bookshelf: Bookshelf,
                    path: String,
                ): Resource<Book, FileRepositoryQueryError> = Resource.Error(
                    FileRepositoryQueryError.SystemError(CancellationException("Cancelled")),
                )
            },
        )

        assertFailsWith<CancellationException> {
            useCase(GetBookUseCase.Request(bookshelfId, "/manga/vol1.cbz")).first()
        }
    }

    @Test
    fun getBook_whenUpstreamFlowThrows_emitsReportedSystemError() = runTest {
        val bookshelfId = BookshelfId(1)
        val useCase = GetBookUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> = flow {
                    throw IllegalStateException("Upstream flow failure")
                }
            },
            fileRepository = StubFileRepository(),
        )

        val result = useCase(GetBookUseCase.Request(bookshelfId, "/manga/vol1.cbz")).first()

        assertEquals(Resource.Error(GetBookUseCase.Error.ReportedSystemError), result)
    }
}
