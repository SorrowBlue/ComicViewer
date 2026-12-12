/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book.menu

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.flowWithLifecycle
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.settings.BookSettings
import com.sorrowblue.comicviewer.domain.model.settings.BookSettings.PageFormat
import com.sorrowblue.comicviewer.feature.book.section.PageFormat2
import com.sorrowblue.comicviewer.feature.book.section.PageScale
import com.sorrowblue.comicviewer.framework.ui.FrameworkResString
import comicviewer.framework.ui.generated.resources.msg_clear_image_cache_completed
import comicviewer.framework.ui.generated.resources.msg_clear_image_cache_failed
import dev.zacsweers.metrox.viewmodel.metroViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.jetbrains.compose.resources.getString

@Composable
internal fun rememberBookMenuScreenState(
    bookshelfId: BookshelfId,
    path: String,
    totalPageCount: Int,
    viewModel: BookMenuViewModel = metroViewModel(),
): BookMenuScreenState {
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return remember(lifecycle, bookshelfId, path, totalPageCount) {
        BookMenuScreenStateImpl(
            bookshelfId = bookshelfId,
            path = path,
            totalPageCount = totalPageCount,
            coroutineScope = coroutineScope,
            lifecycle = lifecycle,
            snackbarHostState = snackbarHostState,
            bookSettingsFlow = viewModel.bookSettingsFlow,
            isClearingImageCacheFlow = viewModel.isClearingImageCacheFlow,
            events = viewModel.events,
            updateBookSettings = viewModel::updateBookSettings,
            clearImageCache = viewModel::clearImageCache,
        )
    }
}

internal interface BookMenuScreenState {
    val uiState: BookMenuScreenUiState
    val snackbarHostState: SnackbarHostState

    fun onPageFormatChange(pageFormat2: PageFormat2)

    fun onPageScaleChange(pageScale: PageScale)

    fun onClearImageCacheClick()
}

private class BookMenuScreenStateImpl(
    private val bookshelfId: BookshelfId,
    private val path: String,
    private val totalPageCount: Int,
    coroutineScope: CoroutineScope,
    lifecycle: Lifecycle,
    override val snackbarHostState: SnackbarHostState,
    private val bookSettingsFlow: SharedFlow<BookSettings>,
    isClearingImageCacheFlow: StateFlow<Boolean>,
    events: SharedFlow<BookMenuEvent>,
    private val updateBookSettings: (BookSettings) -> Unit,
    private val clearImageCache: (BookshelfId, String, Int) -> Unit,
) : BookMenuScreenState {

    override var uiState by mutableStateOf(BookMenuScreenUiState())
        private set

    init {
        bookSettingsFlow
            .flowWithLifecycle(lifecycle)
            .onEach {
                uiState = uiState.copy(
                    pageFormat2 = when (it.pageFormat) {
                        Default -> PageFormat2.Default
                        Spread -> PageFormat2.Spread
                        Split -> PageFormat2.Split
                        Auto -> PageFormat2.SplitSpread
                    },
                    pageScale = when (it.pageScale) {
                        Fit -> PageScale.Fit
                        FillWidth -> PageScale.FillWidth
                        FillHeight -> PageScale.FillHeight
                        Inside -> PageScale.Inside
                        None -> PageScale.None
                        FillBounds -> PageScale.FillBounds
                    },
                )
            }.launchIn(coroutineScope)

        isClearingImageCacheFlow
            .flowWithLifecycle(lifecycle)
            .onEach { isClearing ->
                uiState = uiState.copy(isClearingImageCache = isClearing)
            }.launchIn(coroutineScope)

        events
            .flowWithLifecycle(lifecycle)
            .onEach { event ->
                when (event) {
                    is BookMenuEvent.ClearImageCacheResult -> {
                        val message = getString(
                            if (event.isSuccess) {
                                FrameworkResString.msg_clear_image_cache_completed
                            } else {
                                FrameworkResString.msg_clear_image_cache_failed
                            },
                        )
                        snackbarHostState.showSnackbar(message)
                    }
                }
            }.launchIn(coroutineScope)
    }

    override fun onPageFormatChange(pageFormat2: PageFormat2) {
        updateBookSettings(
            bookSettingsFlow.replayCache.first().copy(
                pageFormat = when (pageFormat2) {
                    Default -> PageFormat.Default
                    Split -> PageFormat.Split
                    Spread -> PageFormat.Spread
                    SplitSpread -> PageFormat.Auto
                },
            ),
        )
    }

    override fun onPageScaleChange(pageScale: PageScale) {
        updateBookSettings(
            bookSettingsFlow.replayCache.first().copy(
                pageScale = when (pageScale) {
                    Fit -> BookSettings.PageScale.Fit
                    FillHeight -> BookSettings.PageScale.FillHeight
                    FillWidth -> BookSettings.PageScale.FillWidth
                    Inside -> BookSettings.PageScale.Inside
                    None -> BookSettings.PageScale.None
                    FillBounds -> BookSettings.PageScale.FillBounds
                },
            ),
        )
    }

    override fun onClearImageCacheClick() {
        clearImageCache(bookshelfId, path, totalPageCount)
    }
}
