/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.bookshelf.component

import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.sorrowblue.comicviewer.feature.common.FeatureCommonResString
import com.sorrowblue.comicviewer.framework.designsystem.icon.ComicIcons
import com.sorrowblue.comicviewer.framework.ui.adaptive.AdaptiveAppBar
import com.sorrowblue.comicviewer.framework.ui.material3.SettingsIconButton
import comicviewer.feature.bookshelf.generated.resources.Res
import comicviewer.feature.bookshelf.generated.resources.bookshelf_label_bookshelf
import comicviewer.feature.common.generated.resources.action_manage_downloads
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun BookshelfAppBar(
    activeDownloadCount: Int,
    onManageDownloadsClick: () -> Unit,
    onSettingsClick: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior?,
    modifier: Modifier = Modifier,
) {
    AdaptiveAppBar(
        title = {
            Text(text = stringResource(Res.string.bookshelf_label_bookshelf))
        },
        actions = {
            IconButton(
                onClick = onManageDownloadsClick,
                modifier = Modifier.testTag("ManageDownloadsButton"),
            ) {
                BadgedBox(
                    badge = {
                        if (activeDownloadCount > 0) {
                            Badge {
                                Text(text = activeDownloadCount.toString())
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
            SettingsIconButton(onClick = onSettingsClick)
        },
        scrollBehavior = scrollBehavior,
        modifier = modifier,
    )
}
