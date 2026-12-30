/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.framework.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import coil3.compose.AsyncImagePainter.State
import coil3.compose.SubcomposeAsyncImage
import coil3.compose.SubcomposeAsyncImageScope
import com.sorrowblue.comicviewer.framework.designsystem.theme.ComicTheme

@Composable
fun AsyncImage3(
    model: Any?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    error: @Composable (SubcomposeAsyncImageScope.(State.Error) -> Unit)? = null,
    loading:
    @Composable (SubcomposeAsyncImageScope.(State.Loading) -> Unit)? = AsyncImage3Default.loading,
    onError: ((State.Error) -> Unit)? = null,
    onSuccess: ((State.Success) -> Unit)? = null,
    filterQuality: FilterQuality = FilterQuality.None,
    alignment: Alignment = Alignment.Center,
    contentScale: ContentScale = ContentScale.Fit,
) {
    SubcomposeAsyncImage(
        model = model,
        contentDescription = contentDescription,
        contentScale = contentScale,
        filterQuality = filterQuality,
        alignment = alignment,
        error = error,
        loading = if (LocalInspectionMode.current) null else loading,
        modifier = modifier,
        onError = onError,
        onSuccess = onSuccess,
    )
}

/**
 * Default slots used by [AsyncImage3] and thumbnail image components.
 */
object AsyncImage3Default {
    /**
     * Default loading placeholder rendered as a subtle filled box.
     */
    val loading: @Composable SubcomposeAsyncImageScope.(State.Loading) -> Unit = {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ComicTheme.colorScheme.onSurfaceVariant.copy(alpha = SkeletonAlpha)),
        )
    }
}

private const val SkeletonAlpha = 0.12f
