/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.folder

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.tooling.preview.Preview
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.github.skydoves.navgraph.annotations.NavDestination
import com.github.skydoves.navgraph.annotations.NavEdge
import com.github.skydoves.navgraph.annotations.NavPreview
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.settings.folder.FileListDisplay
import com.sorrowblue.comicviewer.domain.model.settings.folder.FolderSortScope
import com.sorrowblue.comicviewer.domain.model.settings.folder.SortType
import com.sorrowblue.comicviewer.feature.book.nav.BookNavKey
import com.sorrowblue.comicviewer.feature.file.nav.FileInfoNavKey
import com.sorrowblue.comicviewer.feature.folder.nav.FolderNavKey
import com.sorrowblue.comicviewer.feature.folder.section.FolderAppBar
import com.sorrowblue.comicviewer.feature.folder.section.FolderAppBarUiState
import com.sorrowblue.comicviewer.feature.folder.section.FolderList
import com.sorrowblue.comicviewer.feature.folder.section.FolderListUiState
import com.sorrowblue.comicviewer.feature.search.nav.SearchNavKey
import com.sorrowblue.comicviewer.feature.settings.nav.SettingsNavKey
import com.sorrowblue.comicviewer.framework.ui.preview.PreviewTheme
import com.sorrowblue.comicviewer.framework.ui.preview.fake.fakeBookFile
import com.sorrowblue.comicviewer.framework.ui.preview.fake.flowData

@NavEdge(BookNavKey::class)
@NavEdge(SettingsNavKey::class)
@NavEdge(FolderNavKey::class)
@NavEdge(SearchNavKey::class)
@NavEdge(FileInfoNavKey::class)
@NavDestination(FolderNavKey::class)
@Composable
internal fun FolderScreen(
    uiState: FolderScreenUiState,
    lazyPagingItems: LazyPagingItems<File>,
    lazyGridState: LazyGridState,
    onBackClick: () -> Unit,
    onSearchClick: () -> Unit,
    onFileClick: (File) -> Unit,
    onFileInfoClick: (File) -> Unit,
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
    onRefresh: () -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val scrollBehavior2 = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        topBar = {
            FolderAppBar(
                uiState = uiState.folderAppBarUiState,
                onBackClick = onBackClick,
                onSearchClick = onSearchClick,
                onSortClick = onSortClick,
                onSortScopeClick = onSortScopeClick,
                onSettingsClick = onSettingsClick,
                onGridSizeClick = onGridSizeClick,
                onHiddenFilesChange = onHiddenFilesChange,
                onFileListDisplayChange = onFileListDisplayChange,
                onDownloadFolderClick = onDownloadFolderClick,
                onManageDownloadsClick = onManageDownloadsClick,
                onDownloadedOnlyToggle = onDownloadedOnlyToggle,
                onClearImageCacheClick = onClearImageCacheClick,
                scrollBehavior = scrollBehavior,
                scrollBehavior2 = scrollBehavior2,
            )
        },
        snackbarHost = {
            SnackbarHost(snackbarHostState)
        },
        modifier = modifier
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .nestedScroll(scrollBehavior2.nestedScrollConnection),
    ) { contentPadding ->
        FolderList(
            uiState = uiState.folderListUiState,
            lazyPagingItems = lazyPagingItems,
            lazyGridState = lazyGridState,
            contentPadding = contentPadding,
            onRefresh = onRefresh,
            onFileClick = onFileClick,
            onFileInfoClick = onFileInfoClick,
        )
    }
}

@NavPreview(FolderNavKey::class, primary = true)
@Preview
@Composable
private fun FolderScreenPreview() = PreviewTheme {
    FolderScreen(
        uiState = FolderScreenUiState(
            folderAppBarUiState = FolderAppBarUiState(
                title = "Folder Name",
                sortScope = FolderSortScope.Global,
            ),
            folderListUiState = FolderListUiState(),
        ),
        lazyPagingItems = PagingData.flowData<File> { fakeBookFile() }.collectAsLazyPagingItems(),
        lazyGridState = rememberLazyGridState(),
        onBackClick = {},
        onSearchClick = {},
        onFileClick = {},
        onFileInfoClick = {},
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
        onRefresh = {},
        snackbarHostState = SnackbarHostState(),
    )
}
