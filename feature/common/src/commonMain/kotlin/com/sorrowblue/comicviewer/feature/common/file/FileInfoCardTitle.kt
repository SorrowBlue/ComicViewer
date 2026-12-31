/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.common.file

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.sorrowblue.comicviewer.framework.designsystem.icon.ComicIcons
import com.sorrowblue.comicviewer.framework.designsystem.icon.composeicons.FileInfo
import com.sorrowblue.comicviewer.framework.designsystem.theme.ComicTheme
import com.sorrowblue.comicviewer.framework.ui.preview.PreviewTheme

@Composable
fun FileInfoCardTitle(
    icon: ImageVector,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        Icon(
            icon,
            null,
            tint = ComicTheme.colorScheme.primary,
            modifier = Modifier.size(ButtonDefaults.MediumIconSize),
        )
        Spacer(modifier = Modifier.size(ButtonDefaults.IconSpacing))
        ProvideTextStyle(
            ComicTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                color = ComicTheme.colorScheme.primary,
            ),
        ) {
            title()
        }
    }
}

@Preview
@Composable
private fun FileInfoCardTilePreview() {
    PreviewTheme {
        FileInfoCardTitle(
            icon = ComicIcons.FileInfo,
            title = { Text("File Info Card Title") },
        )
    }
}
