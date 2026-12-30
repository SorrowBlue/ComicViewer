/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.compose.rememberConstraintsSizeResolver
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.transformations
import coil3.size.Dimension
import coil3.size.Size
import coil3.size.SizeResolver
import coil3.size.pxOrElse
import com.sorrowblue.comicviewer.domain.model.book.BookPageImage
import com.sorrowblue.comicviewer.domain.model.book.PageAspectRatio
import com.sorrowblue.comicviewer.domain.model.book.SplitPart
import com.sorrowblue.comicviewer.feature.book.image.MAX_PAGE_DECODE_DIMENSION_PX
import com.sorrowblue.comicviewer.feature.book.image.SplitPageTransformation
import com.sorrowblue.comicviewer.feature.book.image.WhiteTrimTransformation

/**
 * Renders a single comic page (or half of a split page) backed by Coil using a pure immutable
 * [BookPageImage] value reference.
 *
 * @param pageImage Pure immutable value object identifying the target book page.
 * @param modifier Layout modifier applied to the page container.
 * @param splitPart Optional horizontal half to crop when rendering split landscape spreads.
 * @param cutWhitespace Whether to trim surrounding pure-white margins.
 * @param isPendingSplitCheck Whether the page is waiting for split-mode aspect ratio verification.
 * @param contentScale Scaling strategy applied to the rendered bitmap.
 * @param alignment Alignment of the page image inside its container.
 * @param filterQuality Sampling quality used when scaling the bitmap.
 * @param onAspectRatioMeasure Optional callback invoked with the measured [PageAspectRatio].
 * @param loading Slot displayed while the page is loading or waiting to split.
 * @param error Slot displayed when loading fails, receiving a retry callback.
 */
@Composable
internal fun BookPageAsyncImage(
    pageImage: BookPageImage,
    modifier: Modifier = Modifier,
    splitPart: SplitPart? = null,
    cutWhitespace: Boolean = false,
    isPendingSplitCheck: Boolean = false,
    contentScale: ContentScale = ContentScale.Fit,
    alignment: Alignment = Alignment.Center,
    filterQuality: FilterQuality = FilterQuality.None,
    onAspectRatioMeasure: ((PageAspectRatio) -> Unit)? = null,
    loading: @Composable BoxScope.() -> Unit = {},
    error: @Composable BoxScope.(onRetry: () -> Unit) -> Unit = {},
) {
    val context = LocalPlatformContext.current
    val constraintsSizeResolver = rememberConstraintsSizeResolver()
    val effectiveSizeResolver = remember(constraintsSizeResolver, splitPart, contentScale) {
        when {
            contentScale == ContentScale.None -> SizeResolver(
                Size(MAX_PAGE_DECODE_DIMENSION_PX, MAX_PAGE_DECODE_DIMENSION_PX),
            )

            splitPart != null -> SizeResolver {
                val measured = constraintsSizeResolver.size()
                val rawWidth = measured.width.pxOrElse { 0 }
                val doubledWidth = if (rawWidth > 0) {
                    Dimension((rawWidth * 2).coerceAtMost(MAX_PAGE_DECODE_DIMENSION_PX))
                } else {
                    measured.width
                }
                Size(width = doubledWidth, height = measured.height)
            }

            else -> constraintsSizeResolver
        }
    }

    val transformations = remember(cutWhitespace, splitPart) {
        buildList {
            if (cutWhitespace) {
                add(WhiteTrimTransformation())
            }
            if (splitPart != null) {
                add(SplitPageTransformation(splitPart))
            }
        }
    }

    val request = remember(
        context,
        pageImage,
        effectiveSizeResolver,
        transformations,
    ) {
        ImageRequest.Builder(context)
            .data(pageImage)
            .size(effectiveSizeResolver)
            .transformations(transformations)
            .crossfade(false)
            .build()
    }

    val currentOnAspectRatioMeasure by rememberUpdatedState(onAspectRatioMeasure)
    val painter = rememberAsyncImagePainter(
        model = request,
        filterQuality = filterQuality,
        onSuccess = { state ->
            val callback = currentOnAspectRatioMeasure
            if (callback != null) {
                val image = state.result.image
                val ratio = if (image.width <= image.height) {
                    PageAspectRatio.Portrait
                } else {
                    PageAspectRatio.Landscape
                }
                callback(ratio)
            }
        },
    )
    val painterState by painter.state.collectAsState()

    Box(
        modifier = modifier.then(constraintsSizeResolver),
    ) {
        val currentState = painterState
        when {
            currentState is AsyncImagePainter.State.Success &&
                (
                    !isPendingSplitCheck ||
                        currentState.result.image.width <= currentState.result.image.height
                    ) -> {
                Image(
                    painter = painter,
                    contentDescription = null,
                    contentScale = contentScale,
                    alignment = alignment,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            currentState is AsyncImagePainter.State.Error -> {
                error(painter::restart)
            }

            else -> {
                loading()
            }
        }
    }
}
