/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.book

import com.sorrowblue.comicviewer.domain.model.book.BookPage
import com.sorrowblue.comicviewer.domain.model.book.BookPageSession
import com.sorrowblue.comicviewer.domain.model.book.PageAspectRatio
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.settings.BookSettings
import com.sorrowblue.comicviewer.domain.repository.BookPageRepository
import com.sorrowblue.comicviewer.domain.service.book.BookPageLayoutService
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.createGraph
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlinx.coroutines.test.runTest

@DependencyGraph(scope = AppScope::class)
internal interface TestGraph {
    val buildBookPagesUseCase: BuildBookPagesUseCase
}

class BookPageUseCaseTest {

    private lateinit var buildBookPagesUseCase: BuildBookPagesUseCase

    @BeforeTest
    fun setup() {
        val graph = createGraph<TestGraph>()
        buildBookPagesUseCase = graph.buildBookPagesUseCase
    }

    @Test
    fun buildBookPagesUseCaseDelegatesToService() = runTest {
        val resource = buildBookPagesUseCase(
            BuildBookPagesUseCase.Request(
                totalPageCount = 3,
                pageFormat = BookSettings.PageFormat.Spread,
                isCompactWindow = false,
                aspectRatios = mapOf(
                    0 to PageAspectRatio.Portrait,
                    1 to PageAspectRatio.Portrait,
                    2 to PageAspectRatio.Portrait,
                ),
            ),
        )
        assertIs<Resource.Success<List<BookPage>>>(resource)
        assertEquals(
            listOf(
                BookPage.Single(0),
                BookPage.Spread(1, 2),
            ),
            resource.data,
        )
    }

    @Test
    fun buildBookPagesUseCaseReturnsErrorWhenServiceThrowsException() = runTest {
        val failingService = object : BookPageLayoutService {
            override fun buildPages(
                totalPageCount: Int,
                pageFormat: BookSettings.PageFormat,
                isCompactWindow: Boolean,
                aspectRatios: Map<Int, PageAspectRatio>,
            ): List<BookPage> = error("Layout error")
        }
        val useCase = BuildBookPagesUseCaseImpl(failingService)
        val result = useCase(
            BuildBookPagesUseCase.Request(
                totalPageCount = 2,
                pageFormat = BookSettings.PageFormat.Spread,
                isCompactWindow = false,
            ),
        )
        assertEquals(Resource.Error(Unit), result)
    }

    @Test
    fun buildBookPagesUseCaseRethrowsCancellationException() = runTest {
        val cancellingService = object : BookPageLayoutService {
            override fun buildPages(
                totalPageCount: Int,
                pageFormat: BookSettings.PageFormat,
                isCompactWindow: Boolean,
                aspectRatios: Map<Int, PageAspectRatio>,
            ): List<BookPage> = throw CancellationException("Cancelled")
        }
        val useCase = BuildBookPagesUseCaseImpl(cancellingService)
        assertFailsWith<CancellationException> {
            useCase(
                BuildBookPagesUseCase.Request(
                    totalPageCount = 2,
                    pageFormat = BookSettings.PageFormat.Spread,
                    isCompactWindow = false,
                ),
            )
        }
    }

    @OptIn(InternalDataApi::class)
    @Test
    fun openBookPageSessionUseCaseDelegatesToRepository() = runTest {
        val sampleBook = BookFile(
            bookshelfId = BookshelfId(1),
            name = "vol1.cbz",
            parent = "/manga",
            path = "/manga/vol1.cbz",
            size = 1024L,
            lastModifier = 100L,
            isHidden = false,
        )
        val expectedSession = BookPageSession {}
        var capturedBook: Book? = null
        val useCase = OpenBookPageSessionUseCaseImpl(
            bookPageRepository = object : BookPageRepository {
                override suspend fun openSession(book: Book): BookPageSession {
                    capturedBook = book
                    return expectedSession
                }

                override suspend fun closeIdleReaders() = Unit

                override suspend fun closeReadersFor(
                    bookshelfId: BookshelfId,
                    pathPrefix: String?,
                ) = Unit
            },
        )

        val result = useCase(sampleBook)

        assertIs<Resource.Success<BookPageSession>>(result)
        assertSame(expectedSession, result.data)
        assertEquals(sampleBook, capturedBook)
    }

    @OptIn(InternalDataApi::class)
    @Test
    fun openBookPageSessionUseCaseReturnsErrorWhenRepositoryThrowsException() = runTest {
        val sampleBook = BookFile(
            bookshelfId = BookshelfId(1),
            name = "vol1.cbz",
            parent = "/manga",
            path = "/manga/vol1.cbz",
            size = 1024L,
            lastModifier = 100L,
            isHidden = false,
        )
        val useCase = OpenBookPageSessionUseCaseImpl(
            bookPageRepository = object : BookPageRepository {
                override suspend fun openSession(book: Book): BookPageSession = error("Open failed")

                override suspend fun closeIdleReaders() = Unit

                override suspend fun closeReadersFor(
                    bookshelfId: BookshelfId,
                    pathPrefix: String?,
                ) = Unit
            },
        )

        val result = useCase(sampleBook)

        assertEquals(Resource.Error(Unit), result)
    }

    @OptIn(InternalDataApi::class)
    @Test
    fun openBookPageSessionUseCaseRethrowsCancellationException() = runTest {
        val sampleBook = BookFile(
            bookshelfId = BookshelfId(1),
            name = "vol1.cbz",
            parent = "/manga",
            path = "/manga/vol1.cbz",
            size = 1024L,
            lastModifier = 100L,
            isHidden = false,
        )
        val useCase = OpenBookPageSessionUseCaseImpl(
            bookPageRepository = object : BookPageRepository {
                override suspend fun openSession(book: Book): BookPageSession =
                    throw CancellationException("Cancelled")

                override suspend fun closeIdleReaders() = Unit

                override suspend fun closeReadersFor(
                    bookshelfId: BookshelfId,
                    pathPrefix: String?,
                ) = Unit
            },
        )

        assertFailsWith<CancellationException> {
            useCase(sampleBook)
        }
    }
}
