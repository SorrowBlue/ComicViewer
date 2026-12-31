/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book.menu

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.github.skydoves.navgraph.annotations.NavDestination
import com.github.skydoves.navgraph.annotations.NavPreview
import com.sorrowblue.comicviewer.feature.book.navigation.BookMenuNavKey
import com.sorrowblue.comicviewer.feature.book.section.PageFormat2
import com.sorrowblue.comicviewer.feature.book.section.PageScale
import com.sorrowblue.comicviewer.feature.common.FeatureCommonResString
import com.sorrowblue.comicviewer.feature.common.file.ActionButton
import com.sorrowblue.comicviewer.framework.designsystem.icon.ComicIcons
import com.sorrowblue.comicviewer.framework.ui.layout.asWindowInsets
import com.sorrowblue.comicviewer.framework.ui.material3.ExposedDropdownMenu
import com.sorrowblue.comicviewer.framework.ui.preview.PreviewTheme
import comicviewer.feature.book.generated.resources.Res
import comicviewer.feature.book.generated.resources.book_label_display_format
import comicviewer.feature.book.generated.resources.book_label_scale
import comicviewer.feature.common.generated.resources.action_clear_image_cache
import org.jetbrains.compose.resources.stringResource

@NavDestination(BookMenuNavKey::class)
@Composable
internal fun BookMenuScreen(
    uiState: BookMenuScreenUiState,
    snackbarHostState: SnackbarHostState,
    onDismissRequest: () -> Unit,
    onPageFormatChange: (PageFormat2) -> Unit,
    onPageScaleChange: (PageScale) -> Unit,
    onClearImageCacheClick: () -> Unit,
    sheetState: SheetState = rememberBottomSheetState(SheetValue.Hidden),
) {
    ModalBottomSheet(
        sheetState = sheetState,
        onDismissRequest = onDismissRequest,
        contentWindowInsets = { PaddingValues().asWindowInsets() },
    ) {
        Box {
            Column {
                ExposedDropdownMenu(
                    label = stringResource(Res.string.book_label_display_format),
                    value = stringResource(uiState.pageFormat2.label),
                    onChangeValue = onPageFormatChange,
                    menus = remember { PageFormat2.entries },
                )
                ExposedDropdownMenu(
                    label = stringResource(Res.string.book_label_scale),
                    value = stringResource(uiState.pageScale.label),
                    onChangeValue = onPageScaleChange,
                    menus = remember { PageScale.entries },
                )
                Spacer(modifier = Modifier.size(16.dp))
                ActionButton(
                    onClick = onClearImageCacheClick,
                    icon = ComicIcons.Delete,
                    text = {
                        Text(text = stringResource(FeatureCommonResString.action_clear_image_cache))
                    },
                    enabled = !uiState.isClearingImageCache,
                    loading = uiState.isClearingImageCache,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("ClearImageCacheButton"),
                )
                Spacer(modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.navigationBarsPadding())
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding(),
            )
        }
    }
}

@NavPreview(BookMenuNavKey::class, primary = true)
@Preview
@Composable
private fun BookMenuScreenPreview() = PreviewTheme {
    Box(modifier = Modifier.fillMaxSize()) {
        BookMenuScreen(
            sheetState = rememberBottomSheetState(SheetValue.Expanded),
            uiState = BookMenuScreenUiState(
                pageFormat2 = PageFormat2.Default,
                pageScale = PageScale.FillWidth,
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onDismissRequest = {},
            onPageFormatChange = {},
            onPageScaleChange = {},
            onClearImageCacheClick = {},
        )
    }
}
