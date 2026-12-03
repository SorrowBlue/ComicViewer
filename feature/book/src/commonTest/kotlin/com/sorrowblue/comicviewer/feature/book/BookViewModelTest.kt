/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.CreationExtras
import com.sorrowblue.comicviewer.domain.model.book.BookPage
import com.sorrowblue.comicviewer.domain.model.book.BookPageSession
import com.sorrowblue.comicviewer.domain.model.book.NextPage
import com.sorrowblue.comicviewer.domain.model.book.PageAspectRatio
import com.sorrowblue.comicviewer.domain.model.book.SplitPart
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.collection.CollectionId
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.settings.BookSettings
import com.sorrowblue.comicviewer.domain.model.settings.ViewerSettings
import com.sorrowblue.comicviewer.domain.usecase.book.BuildBookPagesUseCase
import com.sorrowblue.comicviewer.domain.usecase.book.OpenBookPageSessionUseCase
import com.sorrowblue.comicviewer.domain.usecase.file.GetBookUseCase
import com.sorrowblue.comicviewer.domain.usecase.file.GetNextBookUseCase
import com.sorrowblue.comicviewer.domain.usecase.file.UpdateLastReadPageUseCase
import com.sorrowblue.comicviewer.domain.usecase.settings.ManageBookSettingsUseCase
import com.sorrowblue.comicviewer.domain.usecase.settings.ManageViewerSettingsUseCase
import com.sorrowblue.comicviewer.feature.book.wrapper.BookWrapperViewModel
import kotlin.reflect.KClass
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class, InternalDataApi::class)
class BookViewModelTest {

    private lateinit var dispatcher: TestDispatcher
    private lateinit var testScope: TestScope

    @BeforeTest
    fun setup() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        testScope = TestScope(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun bookWrapperViewModelRetainsLoadedStateWhenReCollectingAfterNavigation() =
        testScope.runTest {
            val bookshelfId = BookshelfId(1)
            val book = createBookFile(
                bookshelfId = bookshelfId,
                totalPageCount = 20,
                lastPageRead = 4,
            )
            val viewModel = BookWrapperViewModel(
                bookshelfId = bookshelfId,
                path = book.path,
                name = book.name,
                collectionId = CollectionId(),
                getBookUseCase = FakeGetBookUseCase(Resource.Success(book)),
                manageViewerSettingsUseCase = FakeManageViewerSettingsUseCase(),
            )

            assertIs<BookScreenUiState.Loading>(viewModel.uiStateFlow.value)

            runCurrent()

            val loadedState = assertIs<BookScreenUiState.Loaded>(viewModel.uiStateFlow.value)
            assertEquals(book, loadedState.book)
        }

    @Test
    fun bookViewModelPreservesSessionUiStateAndSavedPagerIndexAcrossScreenRecreation() =
        testScope.runTest {
            val book = createBookFile(
                bookshelfId = BookshelfId(1),
                totalPageCount = 10,
                lastPageRead = 2,
            )
            val updateHistory = FakeUpdateLastReadPageUseCase()

            val viewModel = BookViewModel(
                book = book,
                collectionId = CollectionId(),
                isCompactWindowClass = true,
                ioDispatcher = dispatcher,
                manageBookSettingsUseCase = FakeManageBookSettingsUseCase(),
                manageViewerSettingsUseCase = FakeManageViewerSettingsUseCase(),
                getNextBookUseCase = FakeGetNextBookUseCase(),
                updateLastReadPageUseCase = updateHistory,
                openBookPageSessionUseCase = FakeOpenBookPageSessionUseCase(),
                buildBookPagesUseCase = FakeBuildBookPagesUseCase(),
            )

            runCurrent()

            val initialState = viewModel.sessionUiState.value
            assertTrue(initialState.isInitialized)
            assertEquals(1, initialState.configVersion)
            assertEquals(12, initialState.pages.size)
            assertEquals(3, initialState.savedPagerIndex)

            viewModel.onPagerIndexChanged(7, persistHistory = true)
            runCurrent()

            val scrolledState = viewModel.sessionUiState.value
            assertTrue(scrolledState.isInitialized)
            assertEquals(1, scrolledState.configVersion)
            assertEquals(7, scrolledState.savedPagerIndex)
            assertEquals(initialState.pages, scrolledState.pages)
            assertTrue(updateHistory.savedPages.isNotEmpty())
        }

    @Test
    fun bookViewModelResolvesSplitAndSpreadPagesAndReplaysMeasuredAspectRatiosOnFormatSwitch() =
        testScope.runTest {
            val bookSettings = FakeManageBookSettingsUseCase(
                BookSettings(pageFormat = BookSettings.PageFormat.Split),
            )
            val book = createBookFile(
                bookshelfId = BookshelfId(1),
                totalPageCount = 3,
                lastPageRead = 1,
            )
            val viewModel = BookViewModel(
                book = book,
                collectionId = CollectionId(),
                isCompactWindowClass = true,
                ioDispatcher = dispatcher,
                manageBookSettingsUseCase = bookSettings,
                manageViewerSettingsUseCase = FakeManageViewerSettingsUseCase(),
                getNextBookUseCase = FakeGetNextBookUseCase(),
                updateLastReadPageUseCase = FakeUpdateLastReadPageUseCase(),
                openBookPageSessionUseCase = FakeOpenBookPageSessionUseCase(),
                buildBookPagesUseCase = FakeBuildBookPagesUseCase(),
            )
            runCurrent()

            // Initial: [NextPage(prev), Single(0, pending), Single(1, pending), Single(2, pending), NextPage(next)]
            assertEquals(2, viewModel.sessionUiState.value.savedPagerIndex)

            // Page 0 measured as Landscape before current page -> splits into Right(0) + Left(0)
            viewModel.onPageMeasured(pageIndex = 0, aspectRatio = PageAspectRatio.Landscape)
            runCurrent()

            val afterSplit = viewModel.sessionUiState.value
            assertEquals(1, afterSplit.configVersion)
            assertEquals(6, afterSplit.pages.size)
            assertEquals(BookPage.Split(0, SplitPart.Right), afterSplit.pages[1])
            assertEquals(BookPage.Split(0, SplitPart.Left), afterSplit.pages[2])
            // Current page (pageIndex = 1) shifted from index 2 to index 3 automatically
            assertEquals(3, afterSplit.savedPagerIndex)

            // Measure pages 1 and 2 as Portrait, then switch to Spread -> pairs 1 and 2 immediately!
            viewModel.onPageMeasured(pageIndex = 1, aspectRatio = PageAspectRatio.Portrait)
            viewModel.onPageMeasured(pageIndex = 2, aspectRatio = PageAspectRatio.Portrait)
            bookSettings.edit { it.copy(pageFormat = BookSettings.PageFormat.Spread) }
            runCurrent()

            val spreadState = viewModel.sessionUiState.value
            assertEquals(2, spreadState.configVersion)
            assertEquals(
                listOf(
                    NextPage(false, emptyList()),
                    BookPage.Single(0),
                    BookPage.Spread(1, 2),
                    NextPage(true, emptyList()),
                ),
                spreadState.pages,
            )
            assertEquals(2, spreadState.savedPagerIndex)
        }

    @Test
    fun bookViewModelSkipsNextPageAndDbHistoryUpdatesForExternalShareContentsBook() =
        testScope.runTest {
            val externalBook = createBookFile(
                bookshelfId = BookshelfId(),
                totalPageCount = 4,
                lastPageRead = 0,
            )
            val updateHistory = FakeUpdateLastReadPageUseCase()
            val getNextBook = FakeGetNextBookUseCase()

            val viewModel = BookViewModel(
                book = externalBook,
                collectionId = CollectionId(),
                isCompactWindowClass = true,
                ioDispatcher = dispatcher,
                manageBookSettingsUseCase = FakeManageBookSettingsUseCase(),
                manageViewerSettingsUseCase = FakeManageViewerSettingsUseCase(),
                getNextBookUseCase = getNextBook,
                updateLastReadPageUseCase = updateHistory,
                openBookPageSessionUseCase = FakeOpenBookPageSessionUseCase(),
                buildBookPagesUseCase = FakeBuildBookPagesUseCase(),
            )
            runCurrent()

            val state = viewModel.sessionUiState.value
            assertEquals(4, state.pages.size)
            assertTrue(state.pages.none { it is NextPage })
            assertEquals(0, getNextBook.callCount)

            viewModel.onPagerIndexChanged(2, persistHistory = true)
            viewModel.saveCurrentLastReadPage()
            runCurrent()
            assertTrue(updateHistory.savedPages.isEmpty())
        }

    @Test
    fun bookViewModelClosesOpenedBookPageSessionWhenViewModelStoreClears() = testScope.runTest {
        val book = createBookFile(
            bookshelfId = BookshelfId(1),
            totalPageCount = 5,
            lastPageRead = 0,
        )
        val sessionUseCase = FakeOpenBookPageSessionUseCase()
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: KClass<T>, extras: CreationExtras): T =
                BookViewModel(
                    book = book,
                    collectionId = CollectionId(),
                    isCompactWindowClass = true,
                    ioDispatcher = dispatcher,
                    manageBookSettingsUseCase = FakeManageBookSettingsUseCase(),
                    manageViewerSettingsUseCase = FakeManageViewerSettingsUseCase(),
                    getNextBookUseCase = FakeGetNextBookUseCase(),
                    updateLastReadPageUseCase = FakeUpdateLastReadPageUseCase(),
                    openBookPageSessionUseCase = sessionUseCase,
                    buildBookPagesUseCase = FakeBuildBookPagesUseCase(),
                ) as T
        }

        val _ = ViewModelProvider.create(store, factory)[BookViewModel::class]
        runCurrent()

        assertEquals(book, sessionUseCase.openedBook)
        assertFalse(sessionUseCase.closed)

        store.clear()
        advanceUntilIdle()

        assertTrue(sessionUseCase.closed)
    }

    private fun createBookFile(
        bookshelfId: BookshelfId,
        totalPageCount: Int,
        lastPageRead: Int,
    ): BookFile = BookFile(
        bookshelfId = bookshelfId,
        name = "test.cbz",
        parent = "/books",
        path = "/books/test.cbz",
        size = 1024L,
        lastModifier = 0L,
        isHidden = false,
        totalPageCount = totalPageCount,
        lastPageRead = lastPageRead,
    )

    private class FakeGetBookUseCase(private val result: Resource<Book, Error>) :
        GetBookUseCase() {
        override fun run(request: Request): Flow<Resource<Book, Error>> = flowOf(result)
    }

    private class FakeManageBookSettingsUseCase(initial: BookSettings = BookSettings()) :
        ManageBookSettingsUseCase {
        val flow = MutableStateFlow(initial)
        override val settings: Flow<BookSettings> = flow

        override suspend fun edit(action: (BookSettings) -> BookSettings) {
            flow.update(action)
        }
    }

    private class FakeManageViewerSettingsUseCase : ManageViewerSettingsUseCase {
        val flow = MutableStateFlow(ViewerSettings())
        override val settings: Flow<ViewerSettings> = flow

        override suspend fun edit(action: (ViewerSettings) -> ViewerSettings) {
            flow.update(action)
        }
    }

    private class FakeGetNextBookUseCase : GetNextBookUseCase() {
        var callCount: Int = 0
            private set

        override suspend fun run(request: Request): Resource<Book, Error> {
            callCount++
            return Resource.Error(Error.NotFound)
        }
    }

    private class FakeUpdateLastReadPageUseCase : UpdateLastReadPageUseCase() {
        val savedPages = mutableListOf<Int>()

        override suspend fun run(request: Request): Resource<Unit, Unit> {
            savedPages.add(request.lastReadPage)
            return Resource.Success(Unit)
        }
    }

    private class FakeOpenBookPageSessionUseCase : OpenBookPageSessionUseCase() {
        var openedBook: Book? = null
            private set
        var closed: Boolean = false
            private set

        override suspend fun run(request: Book): Resource<BookPageSession, Unit> {
            openedBook = request
            return Resource.Success(
                BookPageSession {
                    closed = true
                },
            )
        }
    }

    private class FakeBuildBookPagesUseCase : BuildBookPagesUseCase() {
        override suspend fun run(request: Request): Resource<List<BookPage>, Unit> {
            val effectiveFormat = when (request.pageFormat) {
                BookSettings.PageFormat.Auto -> if (request.isCompactWindow) {
                    BookSettings.PageFormat.Split
                } else {
                    BookSettings.PageFormat.Spread
                }

                else -> request.pageFormat
            }
            val pages: List<BookPage> = when (effectiveFormat) {
                BookSettings.PageFormat.Default ->
                    List(request.totalPageCount) { BookPage.Single(it) }

                BookSettings.PageFormat.Split -> buildList {
                    for (i in 0 until request.totalPageCount) {
                        when (request.aspectRatios[i]) {
                            null -> add(BookPage.Single(i, isPendingSplitCheck = true))

                            PageAspectRatio.Portrait -> add(BookPage.Single(i))

                            PageAspectRatio.Landscape -> {
                                add(BookPage.Split(i, SplitPart.Right))
                                add(BookPage.Split(i, SplitPart.Left))
                            }
                        }
                    }
                }

                BookSettings.PageFormat.Spread,
                BookSettings.PageFormat.Auto,
                -> buildList {
                    var page = 0
                    while (page < request.totalPageCount) {
                        val r1 = request.aspectRatios[page]
                        when {
                            page == 0 ||
                                r1 == PageAspectRatio.Landscape ||
                                page + 1 >= request.totalPageCount -> {
                                add(BookPage.Single(page))
                                page += 1
                            }

                            r1 == PageAspectRatio.Portrait &&
                                request.aspectRatios[page + 1] == PageAspectRatio.Portrait -> {
                                add(BookPage.Spread(page, page + 1))
                                page += 2
                            }

                            else -> {
                                add(BookPage.Single(page))
                                add(BookPage.Single(page + 1))
                                page += 2
                            }
                        }
                    }
                }
            }
            return Resource.Success(pages)
        }
    }
}
