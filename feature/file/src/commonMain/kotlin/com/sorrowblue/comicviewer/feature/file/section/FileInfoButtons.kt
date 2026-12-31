/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.file.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.sorrowblue.comicviewer.feature.common.FeatureCommonResString
import com.sorrowblue.comicviewer.feature.common.file.ActionButton
import com.sorrowblue.comicviewer.framework.designsystem.icon.ComicIcons
import comicviewer.feature.common.generated.resources.action_clear_image_cache
import comicviewer.feature.file.generated.resources.Res
import comicviewer.feature.file.generated.resources.file_info_label_add_collection
import comicviewer.feature.file.generated.resources.file_info_label_add_read_later
import comicviewer.feature.file.generated.resources.file_info_label_open_folder
import comicviewer.feature.file.generated.resources.file_info_label_remove_read_later
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun FileInfoButtons(
    uiState: FileInfoButtonsUiState,
    onReadLaterClick: () -> Unit,
    onCollectionClick: () -> Unit,
    onOpenFolderClick: () -> Unit,
    onClearImageCacheClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        ActionButton(
            modifier = Modifier.testTag("ReadLaterButton").fillMaxWidth(),
            onClick = onReadLaterClick,
            icon = ComicIcons.WatchLater,
            text = {
                if (uiState.readLaterChecked) {
                    Text(text = stringResource(Res.string.file_info_label_remove_read_later))
                } else {
                    Text(text = stringResource(Res.string.file_info_label_add_read_later))
                }
            },
            enabled = !uiState.readLaterLoading,
            loading = uiState.readLaterLoading,
        )
        ActionButton(
            modifier = Modifier.testTag("AddCollectionButton").fillMaxWidth(),
            onClick = onCollectionClick,
            icon = ComicIcons.Favorite,
            text = {
                Text(text = stringResource(Res.string.file_info_label_add_collection))
            },
        )
        if (uiState.isOpenFolderEnabled) {
            ActionButton(
                modifier = Modifier.testTag("OpenFolderButton").fillMaxWidth(),
                onClick = onOpenFolderClick,
                icon = ComicIcons.FolderOpen,
                text = {
                    Text(text = stringResource(Res.string.file_info_label_open_folder))
                },
            )
        }
        ActionButton(
            modifier = Modifier.testTag("ClearImageCacheButton").fillMaxWidth(),
            onClick = onClearImageCacheClick,
            icon = ComicIcons.Delete,
            text = {
                Text(text = stringResource(FeatureCommonResString.action_clear_image_cache))
            },
            enabled = !uiState.clearImageCacheLoading,
            loading = uiState.clearImageCacheLoading,
        )
    }
}
