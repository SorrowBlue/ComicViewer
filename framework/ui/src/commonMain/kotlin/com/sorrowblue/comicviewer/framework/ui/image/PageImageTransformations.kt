/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.framework.ui.image

import coil3.Bitmap
import coil3.size.Size
import coil3.transform.Transformation
import com.sorrowblue.comicviewer.domain.model.book.SplitPart

/**
 * Hard upper bound in pixels for the longest edge when decoding unscaled comic pages.
 */
const val MAX_PAGE_DECODE_DIMENSION_PX: Int = 4096

internal const val WHITE_COLOR_ARGB: Int = -0x1

/**
 * Coil [Transformation] that trims surrounding pure-white margins from a comic page bitmap.
 */
class WhiteTrimTransformation : Transformation() {
    override val cacheKey: String = "WhiteTrimTransformation"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap = trimBitmapBorders(input)

    override fun equals(other: Any?): Boolean = other is WhiteTrimTransformation

    override fun hashCode(): Int = cacheKey.hashCode()
}

/**
 * Coil [Transformation] that crops either the right or left horizontal half of a comic page bitmap.
 *
 * @property part Which half of the page to retain.
 */
class SplitPageTransformation(private val part: SplitPart) : Transformation() {
    override val cacheKey: String = "SplitPageTransformation:${part.name}"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap = splitBitmapHalf(input, part)

    override fun equals(other: Any?): Boolean =
        this === other || (other is SplitPageTransformation && part == other.part)

    override fun hashCode(): Int = part.hashCode()
}

internal expect fun trimBitmapBorders(input: Bitmap): Bitmap

internal expect fun splitBitmapHalf(input: Bitmap, part: SplitPart): Bitmap

internal data class TrimRect(val left: Int, val top: Int, val width: Int, val height: Int) {
    fun isUnchanged(srcWidth: Int, srcHeight: Int): Boolean =
        left == 0 && top == 0 && width == srcWidth && height == srcHeight
}

internal inline fun findContentTrimRect(
    width: Int,
    height: Int,
    readRow: (y: Int, rowBuffer: IntArray) -> Unit,
): TrimRect {
    if (width <= 0 || height <= 0) {
        return TrimRect(0, 0, width.coerceAtLeast(1), height.coerceAtLeast(1))
    }
    val rowBuffer = IntArray(width)

    var top = -1
    for (y in 0 until height) {
        readRow(y, rowBuffer)
        if (rowBuffer.any { it != WHITE_COLOR_ARGB }) {
            top = y
            break
        }
    }
    if (top == -1) {
        return TrimRect(0, 0, width, height)
    }

    var bottom = top
    for (y in height - 1 downTo top + 1) {
        readRow(y, rowBuffer)
        if (rowBuffer.any { it != WHITE_COLOR_ARGB }) {
            bottom = y
            break
        }
    }

    var left = width - 1
    var right = 0
    for (y in top..bottom) {
        readRow(y, rowBuffer)
        for (x in 0 until left) {
            if (rowBuffer[x] != WHITE_COLOR_ARGB) {
                left = x
                break
            }
        }
        for (x in width - 1 downTo right + 1) {
            if (rowBuffer[x] != WHITE_COLOR_ARGB) {
                right = x
                break
            }
        }
        if (left == 0 && right == width - 1) {
            break
        }
    }

    return TrimRect(
        left = left,
        top = top,
        width = right - left + 1,
        height = bottom - top + 1,
    )
}
