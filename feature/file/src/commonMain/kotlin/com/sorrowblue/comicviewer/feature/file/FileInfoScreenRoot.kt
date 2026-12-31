/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.file

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.file.Folder
import com.sorrowblue.comicviewer.feature.common.FeatureCommonResString
import com.sorrowblue.comicviewer.feature.common.file.ClearFolderImageCacheDialog
import com.sorrowblue.comicviewer.feature.file.wrapper.FileInfoWrapper
import com.sorrowblue.comicviewer.framework.ui.EventEffect
import comicviewer.feature.common.generated.resources.msg_clear_image_cache_completed
import comicviewer.feature.common.generated.resources.msg_clear_image_cache_failed
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import org.jetbrains.compose.resources.getString

@Composable
fun FileInfoScreenRoot(
    fileKey: File.Key,
    isOpenFolderEnabled: Boolean,
    onBackClick: () -> Unit,
    onCollectionClick: (File) -> Unit,
    onOpenFolderClick: (File) -> Unit,
    modifier: Modifier = Modifier,
) {
    FileInfoWrapper(
        fileKey = fileKey,
        isOpenFolderEnabled = isOpenFolderEnabled,
    ) { file ->
        val viewModel =
            assistedMetroViewModel<FileInfoViewModel, FileInfoViewModel.Factory>(
                key = "${file.key()}:${file::class}:$isOpenFolderEnabled",
            ) {
                create(
                    file,
                    isOpenFolderEnabled,
                )
            }
        SideEffect(viewModel, file) {
            viewModel.onFileChange(file)
        }
        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
        val lazyPagingItems = viewModel.pagingFlow?.collectAsLazyPagingItems()
        val snackbarHostState = remember { SnackbarHostState() }
        var showClearFolderCacheDialog by remember { mutableStateOf(false) }

        FileInfoScreen(
            uiState = uiState,
            lazyPagingItems = lazyPagingItems,
            snackbarHostState = snackbarHostState,
            onBackClick = onBackClick,
            onReadLaterClick = viewModel::updateReadLater,
            onCollectionClick = { onCollectionClick(uiState.file) },
            onOpenFolderClick = {
                onOpenFolderClick(uiState.file)
            },
            onClearImageCacheClick = {
                if (uiState.file is Folder) {
                    showClearFolderCacheDialog = true
                } else {
                    viewModel.clearBookImageCache()
                }
            },
            modifier = modifier.testTag("FileInfoScreenRoot"),
        )

        if (showClearFolderCacheDialog) {
            ClearFolderImageCacheDialog(
                onDismissRequest = { showClearFolderCacheDialog = false },
                onConfirmClick = { includeSubfolders ->
                    showClearFolderCacheDialog = false
                    viewModel.clearFolderImageCache(includeSubfolders)
                },
            )
        }

        EventEffect(viewModel.events) { event ->
            when (event) {
                is FileInfoEvent.ClearImageCacheResult -> {
                    val message = getString(
                        if (event.isSuccess) {
                            FeatureCommonResString.msg_clear_image_cache_completed
                        } else {
                            FeatureCommonResString.msg_clear_image_cache_failed
                        },
                    )
                    snackbarHostState.showSnackbar(message)
                }
            }
        }
    }
}
