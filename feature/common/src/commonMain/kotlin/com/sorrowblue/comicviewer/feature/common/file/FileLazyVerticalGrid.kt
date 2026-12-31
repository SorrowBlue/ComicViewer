/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.common.file

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import androidx.window.core.layout.WindowSizeClass
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.settings.folder.FileListDisplay
import com.sorrowblue.comicviewer.domain.model.settings.folder.FolderDisplaySettingsDefaults
import com.sorrowblue.comicviewer.domain.model.settings.folder.GridColumnSize
import com.sorrowblue.comicviewer.domain.model.settings.folder.ImageFilterQuality
import com.sorrowblue.comicviewer.domain.model.settings.folder.ImageScale
import com.sorrowblue.comicviewer.framework.designsystem.theme.ComicTheme
import com.sorrowblue.comicviewer.framework.ui.adaptive.currentNavigationSuiteType
import com.sorrowblue.comicviewer.framework.ui.adaptive.isNavigationBar
import com.sorrowblue.comicviewer.framework.ui.layout.blink
import com.sorrowblue.comicviewer.framework.ui.paging.LazyPagingColumn
import com.sorrowblue.comicviewer.framework.ui.preview.PreviewMultiplatform
import com.sorrowblue.comicviewer.framework.ui.preview.PreviewTheme
import com.sorrowblue.comicviewer.framework.ui.preview.fake.fakeBookFile
import com.sorrowblue.comicviewer.framework.ui.preview.fake.flowData
import kotlinx.serialization.Serializable

@Serializable
data class FileLazyVerticalGridUiState(
    val fileListDisplay: FileListDisplay = FolderDisplaySettingsDefaults.fileListDisplay,
    val columnSize: GridColumnSize = FolderDisplaySettingsDefaults.gridColumnSize,
    val showThumbnails: Boolean = FolderDisplaySettingsDefaults.SavedThumbnail,
    val fontSize: Int = FolderDisplaySettingsDefaults.FontSize,
    val imageScale: ImageScale = FolderDisplaySettingsDefaults.imageScale,
    val imageFilterQuality: ImageFilterQuality = FolderDisplaySettingsDefaults.imageFilterQuality,
)

@Composable
fun rememberLazyPagingColumnType(
    fileListDisplay: FileListDisplay,
    gridColumnSize: GridColumnSize,
): LazyPagingColumn {
    val adaptiveInfo = currentWindowAdaptiveInfoV2()
    val windowSizeClass = adaptiveInfo.windowSizeClass
    val navigationSuiteType = currentNavigationSuiteType()
    return remember(fileListDisplay, gridColumnSize, windowSizeClass, navigationSuiteType) {
        when (fileListDisplay) {
            FileListDisplay.List if navigationSuiteType.isNavigationBar -> LazyPagingColumn.List

            FileListDisplay.List -> LazyPagingColumn.ListMedium

            FileListDisplay.Grid if windowSizeClass.isWidthAtLeastBreakpoint(
                WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND,
            ) -> when (gridColumnSize) {
                Medium -> LazyPagingColumn.Grid(160)
                Large -> LazyPagingColumn.Grid(200)
            }

            FileListDisplay.Grid -> when (gridColumnSize) {
                Medium -> LazyPagingColumn.FixedGrid(3)
                Large -> LazyPagingColumn.FixedGrid(2)
            }
        }
    }
}

@Composable
fun <T : File> FileLazyVerticalGrid(
    uiState: FileLazyVerticalGridUiState,
    lazyPagingItems: LazyPagingItems<T>,
    onItemClick: (T) -> Unit,
    onItemInfoClick: (T) -> Unit,
    modifier: Modifier = Modifier,
    emphasisPath: String = "",
    state: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(),
    type: LazyPagingColumn = rememberLazyPagingColumnType(
        fileListDisplay = uiState.fileListDisplay,
        gridColumnSize = uiState.columnSize,
    ),
    cacheWindow: LazyLayoutCacheWindow = type.cacheWindow,
) {
    val contentScale = remember(uiState.imageScale) {
        when (uiState.imageScale) {
            Crop -> ContentScale.Crop
            Fit -> ContentScale.Fit
        }
    }
    val filterQuality = remember(uiState.imageFilterQuality) {
        when (uiState.imageFilterQuality) {
            None -> FilterQuality.None
            Low -> FilterQuality.Low
            Medium -> FilterQuality.Medium
            High -> FilterQuality.High
        }
    }
    LazyPagingColumn(
        state = state,
        cacheWindow = cacheWindow,
        lazyPagingItems = lazyPagingItems,
        contentPadding = contentPadding,
        type = type,
        key = lazyPagingItems.itemKey { "${it.bookshelfId.value}:${it.path}" },
        modifier = modifier,
    ) { _, item ->
        when (type) {
            LazyPagingColumn.List -> {
                ListFile(
                    file = item,
                    onInfoClick = { onItemInfoClick(item) },
                    showThumbnail = uiState.showThumbnails,
                    fontSize = uiState.fontSize,
                    contentScale = contentScale,
                    filterQuality = filterQuality,
                    modifier = if (item.path == emphasisPath) {
                        Modifier.blink(ComicTheme.colorScheme.secondary, 0.0f..0.3f)
                    } else {
                        Modifier
                    }.animateItem().clickable { onItemClick(item) }.testTag("FileListItem"),
                )
            }

            LazyPagingColumn.ListMedium -> {
                ListFileCard(
                    file = item,
                    onClick = { onItemClick(item) },
                    onInfoClick = { onItemInfoClick(item) },
                    showThumbnail = uiState.showThumbnails,
                    fontSize = uiState.fontSize,
                    contentScale = contentScale,
                    filterQuality = filterQuality,
                    modifier = if (item.path == emphasisPath) {
                        Modifier.blink(ComicTheme.colorScheme.secondary, 0.0f..0.3f)
                    } else {
                        Modifier
                    }.animateItem().testTag("FileListItem"),
                )
            }

            is LazyPagingColumn.Grid, is LazyPagingColumn.FixedGrid -> GridFile(
                file = item,
                onClick = { onItemClick(item) },
                onInfoClick = { onItemInfoClick(item) },
                showThumbnail = uiState.showThumbnails,
                fontSize = uiState.fontSize,
                contentScale = contentScale,
                filterQuality = filterQuality,
                modifier = if (item.path == emphasisPath) {
                    Modifier.blink(ComicTheme.colorScheme.secondary, 0.0f..0.3f)
                } else {
                    Modifier
                }.animateItem().testTag("FileListItem"),
            )
        }
    }
}

@PreviewMultiplatform
@Composable
private fun FileLazyVerticalGridPreview() {
    PreviewTheme {
        val lazyPagingItems =
            PagingData.flowData { fakeBookFile(bookshelfId = it, index = it) }.collectAsLazyPagingItems()
        FileLazyVerticalGrid(
            uiState = FileLazyVerticalGridUiState(),
            lazyPagingItems = lazyPagingItems,
            onItemClick = {},
            onItemInfoClick = {},
        )
    }
}
