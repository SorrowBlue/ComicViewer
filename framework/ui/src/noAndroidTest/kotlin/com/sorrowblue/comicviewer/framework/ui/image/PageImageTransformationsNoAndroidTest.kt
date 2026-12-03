/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.framework.ui.image

import com.sorrowblue.comicviewer.domain.model.book.SplitPart
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect

class PageImageTransformationsNoAndroidTest {

    @Test
    fun trimBitmapBordersTrimsMarginsAndReturnsInputWhenUnchanged() {
        val marginBitmap = createTestBitmap(
            width = 100,
            height = 80,
            marginLeft = 10,
            marginTop = 5,
            marginRight = 15,
            marginBottom = 10,
        )
        try {
            val trimmed = trimBitmapBorders(marginBitmap)
            try {
                assertEquals(75, trimmed.width)
                assertEquals(65, trimmed.height)
            } finally {
                if (trimmed !== marginBitmap) trimmed.close()
            }
        } finally {
            marginBitmap.close()
        }

        val fullDarkBitmap = createTestBitmap(width = 40, height = 60)
        try {
            val unchanged = trimBitmapBorders(fullDarkBitmap)
            assertSame(fullDarkBitmap, unchanged)
        } finally {
            fullDarkBitmap.close()
        }
    }

    @Test
    fun splitBitmapHalfCropsRightAndLeftHalvesAccurately() {
        val spreadBitmap = createTestBitmap(width = 101, height = 80)
        try {
            val leftHalf = splitBitmapHalf(spreadBitmap, SplitPart.Left)
            val rightHalf = splitBitmapHalf(spreadBitmap, SplitPart.Right)
            try {
                assertEquals(50, leftHalf.width)
                assertEquals(80, leftHalf.height)
                assertEquals(51, rightHalf.width)
                assertEquals(80, rightHalf.height)
                assertEquals(0xFF112233.toInt(), leftHalf.getColor(10, 10))
                assertEquals(0xFF445566.toInt(), rightHalf.getColor(10, 10))
            } finally {
                leftHalf.close()
                rightHalf.close()
            }
        } finally {
            spreadBitmap.close()
        }
    }

    private fun createTestBitmap(
        width: Int,
        height: Int,
        marginLeft: Int = 0,
        marginTop: Int = 0,
        marginRight: Int = 0,
        marginBottom: Int = 0,
    ): Bitmap {
        val bitmap = Bitmap().apply {
            allocN32Pixels(width, height)
        }
        val canvas = Canvas(bitmap)
        val whitePaint = Paint().apply { color = 0xFFFFFFFF.toInt() }
        val leftPaint = Paint().apply { color = 0xFF112233.toInt() }
        val rightPaint = Paint().apply { color = 0xFF445566.toInt() }
        try {
            canvas.drawRect(Rect.makeWH(width.toFloat(), height.toFloat()), whitePaint)
            val contentLeft = marginLeft.toFloat()
            val contentTop = marginTop.toFloat()
            val contentRight = (width - marginRight).toFloat()
            val contentBottom = (height - marginBottom).toFloat()
            val midX = (contentLeft + contentRight) / 2f
            canvas.drawRect(
                Rect.makeLTRB(contentLeft, contentTop, midX, contentBottom),
                leftPaint,
            )
            canvas.drawRect(
                Rect.makeLTRB(midX, contentTop, contentRight, contentBottom),
                rightPaint,
            )
        } finally {
            whitePaint.close()
            leftPaint.close()
            rightPaint.close()
            canvas.close()
        }
        return bitmap
    }
}
