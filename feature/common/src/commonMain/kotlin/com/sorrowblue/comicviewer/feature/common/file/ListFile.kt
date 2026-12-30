/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.common.file

import androidx.compose.animation.SharedTransitionScope.ResizeMode.Companion.scaleToBounds
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.file.FileThumbnail
import com.sorrowblue.comicviewer.framework.designsystem.icon.ComicIcons
import com.sorrowblue.comicviewer.framework.designsystem.theme.ComicTheme
import com.sorrowblue.comicviewer.framework.designsystem.theme.imageBackground
import com.sorrowblue.comicviewer.framework.ui.animation.LocalSharedTransitionScope
import com.sorrowblue.comicviewer.framework.ui.animation.materialFadeThroughIn
import com.sorrowblue.comicviewer.framework.ui.animation.materialFadeThroughOut
import com.sorrowblue.comicviewer.framework.ui.preview.PreviewMultiplatform
import com.sorrowblue.comicviewer.framework.ui.preview.PreviewTheme
import com.sorrowblue.comicviewer.framework.ui.preview.fake.fakeBookFile
import comicviewer.feature.common.generated.resources.Res
import comicviewer.feature.common.generated.resources.download_sheet_badge_downloaded
import comicviewer.feature.common.generated.resources.file_desc_open_file_info
import org.jetbrains.compose.resources.stringResource

/**
 * Displays file information as a list item.
 *
 * @param file The file to display.
 * @param onInfoClick Callback invoked when the info button is clicked.
 * @param showThumbnail Whether to display the thumbnail.
 * @param fontSize Font size for the file name text.
 * @param contentScale Content scale for the thumbnail image.
 * @param filterQuality Filter quality for the thumbnail image.
 * @param modifier Modifier to be applied to the layout.
 * @param colors Colors for the list item.
 */
@Composable
fun ListFile(
    file: File,
    onInfoClick: () -> Unit,
    showThumbnail: Boolean,
    fontSize: Int,
    contentScale: ContentScale,
    filterQuality: FilterQuality,
    modifier: Modifier = Modifier,
    colors: ListItemColors = ListItemDefaults.colors(),
    isDownloaded: Boolean = false,
) {
    with(LocalSharedTransitionScope.current) {
        ListItem(
            leadingContent = {
                val boundsTransform = ComicTheme.motionScheme.slowSpatialSpec<Rect>()
                if (showThumbnail) {
                    Box {
                        FileThumbnailAsyncImage(
                            fileThumbnail = FileThumbnail.from(file),
                            contentScale = contentScale,
                            filterQuality = filterQuality,
                            modifier = Modifier
                                .sharedBounds(
                                    rememberSharedContentState("${file.bookshelfId}:${file.path}"),
                                    LocalNavAnimatedContentScope.current,
                                    enter = materialFadeThroughIn(),
                                    exit = materialFadeThroughOut(),
                                    boundsTransform = { _, _ -> boundsTransform },
                                    resizeMode = scaleToBounds(contentScale, Alignment.Center),
                                ).size(80.dp)
                                .clip(CardDefaults.shape)
                                .background(
                                    ComicTheme.colorScheme.imageBackground(
                                        ListItemDefaults.containerColor,
                                    ),
                                ),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .sharedBounds(
                                rememberSharedContentState("${file.bookshelfId}:${file.path}"),
                                LocalNavAnimatedContentScope.current,
                                enter = materialFadeThroughIn(),
                                exit = materialFadeThroughOut(),
                                boundsTransform = { _, _ -> boundsTransform },
                                resizeMode = scaleToBounds(contentScale, Alignment.Center),
                            ).size(80.dp)
                            .clip(CardDefaults.shape)
                            .background(ComicTheme.colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (file is Book) {
                            Icon(imageVector = ComicIcons.Book, contentDescription = null)
                        } else {
                            Icon(imageVector = ComicIcons.Folder, contentDescription = null)
                        }
                    }
                }
            },
            supportingContent = {
                if (file is Book && 0 < file.lastPageRead) {
                    BookProgressIndicator(book = file, visible = true)
                }
            },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isDownloaded) {
                        Icon(
                            imageVector = ComicIcons.Download,
                            contentDescription = stringResource(
                                Res.string.download_sheet_badge_downloaded,
                            ),
                            tint = ComicTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = onInfoClick,
                        modifier = Modifier.testTag("FileListItemMenu"),
                    ) {
                        Icon(
                            imageVector = ComicIcons.MoreVert,
                            contentDescription = stringResource(
                                Res.string.file_desc_open_file_info,
                            ),
                        )
                    }
                }
            },
            colors = colors,
            modifier = modifier,
        ) {
            Text(text = file.name, fontSize = fontSize.sp)
        }
    }
}

/**
 * Displays file information inside a card.
 *
 * @param file The file to display.
 * @param onClick Callback invoked when the card is clicked.
 * @param onInfoClick Callback invoked when the info button is clicked.
 * @param showThumbnail Whether to display the thumbnail.
 * @param fontSize Font size for the file name text.
 * @param contentScale Content scale for the thumbnail image.
 * @param filterQuality Filter quality for the thumbnail image.
 * @param modifier Modifier to be applied to the layout.
 */
@Composable
fun ListFileCard(
    file: File,
    onClick: () -> Unit,
    onInfoClick: () -> Unit,
    showThumbnail: Boolean,
    fontSize: Int,
    contentScale: ContentScale,
    filterQuality: FilterQuality,
    modifier: Modifier = Modifier,
    isDownloaded: Boolean = false,
) {
    Card(onClick = onClick, colors = CardDefaults.cardColors(), modifier = modifier) {
        ListFile(
            file = file,
            onInfoClick = onInfoClick,
            showThumbnail = showThumbnail,
            fontSize = fontSize,
            contentScale = contentScale,
            filterQuality = filterQuality,
            isDownloaded = isDownloaded,
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}

@PreviewMultiplatform
@Composable
private fun ListFilePreview() {
    PreviewTheme {
        Surface {
            ListFile(
                file = fakeBookFile(),
                onInfoClick = {},
                showThumbnail = true,
                fontSize = 14,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Low,
            )
        }
    }
}
