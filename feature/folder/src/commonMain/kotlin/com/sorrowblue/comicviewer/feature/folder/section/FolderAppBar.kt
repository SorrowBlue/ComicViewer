/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.folder.section

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AppBarRow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sorrowblue.comicviewer.domain.model.settings.folder.FileListDisplay
import com.sorrowblue.comicviewer.domain.model.settings.folder.FolderSortScope
import com.sorrowblue.comicviewer.domain.model.settings.folder.SortType
import com.sorrowblue.comicviewer.feature.folder.component.SortTypeItem
import com.sorrowblue.comicviewer.framework.designsystem.icon.ComicIcons
import com.sorrowblue.comicviewer.framework.ui.FrameworkResString
import com.sorrowblue.comicviewer.framework.ui.adaptive.AdaptiveAppBar
import com.sorrowblue.comicviewer.framework.ui.component.file.FileListDisplayItem
import com.sorrowblue.comicviewer.framework.ui.component.file.GridSizeItem
import com.sorrowblue.comicviewer.framework.ui.component.file.HiddenFilesToggleableItem
import com.sorrowblue.comicviewer.framework.ui.material3.BackIconButton
import com.sorrowblue.comicviewer.framework.ui.material3.clickableItem
import com.sorrowblue.comicviewer.framework.ui.material3.settingsItem
import com.sorrowblue.comicviewer.framework.ui.preview.PreviewTheme
import comicviewer.feature.folder.generated.resources.Res
import comicviewer.feature.folder.generated.resources.folder_label_search
import comicviewer.framework.ui.generated.resources.action_clear_image_cache
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun FolderAppBar(
    uiState: FolderAppBarUiState,
    onBackClick: () -> Unit,
    onSearchClick: () -> Unit,
    onSortClick: (SortType) -> Unit,
    onSortScopeClick: (FolderSortScope) -> Unit,
    onSettingsClick: () -> Unit,
    onGridSizeClick: () -> Unit,
    onHiddenFilesChange: (Boolean) -> Unit,
    onFileListDisplayChange: (FileListDisplay) -> Unit,
    onClearImageCacheClick: () -> Unit,
    modifier: Modifier = Modifier,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    scrollBehavior2: TopAppBarScrollBehavior? = null,
) {
    Column(modifier = modifier) {
        AdaptiveAppBar(
            title = { Text(text = uiState.title) },
            navigationIcon = {
                BackIconButton(onClick = onBackClick)
            },
            actions = {
                AppBarRow(maxItemCount = 2, modifier = Modifier.testTag("AppBarMenu")) {
                    clickableItem(
                        onClick = onSearchClick,
                        icon = {
                            Icon(
                                ComicIcons.Search,
                                stringResource(Res.string.folder_label_search),
                            )
                        },
                        label = { stringResource(Res.string.folder_label_search) },
                        testTag = "SearchButton",
                    )
                    GridSizeItem(
                        fileListDisplay = uiState.fileListDisplay,
                        onClick = onGridSizeClick,
                    )
                    HiddenFilesToggleableItem(
                        checked = uiState.showHiddenFiles,
                        onCheckedChange = onHiddenFilesChange,
                    )
                    clickableItem(
                        onClick = onClearImageCacheClick,
                        icon = {
                            Icon(
                                ComicIcons.Delete,
                                stringResource(FrameworkResString.action_clear_image_cache),
                            )
                        },
                        label = { stringResource(FrameworkResString.action_clear_image_cache) },
                        testTag = "ClearImageCacheButton",
                    )
                    settingsItem(onClick = onSettingsClick)
                }
            },
            scrollBehavior = scrollBehavior,
        )
        AdaptiveAppBar(
            title = {
                Row(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                    SortTypeItem(
                        sortType = uiState.sortType,
                        sortScope = uiState.sortScope,
                        onSortScopeClick = {
                            onSortScopeClick(it)
                        },
                        onClick = {
                            onSortClick(it)
                        },
                    )
                    Spacer(Modifier.weight(1f))
                    FileListDisplayItem(
                        fileListDisplay = uiState.fileListDisplay,
                        onDisplayChange = onFileListDisplayChange,
                    )
                }
            },
            scrollBehavior = scrollBehavior2,
            windowInsets = WindowInsets(),
            sharedAnimation = false,
        )
    }
}

@Composable
@Preview
private fun FolderAppBarPreview() {
    PreviewTheme {
        FolderAppBar(
            uiState = FolderAppBarUiState(
                title = "Folder Name",
                sortType = SortType.Name(true),
                sortScope = FolderSortScope.FolderOnly,
            ),
            onBackClick = {},
            onSearchClick = {},
            onSortClick = {},
            onSortScopeClick = {},
            onSettingsClick = {},
            onGridSizeClick = {},
            onHiddenFilesChange = {},
            onFileListDisplayChange = {},
            onClearImageCacheClick = {},
        )
    }
}
