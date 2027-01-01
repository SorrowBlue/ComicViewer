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
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AppBarRow
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sorrowblue.comicviewer.domain.model.settings.folder.FileListDisplay
import com.sorrowblue.comicviewer.domain.model.settings.folder.FolderSortScope
import com.sorrowblue.comicviewer.domain.model.settings.folder.SortType
import com.sorrowblue.comicviewer.feature.common.FeatureCommonResString
import com.sorrowblue.comicviewer.feature.common.file.FileListDisplayItem
import com.sorrowblue.comicviewer.feature.common.file.gridSizeItem
import com.sorrowblue.comicviewer.feature.common.file.hiddenFilesToggleableItem
import com.sorrowblue.comicviewer.feature.folder.component.SortTypeItem
import com.sorrowblue.comicviewer.framework.designsystem.icon.ComicIcons
import com.sorrowblue.comicviewer.framework.ui.adaptive.AdaptiveAppBar
import com.sorrowblue.comicviewer.framework.ui.material3.BackIconButton
import com.sorrowblue.comicviewer.framework.ui.material3.clickableItem
import com.sorrowblue.comicviewer.framework.ui.material3.settingsItem
import com.sorrowblue.comicviewer.framework.ui.preview.PreviewTheme
import comicviewer.feature.common.generated.resources.action_clear_image_cache
import comicviewer.feature.common.generated.resources.action_download_folder
import comicviewer.feature.common.generated.resources.action_manage_downloads
import comicviewer.feature.common.generated.resources.filter_downloaded_only
import comicviewer.feature.folder.generated.resources.Res
import comicviewer.feature.folder.generated.resources.folder_label_search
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
    onDownloadFolderClick: () -> Unit,
    onManageDownloadsClick: () -> Unit,
    onDownloadedOnlyToggle: () -> Unit,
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
                IconButton(
                    onClick = onManageDownloadsClick,
                    modifier = Modifier.testTag("ManageDownloadsButton"),
                ) {
                    BadgedBox(
                        badge = {
                            if (uiState.activeDownloadCount > 0) {
                                Badge {
                                    Text(text = uiState.activeDownloadCount.toString())
                                }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = ComicIcons.Download,
                            contentDescription = stringResource(
                                FeatureCommonResString.action_manage_downloads,
                            ),
                        )
                    }
                }
                AppBarRow(maxItemCount = 1, modifier = Modifier.testTag("AppBarMenu")) {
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
                    gridSizeItem(
                        fileListDisplay = uiState.fileListDisplay,
                        onClick = onGridSizeClick,
                    )
                    hiddenFilesToggleableItem(
                        checked = uiState.showHiddenFiles,
                        onCheckedChange = onHiddenFilesChange,
                    )
                    if (uiState.canDownloadFolder) {
                        clickableItem(
                            onClick = onDownloadFolderClick,
                            icon = {
                                Icon(
                                    ComicIcons.Download,
                                    stringResource(FeatureCommonResString.action_download_folder),
                                )
                            },
                            label = {
                                stringResource(FeatureCommonResString.action_download_folder)
                            },
                            testTag = "DownloadFolderButton",
                        )
                    }
                    clickableItem(
                        onClick = onClearImageCacheClick,
                        icon = {
                            Icon(
                                ComicIcons.Delete,
                                stringResource(FeatureCommonResString.action_clear_image_cache),
                            )
                        },
                        label = { stringResource(FeatureCommonResString.action_clear_image_cache) },
                        testTag = "ClearImageCacheButton",
                    )
                    settingsItem(onClick = onSettingsClick)
                }
            },
            scrollBehavior = scrollBehavior,
        )
        AdaptiveAppBar(
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    SortTypeItem(
                        sortType = uiState.sortType,
                        sortScope = uiState.sortScope,
                        onSortScopeClick = onSortScopeClick,
                        onClick = onSortClick,
                    )
                    if (uiState.canDownloadFolder) {
                        Spacer(Modifier.size(8.dp))
                        FilterChip(
                            selected = uiState.downloadedOnly,
                            onClick = onDownloadedOnlyToggle,
                            label = {
                                Text(
                                    stringResource(FeatureCommonResString.filter_downloaded_only),
                                )
                            },
                            leadingIcon = if (uiState.downloadedOnly) {
                                {
                                    Icon(
                                        imageVector = ComicIcons.Check,
                                        contentDescription = null,
                                    )
                                }
                            } else {
                                null
                            },
                            modifier = Modifier.testTag("DownloadedOnlyFilterChip"),
                        )
                    }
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
                canDownloadFolder = true,
            ),
            onBackClick = {},
            onSearchClick = {},
            onSortClick = {},
            onSortScopeClick = {},
            onSettingsClick = {},
            onGridSizeClick = {},
            onHiddenFilesChange = {},
            onFileListDisplayChange = {},
            onDownloadFolderClick = {},
            onManageDownloadsClick = {},
            onDownloadedOnlyToggle = {},
            onClearImageCacheClick = {},
        )
    }
}
