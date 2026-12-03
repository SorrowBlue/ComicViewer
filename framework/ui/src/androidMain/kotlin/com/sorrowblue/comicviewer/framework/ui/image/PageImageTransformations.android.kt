/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.framework.ui.image

import android.graphics.Bitmap as AndroidBitmap
import coil3.Bitmap
import com.sorrowblue.comicviewer.domain.model.book.SplitPart

internal actual fun trimBitmapBorders(input: Bitmap): Bitmap {
    val source = input.ensureSoftware()
    val rect = findContentTrimRect(source.width, source.height) { y, rowBuffer ->
        source.getPixels(rowBuffer, 0, source.width, 0, y, source.width, 1)
    }
    return if (rect.isUnchanged(source.width, source.height)) {
        input
    } else {
        AndroidBitmap.createBitmap(source, rect.left, rect.top, rect.width, rect.height)
    }
}

internal actual fun splitBitmapHalf(input: Bitmap, part: SplitPart): Bitmap {
    if (input.width < 2) return input
    val source = input.ensureSoftware()
    val halfWidth = source.width / 2
    val isLeft = part == SplitPart.Left
    val startX = if (isLeft) 0 else halfWidth
    val sliceWidth = if (isLeft) halfWidth else source.width - halfWidth
    return AndroidBitmap.createBitmap(source, startX, 0, sliceWidth, source.height)
}

private fun AndroidBitmap.ensureSoftware(): AndroidBitmap =
    if (config == AndroidBitmap.Config.HARDWARE) {
        copy(AndroidBitmap.Config.ARGB_8888, false)
    } else {
        this
    }
