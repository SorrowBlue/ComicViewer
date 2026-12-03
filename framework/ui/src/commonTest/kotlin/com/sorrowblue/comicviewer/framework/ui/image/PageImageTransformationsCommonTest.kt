/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.framework.ui.image

import com.sorrowblue.comicviewer.domain.model.book.SplitPart
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class PageImageTransformationsCommonTest {

    @Test
    fun findContentTrimRectTrimsSurroundingWhiteBordersAndHandlesEdgeCases() {
        val allWhiteRect = findContentTrimRect(10, 8) { _, row ->
            row.fill(WHITE_COLOR_ARGB)
        }
        assertEquals(TrimRect(0, 0, 10, 8), allWhiteRect)

        val grid = Array(8) { IntArray(10) { WHITE_COLOR_ARGB } }
        grid[2][3] = 0xFF000000.toInt()
        grid[5][7] = 0xFF123456.toInt()
        val trimmed = findContentTrimRect(10, 8) { y, row ->
            grid[y].copyInto(row)
        }
        assertEquals(TrimRect(left = 3, top = 2, width = 5, height = 4), trimmed)

        val singleRightCorner = Array(6) { IntArray(6) { WHITE_COLOR_ARGB } }
        singleRightCorner[4][5] = 0xFF000000.toInt()
        assertEquals(
            TrimRect(left = 5, top = 4, width = 1, height = 1),
            findContentTrimRect(6, 6) { y, row -> singleRightCorner[y].copyInto(row) },
        )
    }

    @Test
    fun transformationCacheKeysAndEqualityDifferentiateVariants() {
        assertEquals(WhiteTrimTransformation(), WhiteTrimTransformation())
        assertEquals(
            SplitPageTransformation(SplitPart.Right),
            SplitPageTransformation(SplitPart.Right),
        )
        assertNotEquals(
            SplitPageTransformation(SplitPart.Right),
            SplitPageTransformation(SplitPart.Left),
        )
        assertNotEquals(
            SplitPageTransformation(SplitPart.Right).cacheKey,
            SplitPageTransformation(SplitPart.Left).cacheKey,
        )
    }
}
