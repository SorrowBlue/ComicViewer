/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.framework.ui.adaptive

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationRailDefaults
import androidx.compose.material3.ShortNavigationBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuite
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteColors
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldState
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldValue
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.adaptive.navigationsuite.rememberNavigationSuiteScaffoldState
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastFirst

/**
 * Custom navigation suite scaffold that uses [FixedWideNavigationRail] for wide navigation rail
 * layout types, drives show/hide progress from `state.targetValue` to avoid the delayed reveal in
 * Material3's `NavigationSuiteScaffoldLayout`, and properly handles window insets during hide/show
 * animations.
 *
 * @param navigationItems the navigation items to be displayed
 * @param modifier the [Modifier] to be applied to the navigation suite scaffold
 * @param navigationSuiteType the current [NavigationSuiteType]
 * @param navigationSuiteColors [NavigationSuiteColors] for the navigation component
 * @param containerColor the color used for the background of the navigation suite scaffold
 * @param contentColor the preferred color for content inside the navigation suite scaffold
 * @param state the [NavigationSuiteScaffoldState] of this navigation suite scaffold
 * @param navigationItemVerticalArrangement the vertical arrangement of items inside vertical navigation components
 * @param primaryActionContent optional primary action content such as a floating action button
 * @param primaryActionContentHorizontalAlignment horizontal alignment of the primary action content
 * @param content the content of the screen
 */
@Composable
fun AnimatableNavigationSuiteScaffold(
    navigationItems: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationSuiteType: NavigationSuiteType = currentNavigationSuiteType(),
    navigationSuiteColors: NavigationSuiteColors = NavigationSuiteDefaults.colors(),
    containerColor: Color = NavigationSuiteScaffoldDefaults.containerColor,
    contentColor: Color = NavigationSuiteScaffoldDefaults.contentColor,
    state: NavigationSuiteScaffoldState = rememberNavigationSuiteScaffoldState(),
    navigationItemVerticalArrangement: Arrangement.Vertical =
        NavigationSuiteDefaults.verticalArrangement,
    primaryActionContent: @Composable (() -> Unit) = {},
    primaryActionContentHorizontalAlignment: Alignment.Horizontal =
        NavigationSuiteScaffoldDefaults.primaryActionContentAlignment,
    content: @Composable () -> Unit,
) {
    Surface(modifier = modifier, color = containerColor, contentColor = contentColor) {
        AnimatableNavigationSuiteScaffoldLayout(
            navigationSuite = {
                val movableNavigationItems = remember(navigationItems) {
                    movableContentOf(navigationItems)
                }
                when (navigationSuiteType) {
                    NavigationSuiteType.WideNavigationRailCollapsed -> {
                        FixedWideNavigationRail(
                            header = primaryActionContent,
                            arrangement = navigationItemVerticalArrangement,
                            colors = navigationSuiteColors.wideNavigationRailColors,
                            content = movableNavigationItems,
                        )
                    }

                    NavigationSuiteType.WideNavigationRailExpanded -> {
                        FixedWideNavigationRail(
                            header = primaryActionContent,
                            state = rememberWideNavigationRailState(
                                initialValue = WideNavigationRailValue.Expanded,
                            ),
                            arrangement = navigationItemVerticalArrangement,
                            colors = navigationSuiteColors.wideNavigationRailColors,
                            content = movableNavigationItems,
                        )
                    }

                    else -> {
                        NavigationSuite(
                            navigationSuiteType = navigationSuiteType,
                            colors = navigationSuiteColors,
                            primaryActionContent = primaryActionContent,
                            verticalArrangement = navigationItemVerticalArrangement,
                            content = movableNavigationItems,
                        )
                    }
                }
            },
            navigationSuiteType = navigationSuiteType,
            state = state,
            primaryActionContent = primaryActionContent,
            primaryActionContentHorizontalAlignment = primaryActionContentHorizontalAlignment,
            content = {
                Box(
                    Modifier.navigationSuiteScaffoldConsumeWindowInsets(
                        navigationSuiteType,
                        state,
                    ),
                ) {
                    content()
                }
            },
        )
    }
}

@Composable
private fun AnimatableNavigationSuiteScaffoldLayout(
    navigationSuite: @Composable () -> Unit,
    navigationSuiteType: NavigationSuiteType,
    state: NavigationSuiteScaffoldState,
    primaryActionContent: @Composable () -> Unit,
    primaryActionContentHorizontalAlignment: Alignment.Horizontal,
    content: @Composable () -> Unit,
) {
    val animationProgress = animateFloatAsState(
        targetValue = if (state.targetValue == NavigationSuiteScaffoldValue.Hidden) 0f else 1f,
        animationSpec = AnimationSpec,
        label = "NavigationSuiteScaffoldAnimationProgress",
    )

    Layout(
        content = {
            Box(Modifier.layoutId(NavigationSuiteLayoutIdTag)) { navigationSuite() }
            Box(Modifier.layoutId(PrimaryActionContentLayoutIdTag)) { primaryActionContent() }
            Box(Modifier.layoutId(ContentLayoutIdTag)) { content() }
        },
    ) { measurables, constraints ->
        val progress = animationProgress.value.coerceIn(0f, 1f)
        val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val navigationPlaceable = measurables
            .fastFirst { it.layoutId == NavigationSuiteLayoutIdTag }
            .measure(looseConstraints)
        val primaryActionContentPlaceable = measurables
            .fastFirst { it.layoutId == PrimaryActionContentLayoutIdTag }
            .measure(looseConstraints)
        val isNavigationBar = navigationSuiteType.isNavigationBarLayout
        val layoutHeight = constraints.maxHeight
        val layoutWidth = constraints.maxWidth
        val contentPlaceable = measurables
            .fastFirst { it.layoutId == ContentLayoutIdTag }
            .measure(
                if (isNavigationBar) {
                    val contentHeight =
                        (layoutHeight - (navigationPlaceable.height * progress).toInt())
                            .coerceAtLeast(0)
                    constraints.copy(
                        minHeight = contentHeight,
                        maxHeight = contentHeight,
                    )
                } else {
                    val contentWidth =
                        (layoutWidth - (navigationPlaceable.width * progress).toInt())
                            .coerceAtLeast(0)
                    constraints.copy(
                        minWidth = contentWidth,
                        maxWidth = contentWidth,
                    )
                },
            )

        layout(layoutWidth, layoutHeight) {
            if (isNavigationBar) {
                contentPlaceable.placeRelative(0, 0)
                navigationPlaceable.placeRelative(
                    0,
                    layoutHeight - (navigationPlaceable.height * progress).toInt(),
                )
                val positionX =
                    if (primaryActionContentHorizontalAlignment == Alignment.Start) {
                        PrimaryActionContentPadding.roundToPx()
                    } else if (
                        primaryActionContentHorizontalAlignment == Alignment.CenterHorizontally
                    ) {
                        (layoutWidth - primaryActionContentPlaceable.width) / 2
                    } else {
                        layoutWidth -
                            primaryActionContentPlaceable.width -
                            PrimaryActionContentPadding.roundToPx()
                    }
                primaryActionContentPlaceable.placeRelative(
                    positionX,
                    layoutHeight -
                        primaryActionContentPlaceable.height -
                        PrimaryActionContentPadding.roundToPx() -
                        (navigationPlaceable.height * progress).toInt(),
                )
            } else {
                navigationPlaceable.placeRelative(
                    (0 - (navigationPlaceable.width * (1f - progress))).toInt(),
                    0,
                )
                contentPlaceable.placeRelative(
                    (navigationPlaceable.width * progress).toInt(),
                    0,
                )
            }
        }
    }
}

private val NavigationSuiteType.isNavigationBarLayout: Boolean
    get() =
        this == NavigationSuiteType.ShortNavigationBarCompact ||
            this == NavigationSuiteType.ShortNavigationBarMedium ||
            this == NavigationSuiteType.NavigationBar

@Composable
private fun Modifier.navigationSuiteScaffoldConsumeWindowInsets(
    navigationSuiteType: NavigationSuiteType,
    state: NavigationSuiteScaffoldState,
): Modifier = consumeWindowInsets(
    if (state.currentValue == NavigationSuiteScaffoldValue.Hidden &&
        (state.targetValue == NavigationSuiteScaffoldValue.Hidden || !state.isAnimating)
    ) {
        NoWindowInsets
    } else {
        when (navigationSuiteType) {
            NavigationSuiteType.ShortNavigationBarCompact,
            NavigationSuiteType.ShortNavigationBarMedium,
            ->
                ShortNavigationBarDefaults.windowInsets.only(WindowInsetsSides.Bottom)

            NavigationSuiteType.WideNavigationRailCollapsed,
            NavigationSuiteType.WideNavigationRailExpanded,
            ->
                WideNavigationRailDefaults.windowInsets.only(WindowInsetsSides.Start)

            NavigationSuiteType.NavigationBar ->
                NavigationBarDefaults.windowInsets.only(WindowInsetsSides.Bottom)

            NavigationSuiteType.NavigationRail ->
                NavigationRailDefaults.windowInsets.only(WindowInsetsSides.Start)

            NavigationSuiteType.NavigationDrawer ->
                DrawerDefaults.windowInsets.only(WindowInsetsSides.Start)

            else -> NoWindowInsets
        }
    },
)

private const val SpringDefaultSpatialDamping = 0.9f
private const val SpringDefaultSpatialStiffness = 700.0f
private const val NavigationSuiteLayoutIdTag = "navigationSuite"
private const val PrimaryActionContentLayoutIdTag = "primaryActionContent"
private const val ContentLayoutIdTag = "content"

private val PrimaryActionContentPadding = 16.dp
private val AnimationSpec: SpringSpec<Float> =
    spring(dampingRatio = SpringDefaultSpatialDamping, stiffness = SpringDefaultSpatialStiffness)
private val NoWindowInsets = WindowInsets(0, 0, 0, 0)
