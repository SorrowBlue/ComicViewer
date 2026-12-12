/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book.menu

import androidx.compose.runtime.Composable
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId

@Composable
internal fun BookMenuScreenRoot(
    bookshelfId: BookshelfId,
    path: String,
    totalPageCount: Int,
    onDismissRequest: () -> Unit,
) {
    val state = rememberBookMenuScreenState(
        bookshelfId = bookshelfId,
        path = path,
        totalPageCount = totalPageCount,
    )
    BookMenuScreen(
        uiState = state.uiState,
        snackbarHostState = state.snackbarHostState,
        onDismissRequest = onDismissRequest,
        onPageFormatChange = state::onPageFormatChange,
        onPageScaleChange = state::onPageScaleChange,
        onClearImageCacheClick = state::onClearImageCacheClick,
    )
}
