/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.folder

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.BookFolder
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.feature.common.FeatureCommonResString
import com.sorrowblue.comicviewer.feature.common.file.ClearFolderImageCacheDialog
import com.sorrowblue.comicviewer.feature.common.file.DownloadFolderDialog
import com.sorrowblue.comicviewer.feature.common.file.DownloadManagerSheet
import com.sorrowblue.comicviewer.framework.ui.EventEffect
import comicviewer.feature.common.generated.resources.msg_clear_image_cache_completed
import comicviewer.feature.common.generated.resources.msg_clear_image_cache_failed
import comicviewer.feature.common.generated.resources.msg_download_already_completed
import comicviewer.feature.common.generated.resources.msg_download_enqueued
import comicviewer.feature.common.generated.resources.msg_download_failed
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import org.jetbrains.compose.resources.getString

@OptIn(InternalDataApi::class)
@Composable
fun FolderScreenRoot(
    bookshelfId: BookshelfId,
    path: String,
    restorePath: String?,
    showSearch: Boolean,
    onBackClick: () -> Unit,
    onSearchClick: () -> Unit,
    onFileClick: (File) -> Unit,
    onFileInfoClick: (File) -> Unit,
    onSettingsClick: () -> Unit,
    onRestoreComplete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = assistedMetroViewModel<FolderViewModel, FolderViewModel.Factory> {
        create(bookshelfId, path, restorePath, showSearch)
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val downloadTasks by viewModel.downloadTasksFlow.collectAsStateWithLifecycle()
    val downloadUsageBytes by viewModel.downloadUsageBytesFlow.collectAsStateWithLifecycle()
    val isDownloadSheetBusy by viewModel.isDownloadSheetBusyFlow.collectAsStateWithLifecycle()
    val state = rememberFolderScreenState(
        bookshelfId = bookshelfId,
        path = path,
        restorePath = restorePath,
        showSearch = showSearch,
    )
    var showClearFolderCacheDialog by remember { mutableStateOf(false) }
    var showDownloadFolderDialog by remember { mutableStateOf(false) }
    var showDownloadManagerSheet by remember { mutableStateOf(false) }
    FolderScreen(
        uiState = uiState,
        lazyPagingItems = state.lazyPagingItems,
        lazyGridState = state.lazyGridState,
        snackbarHostState = state.snackbarHostState,
        onBackClick = onBackClick,
        onSearchClick = onSearchClick,
        onFileClick = onFileClick,
        onFileInfoClick = onFileInfoClick,
        onSortClick = viewModel::onSortClick,
        onSortScopeClick = viewModel::onSortScopeClick,
        onSettingsClick = onSettingsClick,
        onGridSizeClick = viewModel::onGridSizeClick,
        onHiddenFilesChange = viewModel::onHiddenFilesChange,
        onFileListDisplayChange = viewModel::onFileListDisplayChange,
        onDownloadFolderClick = { showDownloadFolderDialog = true },
        onManageDownloadsClick = { showDownloadManagerSheet = true },
        onDownloadedOnlyToggle = viewModel::onDownloadedOnlyToggle,
        onClearImageCacheClick = { showClearFolderCacheDialog = true },
        onRefresh = state::onRefresh,
        modifier = modifier.testTag("FolderScreenRoot"),
    )

    if (showClearFolderCacheDialog) {
        ClearFolderImageCacheDialog(
            onDismissRequest = { showClearFolderCacheDialog = false },
            onConfirmClick = { includeSubfolders ->
                showClearFolderCacheDialog = false
                viewModel.onClearImageCacheConfirm(includeSubfolders)
            },
        )
    }

    if (showDownloadFolderDialog) {
        DownloadFolderDialog(
            onDismissRequest = { showDownloadFolderDialog = false },
            onConfirmClick = { includeSubfolders ->
                showDownloadFolderDialog = false
                viewModel.onDownloadFolderConfirm(includeSubfolders)
            },
        )
    }

    if (showDownloadManagerSheet) {
        DownloadManagerSheet(
            tasks = downloadTasks,
            usageBytes = downloadUsageBytes,
            isBusy = isDownloadSheetBusy,
            onDismissRequest = { showDownloadManagerSheet = false },
            onOpenBookClick = { task ->
                showDownloadManagerSheet = false
                val target: File = if (task.isFolder) {
                    BookFolder(
                        bookshelfId = task.bookshelfId,
                        name = task.fileName,
                        parent = task.parentPath,
                        path = task.filePath,
                        size = task.totalBytes,
                        lastModifier = task.lastModified,
                        isHidden = false,
                        totalPageCount = task.totalPageCount,
                        lastPageRead = task.lastPageRead,
                        lastReadTime = task.lastReadTime,
                    )
                } else {
                    BookFile(
                        bookshelfId = task.bookshelfId,
                        name = task.fileName,
                        parent = task.parentPath,
                        path = task.filePath,
                        size = task.totalBytes,
                        lastModifier = task.lastModified,
                        isHidden = false,
                        totalPageCount = task.totalPageCount,
                        lastPageRead = task.lastPageRead,
                        lastReadTime = task.lastReadTime,
                    )
                }
                onFileClick(target)
            },
            onCancelTaskClick = viewModel::onCancelDownloadClick,
            onCancelAllClick = viewModel::onCancelAllDownloadsClick,
            onRetryTaskClick = viewModel::onRetryDownloadClick,
            onDeleteTaskClick = viewModel::onDeleteDownloadClick,
            onDeleteCompletedClick = viewModel::onDeleteCompletedDownloadsClick,
            onClearAllClick = viewModel::onClearAllDownloadsClick,
        )
    }

    EventEffect(state.events) {
        when (it) {
            FolderScreenEvent.Restore -> onRestoreComplete()
        }
    }
    EventEffect(viewModel.events) {
        when (it) {
            FolderScreenUiEvent.Reload -> {
                state.onRefresh()
            }

            is FolderScreenUiEvent.ClearImageCacheResult -> {
                val message = getString(
                    if (it.isSuccess) {
                        FeatureCommonResString.msg_clear_image_cache_completed
                    } else {
                        FeatureCommonResString.msg_clear_image_cache_failed
                    },
                )
                state.snackbarHostState.showSnackbar(message)
            }

            is FolderScreenUiEvent.DownloadEnqueued -> {
                val message = if (it.count > 0) {
                    getString(FeatureCommonResString.msg_download_enqueued, it.count)
                } else {
                    getString(FeatureCommonResString.msg_download_already_completed)
                }
                state.snackbarHostState.showSnackbar(message)
            }

            FolderScreenUiEvent.DownloadFailed -> {
                state.snackbarHostState.showSnackbar(
                    getString(FeatureCommonResString.msg_download_failed),
                )
            }
        }
    }
}
