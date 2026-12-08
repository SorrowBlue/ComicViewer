/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.coil

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.sorrowblue.comicviewer.domain.model.settings.folder.ImageFormat
import kotlinx.io.Sink
import kotlinx.io.Source
import kotlinx.io.asInputStream
import kotlinx.io.asOutputStream

internal actual fun resizeImage(
    source: Source,
    sink: Sink,
    imageFormat: ImageFormat,
    quality: Int,
) {
    BitmapFactory.decodeStream(source.asInputStream())?.let { bitmap ->
        bitmap.compress(imageFormat.toCompressFormat(), quality, sink.asOutputStream())
        bitmap.recycle()
    }
}

private fun ImageFormat.toCompressFormat() = when (this) {
    WEBP -> Bitmap.CompressFormat.WEBP_LOSSY
    JPEG -> Bitmap.CompressFormat.JPEG
    PNG -> Bitmap.CompressFormat.PNG
    ORIGINAL -> Bitmap.CompressFormat.WEBP_LOSSY
}
