/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book.menu

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.settings.BookSettings
import com.sorrowblue.comicviewer.domain.usecase.ClearImageCacheUseCase
import com.sorrowblue.comicviewer.domain.usecase.settings.ManageBookSettingsUseCase
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class, InternalDataApi::class)
class BookMenuViewModelTest {

    private lateinit var dispatcher: TestDispatcher

    @BeforeTest
    fun setup() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun clearImageCache_updatesLoadingStateAndEmitsResult() = runTest(dispatcher) {
        val bookshelfId = BookshelfId(1)
        val path = "/manga/vol1.cbz"
        val gate = CompletableDeferred<Resource<Unit, Unit>>()
        val capturedRequests = mutableListOf<ClearImageCacheUseCase.Request>()
        val fakeClearUseCase = object : ClearImageCacheUseCase() {
            override suspend fun run(request: Request): Resource<Unit, Unit> {
                capturedRequests.add(request)
                return gate.await()
            }
        }
        val viewModel = BookMenuViewModel(
            manageBookSettingsUseCase = FakeManageBookSettingsUseCase(),
            clearImageCacheUseCase = fakeClearUseCase,
        )
        val emittedEvents = mutableListOf<BookMenuEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { emittedEvents.add(it) }
        }
        assertFalse(viewModel.isClearingImageCacheFlow.value)

        viewModel.clearImageCache(bookshelfId = bookshelfId, path = path, totalPageCount = 32)
        // Duplicate call while loading should be ignored
        viewModel.clearImageCache(bookshelfId = bookshelfId, path = path, totalPageCount = 32)
        runCurrent()

        assertTrue(viewModel.isClearingImageCacheFlow.value)

        gate.complete(Resource.Success(Unit))
        advanceUntilIdle()

        assertFalse(viewModel.isClearingImageCacheFlow.value)
        assertEquals(
            listOf<ClearImageCacheUseCase.Request>(
                ClearImageCacheUseCase.BookRequest(bookshelfId, path, 32),
            ),
            capturedRequests,
        )
        assertEquals(
            listOf<BookMenuEvent>(BookMenuEvent.ClearImageCacheResult(true)),
            emittedEvents,
        )
    }

    @Test
    fun clearImageCache_whenFails_emitsFailureAndResetsLoadingState() = runTest(dispatcher) {
        val bookshelfId = BookshelfId(2)
        val path = "/manga/vol2.cbz"
        val fakeClearUseCase = object : ClearImageCacheUseCase() {
            override suspend fun run(request: Request): Resource<Unit, Unit> = Resource.Error(Unit)
        }
        val viewModel = BookMenuViewModel(
            manageBookSettingsUseCase = FakeManageBookSettingsUseCase(),
            clearImageCacheUseCase = fakeClearUseCase,
        )
        val emittedEvents = mutableListOf<BookMenuEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { emittedEvents.add(it) }
        }

        viewModel.clearImageCache(bookshelfId = bookshelfId, path = path, totalPageCount = 10)
        advanceUntilIdle()

        assertFalse(viewModel.isClearingImageCacheFlow.value)
        assertEquals(
            listOf<BookMenuEvent>(BookMenuEvent.ClearImageCacheResult(false)),
            emittedEvents,
        )
    }
}

private class FakeManageBookSettingsUseCase : ManageBookSettingsUseCase {
    private val state = MutableStateFlow(BookSettings())
    override val settings: Flow<BookSettings> = state

    override suspend fun edit(action: (BookSettings) -> BookSettings) {
        state.value = action(state.value)
    }
}
