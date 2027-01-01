/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.bookshelf

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfFolder
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.download.DownloadTask
import com.sorrowblue.comicviewer.domain.model.file.PathString
import com.sorrowblue.comicviewer.feature.bookshelf.navigation.BookshelfNavKey
import com.sorrowblue.comicviewer.feature.common.file.DownloadManagerSheet
import com.sorrowblue.comicviewer.framework.ui.adaptive.LocalFloatingActionButtonState
import com.sorrowblue.comicviewer.framework.ui.adaptive.NavigationReSelectEffect
import dev.zacsweers.metrox.viewmodel.metroViewModel

@Composable
internal fun BookshelfScreenRoot(
    onSettingsClick: () -> Unit,
    onBookshelfClick: (BookshelfId, PathString) -> Unit,
    onBookshelfInfoClick: (BookshelfFolder) -> Unit,
    onOpenDownloadedBookClick: (DownloadTask) -> Unit = {},
    viewModel: BookshelfViewModel = metroViewModel(),
) {
    val state = rememberBookshelfScreenState()
    val lazyPagingItems = viewModel.bookshelfPagingFlow.collectAsLazyPagingItems()
    val downloadTasks by viewModel.downloadTasksFlow.collectAsStateWithLifecycle()
    val downloadUsageBytes by viewModel.downloadUsageBytesFlow.collectAsStateWithLifecycle()
    val isDownloadSheetBusy by viewModel.isDownloadSheetBusyFlow.collectAsStateWithLifecycle()
    val activeDownloadCount by viewModel.activeDownloadCountFlow.collectAsStateWithLifecycle()
    var showDownloadManagerSheet by remember { mutableStateOf(false) }
    NavigationReSelectEffect(state::onNavigationReSelect)
    BookshelfScreen(
        lazyPagingItems = lazyPagingItems,
        lazyGridState = state.lazyGridState,
        activeDownloadCount = activeDownloadCount,
        onManageDownloadsClick = { showDownloadManagerSheet = true },
        onSettingsClick = onSettingsClick,
        onBookshelfClick = onBookshelfClick,
        onBookshelfInfoClick = onBookshelfInfoClick,
        modifier = Modifier.testTag("BookshelfScreenRoot"),
    )
    if (showDownloadManagerSheet) {
        DownloadManagerSheet(
            tasks = downloadTasks,
            usageBytes = downloadUsageBytes,
            isBusy = isDownloadSheetBusy,
            onDismissRequest = { showDownloadManagerSheet = false },
            onOpenBookClick = { task ->
                showDownloadManagerSheet = false
                onOpenDownloadedBookClick(task)
            },
            onCancelTaskClick = viewModel::onCancelDownloadClick,
            onCancelAllClick = viewModel::onCancelAllDownloadsClick,
            onRetryTaskClick = viewModel::onRetryDownloadClick,
            onDeleteTaskClick = viewModel::onDeleteDownloadClick,
            onDeleteCompletedClick = viewModel::onDeleteCompletedDownloadsClick,
            onClearAllClick = viewModel::onClearAllDownloadsClick,
        )
    }
    val fstate = LocalFloatingActionButtonState.current.getValue(BookshelfNavKey::class)
    fstate.expand = !state.lazyGridState.canScrollForward || !state.lazyGridState.canScrollBackward
}
