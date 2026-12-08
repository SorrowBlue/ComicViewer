/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book.menu

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.flowWithLifecycle
import com.sorrowblue.comicviewer.domain.model.settings.BookSettings
import com.sorrowblue.comicviewer.domain.model.settings.BookSettings.PageFormat
import com.sorrowblue.comicviewer.feature.book.section.PageFormat2
import com.sorrowblue.comicviewer.feature.book.section.PageScale
import dev.zacsweers.metrox.viewmodel.metroViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

@Composable
internal fun rememberBookMenuScreenState(
    viewModel: BookMenuViewModel = metroViewModel(),
): BookMenuScreenState {
    val coroutineScope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return remember(lifecycle) {
        BookMenuScreenStateImpl(
            coroutineScope = coroutineScope,
            lifecycle = lifecycle,
            bookSettingsFlow = viewModel.bookSettingsFlow,
            updateBookSettings = viewModel::updateBookSettings,
        )
    }
}

internal interface BookMenuScreenState {
    val uiState: BookMenuScreenUiState

    fun onPageFormatChange(pageFormat2: PageFormat2)

    fun onPageScaleChange(pageScale: PageScale)
}

private class BookMenuScreenStateImpl(
    coroutineScope: CoroutineScope,
    lifecycle: Lifecycle,
    private val bookSettingsFlow: SharedFlow<BookSettings>,
    private val updateBookSettings: (BookSettings) -> Unit,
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
}
