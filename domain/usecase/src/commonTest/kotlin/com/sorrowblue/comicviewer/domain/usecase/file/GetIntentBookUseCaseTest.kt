/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.file

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.repository.FileRepositoryQueryError
import com.sorrowblue.comicviewer.domain.usecase.StubFileRepository
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

@OptIn(InternalDataApi::class)
class GetIntentBookUseCaseTest {

    @Test
    fun getIntentBook_whenResolveShareBookSucceeds_returnsSuccess() = runTest {
        val uri = "content://example/book.cbz"
        val expectedBook = BookFile(
            bookshelfId = BookshelfId(0),
            name = "book.cbz",
            parent = "",
            path = uri,
            size = 1024L,
            lastModifier = 100L,
            isHidden = false,
            totalPageCount = 48,
        )
        val fileRepository = object : StubFileRepository() {
            override suspend fun resolveShareBook(
                uri: String,
            ): Resource<BookFile, FileRepositoryQueryError> = Resource.Success(expectedBook)
        }

        val useCase = GetIntentBookUseCaseImpl(fileRepository)
        val result = useCase(uri)

        assertTrue(result is Resource.Success)
        assertEquals(expectedBook, result.data)
    }

    @Test
    fun getIntentBook_whenResolveShareBookReturnsNotFoundOrSystemError_returnsError() = runTest {
        val uri = "content://example/folder"
        val notFoundUseCase = GetIntentBookUseCaseImpl(
            object : StubFileRepository() {
                override suspend fun resolveShareBook(
                    uri: String,
                ): Resource<BookFile, FileRepositoryQueryError> =
                    Resource.Error(FileRepositoryQueryError.NotFound)
            },
        )
        assertTrue(notFoundUseCase(uri) is Resource.Error)

        val systemErrorUseCase = GetIntentBookUseCaseImpl(
            object : StubFileRepository() {
                override suspend fun resolveShareBook(
                    uri: String,
                ): Resource<BookFile, FileRepositoryQueryError> =
                    Resource.Error(FileRepositoryQueryError.SystemError(RuntimeException("fail")))
            },
        )
        assertTrue(systemErrorUseCase(uri) is Resource.Error)
    }

    @Test
    fun getIntentBook_whenCancelled_rethrowsCancellationException() = runTest {
        val uri = "content://example/book.cbz"
        val useCase = GetIntentBookUseCaseImpl(
            object : StubFileRepository() {
                override suspend fun resolveShareBook(
                    uri: String,
                ): Resource<BookFile, FileRepositoryQueryError> = Resource.Error(
                    FileRepositoryQueryError.SystemError(CancellationException("Cancelled")),
                )
            },
        )

        assertFailsWith<CancellationException> {
            useCase(uri)
        }
    }
}
