/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.common.file

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.sorrowblue.comicviewer.framework.designsystem.theme.ComicTheme
import com.sorrowblue.comicviewer.framework.ui.preview.PreviewTheme

@Composable
fun FileInfoDataText(
    overlineContent: @Composable () -> Unit,
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        ProvideTextStyle(ComicTheme.typography.labelSmall) {
            overlineContent()
        }
        ProvideTextStyle(ComicTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)) {
            headlineContent()
        }
    }
}

@Preview
@Composable
private fun FileInfoDataTextPreview() {
    PreviewTheme {
        FileInfoDataText(
            overlineContent = { Text("Overline") },
            headlineContent = { Text("Headline") },
        )
    }
}
