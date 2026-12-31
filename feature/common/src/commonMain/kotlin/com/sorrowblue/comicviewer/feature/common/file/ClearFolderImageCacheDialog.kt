/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.common.file

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.sorrowblue.comicviewer.framework.ui.FrameworkResString
import com.sorrowblue.comicviewer.framework.ui.material3.ListItemRadioButton
import com.sorrowblue.comicviewer.framework.ui.preview.PreviewMultiplatform
import com.sorrowblue.comicviewer.framework.ui.preview.PreviewTheme
import comicviewer.feature.common.generated.resources.Res
import comicviewer.feature.common.generated.resources.dialog_clear_folder_image_cache_confirm
import comicviewer.feature.common.generated.resources.dialog_clear_folder_image_cache_include_subfolders
import comicviewer.feature.common.generated.resources.dialog_clear_folder_image_cache_message
import comicviewer.feature.common.generated.resources.dialog_clear_folder_image_cache_this_folder_only
import comicviewer.feature.common.generated.resources.dialog_clear_folder_image_cache_title
import comicviewer.framework.ui.generated.resources.cancel
import org.jetbrains.compose.resources.stringResource

/**
 * Confirmation dialog for clearing image caches in a folder, allowing the user to select
 * whether to include nested subfolders.
 *
 * @param onDismissRequest Callback invoked when the dialog is dismissed.
 * @param onConfirmClick Callback invoked when clearing is confirmed, receiving `true` to
 *   include subfolders or `false` to clear only the current folder.
 * @param modifier The [Modifier] to be applied to this dialog.
 */
@Composable
fun ClearFolderImageCacheDialog(
    onDismissRequest: () -> Unit,
    onConfirmClick: (includeSubfolders: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var includeSubfolders by remember { mutableStateOf(false) }
    val itemColors = ListItemDefaults.colors(containerColor = Color.Transparent)
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text(text = stringResource(Res.string.dialog_clear_folder_image_cache_title))
        },
        text = {
            Column {
                Text(text = stringResource(Res.string.dialog_clear_folder_image_cache_message))
                Spacer(modifier = Modifier.size(8.dp))
                ListItemRadioButton(
                    headlineContent = {
                        Text(
                            text = stringResource(
                                Res.string.dialog_clear_folder_image_cache_this_folder_only,
                            ),
                        )
                    },
                    selected = !includeSubfolders,
                    onCheckedChange = { includeSubfolders = false },
                    colors = itemColors,
                    modifier = Modifier.testTag("ThisFolderOnlyOption"),
                )
                ListItemRadioButton(
                    headlineContent = {
                        Text(
                            text = stringResource(
                                Res.string.dialog_clear_folder_image_cache_include_subfolders,
                            ),
                        )
                    },
                    selected = includeSubfolders,
                    onCheckedChange = { includeSubfolders = true },
                    colors = itemColors,
                    modifier = Modifier.testTag("IncludeSubfoldersOption"),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirmClick(includeSubfolders) },
                modifier = Modifier.testTag("ConfirmButton"),
            ) {
                Text(text = stringResource(Res.string.dialog_clear_folder_image_cache_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                modifier = Modifier.testTag("DismissButton"),
            ) {
                Text(text = stringResource(FrameworkResString.cancel))
            }
        },
        modifier = modifier,
    )
}

@PreviewMultiplatform
@Composable
private fun ClearFolderImageCacheDialogPreview() {
    PreviewTheme {
        Box(Modifier.fillMaxSize())
        ClearFolderImageCacheDialog(
            onDismissRequest = {},
            onConfirmClick = {},
        )
    }
}
