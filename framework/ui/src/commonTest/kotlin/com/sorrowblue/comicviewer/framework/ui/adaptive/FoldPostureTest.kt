/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.framework.ui.adaptive

import androidx.compose.material3.adaptive.HingeInfo
import androidx.compose.material3.adaptive.Posture
import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class FoldPostureTest {

    @Test
    fun resolveFoldPostureReturnsTabletopForHorizontalSeparatingHinge() {
        val hingeRect = Rect(left = 0f, top = 1038f, right = 2152f, bottom = 1038f)
        val posture = Posture(
            isTabletop = true,
            hingeList = listOf(
                HingeInfo(
                    bounds = hingeRect,
                    isFlat = false,
                    isVertical = false,
                    isSeparating = true,
                    isOccluding = false,
                ),
            ),
        )

        assertEquals(FoldPosture.Tabletop(hingeRect), resolveFoldPosture(posture))
    }

    @Test
    fun resolveFoldPostureReturnsBookForVerticalSeparatingHinge() {
        val hingeRect = Rect(left = 1038f, top = 0f, right = 1038f, bottom = 2152f)
        val posture = Posture(
            isTabletop = false,
            hingeList = listOf(
                HingeInfo(
                    bounds = hingeRect,
                    isFlat = false,
                    isVertical = true,
                    isSeparating = true,
                    isOccluding = false,
                ),
            ),
        )

        assertEquals(FoldPosture.Book(hingeRect), resolveFoldPosture(posture))
    }

    @Test
    fun resolveFoldPostureReturnsFlatForZeroWidthFlatHinge() {
        val hingeRect = Rect(left = 1038f, top = 0f, right = 1038f, bottom = 2152f)
        val posture = Posture(
            isTabletop = false,
            hingeList = listOf(
                HingeInfo(
                    bounds = hingeRect,
                    isFlat = true,
                    isVertical = true,
                    isSeparating = false,
                    isOccluding = false,
                ),
            ),
        )

        assertEquals(FoldPosture.Flat, resolveFoldPosture(posture))
    }

    @Test
    fun calculateTabletopBottomExclusionReturnsHeightFromHingeTopToContainerBottom() {
        val hingeRect = Rect(left = 0f, top = 1038f, right = 2152f, bottom = 1038f)
        val exclusion = calculateTabletopBottomExclusionPx(
            containerWindowTopPx = 0f,
            containerHeightPx = 2076,
            hingeWindowBounds = hingeRect,
        )

        assertEquals(1038, exclusion)
    }

    @Test
    fun calculateTabletopBottomExclusionReturnsZeroWhenHingeOutsideContainer() {
        val hingeRect = Rect(left = 0f, top = 2200f, right = 2152f, bottom = 2200f)
        val exclusion = calculateTabletopBottomExclusionPx(
            containerWindowTopPx = 0f,
            containerHeightPx = 2076,
            hingeWindowBounds = hingeRect,
        )

        assertEquals(0, exclusion)
    }

    @Test
    fun calculateBookModeSplitComputesLeftHingeAndRightWidths() {
        val hingeRect = Rect(left = 996f, top = 0f, right = 1080f, bottom = 2152f)
        val split = calculateBookModeSplit(
            containerWindowLeftPx = 0f,
            containerWidthPx = 2076,
            hingeWindowBounds = hingeRect,
        )

        assertNotNull(split)
        assertEquals(996, split.leftWidthPx)
        assertEquals(84, split.hingeWidthPx)
        assertEquals(996, split.rightWidthPx)
    }

    @Test
    fun calculateBookModeSplitReturnsNullWhenHingeOutsideContainer() {
        val hingeRect = Rect(left = 1038f, top = 0f, right = 1038f, bottom = 2152f)
        val split = calculateBookModeSplit(
            containerWindowLeftPx = 0f,
            containerWidthPx = 900,
            hingeWindowBounds = hingeRect,
        )

        assertNull(split)
    }
}
