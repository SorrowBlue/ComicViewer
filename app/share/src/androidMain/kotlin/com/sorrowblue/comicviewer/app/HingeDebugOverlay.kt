/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.HingeInfo
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private val HingeStripeFillColor = Color(0x24F59E0B)
private val HingeStripeLineColor = Color(0x5CF59E0B)
private val HingeBorderColor = Color(0xCCF59E0B)
private val HingeBadgeBackgroundColor = Color(0xFFF59E0B)
private val HingeBadgeTextColor = Color(0xFF000000)
private val HingeZeroWidthFallback = 2.dp
private val HingeBorderWidth = 1.5.dp
private val HingeStripeSpacing = 10.dp
private val HingeStripeStrokeWidth = 3.dp
private val HingeBadgeShape = RoundedCornerShape(4.dp)

@Composable
internal fun HingeDebugOverlay(modifier: Modifier = Modifier) {
    val hingeList = currentWindowAdaptiveInfoV2().windowPosture.hingeList
    if (hingeList.isEmpty()) return

    var originInWindow by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates ->
                originInWindow = coordinates.boundsInWindow().topLeft
            },
    ) {
        hingeList.forEach { hinge ->
            HingeBand(
                hinge = hinge,
                originInWindow = originInWindow,
            )
        }
    }
}

@Composable
private fun HingeBand(hinge: HingeInfo, originInWindow: Offset) {
    val density = LocalDensity.current
    val bounds = hinge.bounds
    val minThicknessPx = with(density) { HingeZeroWidthFallback.toPx() }
    val rawWidthPx = bounds.width
    val rawHeightPx = bounds.height
    val drawWidthPx = if (hinge.isVertical && rawWidthPx < minThicknessPx) {
        minThicknessPx
    } else {
        rawWidthPx
    }
    val drawHeightPx = if (!hinge.isVertical && rawHeightPx < minThicknessPx) {
        minThicknessPx
    } else {
        rawHeightPx
    }
    if (drawWidthPx <= 0f || drawHeightPx <= 0f) return

    val offsetXPx = (bounds.left - originInWindow.x - (drawWidthPx - rawWidthPx) / 2f).roundToInt()
    val offsetYPx = (bounds.top - originInWindow.y - (drawHeightPx - rawHeightPx) / 2f).roundToInt()
    val widthDp = with(density) { drawWidthPx.toDp() }
    val heightDp = with(density) { drawHeightPx.toDp() }
    val measuredDp = with(density) {
        (if (hinge.isVertical) rawWidthPx else rawHeightPx).toDp().value.roundToInt()
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .offset { IntOffset(offsetXPx, offsetYPx) }
            .size(width = widthDp, height = heightDp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val borderPx = HingeBorderWidth.toPx()
            val stripeStepPx = HingeStripeSpacing.toPx()
            val stripeWidthPx = HingeStripeStrokeWidth.toPx()

            drawRect(color = HingeStripeFillColor)
            clipRect {
                var offset = -size.height
                while (offset < size.width + size.height) {
                    drawLine(
                        color = HingeStripeLineColor,
                        start = Offset(offset, 0f),
                        end = Offset(offset + size.height, size.height),
                        strokeWidth = stripeWidthPx,
                    )
                    offset += stripeStepPx
                }
            }

            if (hinge.isVertical) {
                drawRect(
                    color = HingeBorderColor,
                    topLeft = Offset.Zero,
                    size = Size(borderPx, size.height),
                )
                drawRect(
                    color = HingeBorderColor,
                    topLeft = Offset((size.width - borderPx).coerceAtLeast(0f), 0f),
                    size = Size(borderPx, size.height),
                )
            } else {
                drawRect(
                    color = HingeBorderColor,
                    topLeft = Offset.Zero,
                    size = Size(size.width, borderPx),
                )
                drawRect(
                    color = HingeBorderColor,
                    topLeft = Offset(0f, (size.height - borderPx).coerceAtLeast(0f)),
                    size = Size(size.width, borderPx),
                )
            }
        }

        Box(
            modifier = Modifier
                .wrapContentSize(unbounded = true)
                .rotate(if (hinge.isVertical) -90f else 0f)
                .background(color = HingeBadgeBackgroundColor, shape = HingeBadgeShape)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Text(
                text = "HINGE ${measuredDp}dp",
                color = HingeBadgeTextColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
