/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.framework.ui.image

import coil3.Bitmap
import com.sorrowblue.comicviewer.domain.model.book.SplitPart
import org.jetbrains.skia.Bitmap as SkiaBitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect

internal actual fun trimBitmapBorders(input: Bitmap): Bitmap {
    val rect = findContentTrimRect(input.width, input.height) { y, rowBuffer ->
        for (x in 0 until input.width) {
            rowBuffer[x] = input.getColor(x, y)
        }
    }
    return if (rect.isUnchanged(input.width, input.height)) {
        input
    } else {
        sliceSkiaBitmap(input, rect.left, rect.top, rect.width, rect.height)
    }
}

internal actual fun splitBitmapHalf(input: Bitmap, part: SplitPart): Bitmap {
    if (input.width < 2) return input
    val halfWidth = input.width / 2
    val isLeft = part == SplitPart.Left
    val startX = if (isLeft) 0 else halfWidth
    val sliceWidth = if (isLeft) halfWidth else input.width - halfWidth
    return sliceSkiaBitmap(input, startX, 0, sliceWidth, input.height)
}

private fun sliceSkiaBitmap(
    source: SkiaBitmap,
    left: Int,
    top: Int,
    width: Int,
    height: Int,
): SkiaBitmap {
    val result = SkiaBitmap()
    result.allocN32Pixels(width, height)
    val sourceImage = Image.makeFromBitmap(source)
    val canvas = Canvas(result)
    try {
        canvas.drawImageRect(
            sourceImage,
            Rect.makeLTRB(
                left.toFloat(),
                top.toFloat(),
                (left + width).toFloat(),
                (top + height).toFloat(),
            ),
            Rect.makeWH(width.toFloat(), height.toFloat()),
        )
    } finally {
        canvas.close()
        sourceImage.close()
    }
    result.setImmutable()
    return result
}
