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
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.feature.common.FeatureCommonResString
import com.sorrowblue.comicviewer.feature.common.file.ClearFolderImageCacheDialog
import com.sorrowblue.comicviewer.framework.ui.EventEffect
import comicviewer.feature.common.generated.resources.msg_clear_image_cache_completed
import comicviewer.feature.common.generated.resources.msg_clear_image_cache_failed
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import org.jetbrains.compose.resources.getString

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
    val state = rememberFolderScreenState(
        bookshelfId = bookshelfId,
        path = path,
        restorePath = restorePath,
        showSearch = showSearch,
    )
    var showClearFolderCacheDialog by remember { mutableStateOf(false) }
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
        }
    }
}
