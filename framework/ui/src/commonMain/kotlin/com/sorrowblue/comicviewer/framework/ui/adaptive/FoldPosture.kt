/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.framework.ui.adaptive

import androidx.compose.material3.adaptive.Posture
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import kotlin.math.roundToInt

/**
 * Describes the active foldable posture relevant to single-screen adaptive layouts.
 */
sealed interface FoldPosture {
    /** No separating fold or hinge is active. */
    data object Flat : FoldPosture

    /**
     * Horizontal separating hinge (tabletop posture).
     *
     * @property hingeBounds Hinge bounding rectangle in window coordinates.
     */
    data class Tabletop(val hingeBounds: Rect) : FoldPosture

    /**
     * Vertical separating hinge (book posture or dual-screen physical hinge).
     *
     * @property hingeBounds Hinge bounding rectangle in window coordinates.
     */
    data class Book(val hingeBounds: Rect) : FoldPosture
}

/**
 * Returns the current [FoldPosture] derived from [currentWindowAdaptiveInfoV2].
 */
@Composable
fun currentFoldPosture(): FoldPosture =
    resolveFoldPosture(currentWindowAdaptiveInfoV2().windowPosture)

/**
 * Resolves a [FoldPosture] from Material 3 Adaptive's [Posture].
 */
fun resolveFoldPosture(posture: Posture): FoldPosture {
    val horizontalHinge = posture.hingeList.firstOrNull { hinge ->
        !hinge.isVertical && (hinge.isSeparating || hinge.isOccluding)
    }
    if (posture.isTabletop && horizontalHinge != null) {
        return FoldPosture.Tabletop(hingeBounds = horizontalHinge.bounds)
    }
    val verticalHinge = posture.hingeList.firstOrNull { hinge ->
        hinge.isVertical && (hinge.isSeparating || hinge.isOccluding)
    }
    return if (verticalHinge != null) {
        FoldPosture.Book(hingeBounds = verticalHinge.bounds)
    } else {
        FoldPosture.Flat
    }
}

/**
 * Calculates the bottom exclusion height in pixels needed to keep content above a horizontal
 * hinge in tabletop posture.
 *
 * Returns `0` when the hinge does not intersect the container vertically.
 */
fun calculateTabletopBottomExclusionPx(
    containerWindowTopPx: Float,
    containerHeightPx: Int,
    hingeWindowBounds: Rect,
): Int {
    if (containerHeightPx <= 0) return 0
    val containerBottomPx = containerWindowTopPx + containerHeightPx
    if (hingeWindowBounds.top <= containerWindowTopPx ||
        hingeWindowBounds.top >= containerBottomPx
    ) {
        return 0
    }
    return (containerBottomPx - hingeWindowBounds.top).roundToInt().coerceIn(0, containerHeightPx)
}

/**
 * Horizontal partition metrics around a vertical hinge in container-local pixels.
 *
 * @property leftWidthPx Width in pixels to the left of the hinge.
 * @property hingeWidthPx Width in pixels occupied by the hinge itself.
 * @property rightWidthPx Width in pixels to the right of the hinge.
 */
data class BookModeSplit(val leftWidthPx: Int, val hingeWidthPx: Int, val rightWidthPx: Int,)

/**
 * Calculates container-local left, hinge, and right widths for a vertical hinge in book posture.
 *
 * Returns `null` when the hinge does not intersect the container horizontally or leaves either
 * side empty.
 */
fun calculateBookModeSplit(
    containerWindowLeftPx: Float,
    containerWidthPx: Int,
    hingeWindowBounds: Rect,
): BookModeSplit? {
    if (containerWidthPx <= 0) return null
    val localLeft = (hingeWindowBounds.left - containerWindowLeftPx).roundToInt()
    val localRight = (hingeWindowBounds.right - containerWindowLeftPx).roundToInt()
    val clampedLeft = localLeft.coerceIn(0, containerWidthPx)
    val clampedRight = localRight.coerceIn(clampedLeft, containerWidthPx)
    val rightWidth = containerWidthPx - clampedRight
    val intersects = localRight > 0 && localLeft < containerWidthPx

    return if (intersects && clampedLeft > 0 && rightWidth > 0) {
        BookModeSplit(
            leftWidthPx = clampedLeft,
            hingeWidthPx = clampedRight - clampedLeft,
            rightWidthPx = rightWidth,
        )
    } else {
        null
    }
}
