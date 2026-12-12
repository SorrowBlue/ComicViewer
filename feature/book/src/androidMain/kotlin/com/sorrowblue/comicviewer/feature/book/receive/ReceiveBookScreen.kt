/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book.receive

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.skydoves.navgraph.annotations.NavDestination
import com.github.skydoves.navgraph.annotations.NavEdge
import com.github.skydoves.navgraph.annotations.NavPreview
import com.sorrowblue.comicviewer.domain.model.collection.CollectionId
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.feature.book.BookScreen
import com.sorrowblue.comicviewer.feature.book.BookScreenUiState
import com.sorrowblue.comicviewer.feature.book.navigation.BookMenuNavKey
import com.sorrowblue.comicviewer.feature.book.navigation.ReceiveBookNavKey
import com.sorrowblue.comicviewer.feature.book.rememberBookScreenState
import com.sorrowblue.comicviewer.feature.book.section.BookSheetUiState
import com.sorrowblue.comicviewer.feature.book.wrapper.BookErrorScreen
import com.sorrowblue.comicviewer.feature.book.wrapper.BookLoadingScreen
import com.sorrowblue.comicviewer.framework.ui.preview.PreviewTheme
import com.sorrowblue.comicviewer.framework.ui.preview.fake.fakeBookFile
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel

@NavDestination(ReceiveBookNavKey::class)
@NavEdge(BookMenuNavKey::class)
@Composable
internal fun ReceiveBookScreenRoot(
    uri: String,
    onBackClick: () -> Unit,
    onSettingsClick: () -> Unit = {},
    onContainerLongClick: (Book) -> Unit = {},
) {
    val viewModel = assistedMetroViewModel<ReceiveBookViewModel, ReceiveBookViewModel.Factory> {
        create(uri = uri)
    }
    val prepareUiState by viewModel.uiStateFlow.collectAsStateWithLifecycle()

    Surface(modifier = Modifier.fillMaxSize()) {
        when (val uiState = prepareUiState) {
            is BookScreenUiState.Loading ->
                BookLoadingScreen(uiState = uiState, onBackClick = onBackClick)

            is BookScreenUiState.Error ->
                BookErrorScreen(uiState = uiState, onBackClick = onBackClick)

            is BookScreenUiState.Loaded -> {
                val state = rememberBookScreenState(initialUiState = uiState)
                BookScreen(
                    uiState = state.uiState,
                    pagerState = state.pagerState,
                    pages = state.pages,
                    onBackClick = onBackClick,
                    onNextBookClick = {},
                    onContainerClick = state::toggleTooltip,
                    onContainerLongClick = { onContainerLongClick(state.uiState.book) },
                    onPageChange = state::onPageChange,
                    onPageMeasure = state::onPageMeasure,
                    onSettingsClick = onSettingsClick,
                )
            }
        }
    }
}

@NavPreview(ReceiveBookNavKey::class, primary = true)
@Preview
@Composable
private fun ReceiveBookScreenPreview() = PreviewTheme {
    BookScreen(
        uiState = BookScreenUiState.Loaded(
            book = fakeBookFile(),
            bookSheetUiState = BookSheetUiState(
                book = fakeBookFile(),
            ),
            collectionId = CollectionId(),
            alwaysOpenFromFirstPage = false,
        ),
        pagerState = rememberPagerState { 0 },
        pages = [],
        onBackClick = {},
        onNextBookClick = {},
        onContainerClick = {},
        onContainerLongClick = {},
        onPageChange = {},
        onPageMeasure = { _, _, _ -> },
        onSettingsClick = {},
    )
}
