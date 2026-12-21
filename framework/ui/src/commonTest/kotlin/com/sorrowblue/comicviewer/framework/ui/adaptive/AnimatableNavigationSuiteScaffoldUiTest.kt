/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.framework.ui.adaptive

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldState
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldValue
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.adaptive.navigationsuite.rememberNavigationSuiteScaffoldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.sorrowblue.comicviewer.framework.designsystem.icon.ComicIcons
import com.sorrowblue.comicviewer.framework.designsystem.theme.ComicTheme
import com.sorrowblue.comicviewer.framework.test.SmallTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@SmallTest
class AnimatableNavigationSuiteScaffoldUiTest {

    @Test
    fun show_startsAnimatingNavigationBarImmediately() = runComposeUiTest {
        mainClock.autoAdvance = false
        lateinit var state: NavigationSuiteScaffoldState
        lateinit var scope: CoroutineScope

        setContent {
            state = rememberNavigationSuiteScaffoldState(
                initialValue = NavigationSuiteScaffoldValue.Hidden,
            )
            scope = rememberCoroutineScope()
            TestScaffold(
                navigationSuiteType = NavigationSuiteType.ShortNavigationBarCompact,
                state = state,
            )
        }
        mainClock.advanceTimeByFrame()

        val initialHeight = onNodeWithTag(ContentTag).getUnclippedBoundsInRoot().height

        scope.launch { state.show() }
        mainClock.advanceTimeBy(64L)

        val midHeight = onNodeWithTag(ContentTag).getUnclippedBoundsInRoot().height
        assertTrue(state.isAnimating)
        assertTrue(
            midHeight < initialHeight,
            "Expected content height ($midHeight) to shrink below $initialHeight immediately after show()",
        )

        mainClock.advanceTimeBy(1000L)
        assertEquals(NavigationSuiteScaffoldValue.Visible, state.currentValue)
        val finalHeight = onNodeWithTag(ContentTag).getUnclippedBoundsInRoot().height
        assertTrue(finalHeight < midHeight)
    }

    @Test
    fun show_startsAnimatingNavigationRailImmediately() = runComposeUiTest {
        mainClock.autoAdvance = false
        lateinit var state: NavigationSuiteScaffoldState
        lateinit var scope: CoroutineScope

        setContent {
            state = rememberNavigationSuiteScaffoldState(
                initialValue = NavigationSuiteScaffoldValue.Hidden,
            )
            scope = rememberCoroutineScope()
            TestScaffold(
                navigationSuiteType = NavigationSuiteType.WideNavigationRailCollapsed,
                state = state,
            )
        }
        mainClock.advanceTimeByFrame()

        val initialBounds = onNodeWithTag(ContentTag).getUnclippedBoundsInRoot()

        scope.launch { state.show() }
        mainClock.advanceTimeBy(64L)

        val midBounds = onNodeWithTag(ContentTag).getUnclippedBoundsInRoot()
        assertTrue(state.isAnimating)
        assertTrue(
            midBounds.left > 0.dp,
            "Expected content left (${midBounds.left}) to shift right immediately after show()",
        )
        assertTrue(
            midBounds.width < initialBounds.width,
            "Expected content width (${midBounds.width}) to shrink below ${initialBounds.width}",
        )

        mainClock.advanceTimeBy(1000L)
        assertEquals(NavigationSuiteScaffoldValue.Visible, state.currentValue)
        val finalBounds = onNodeWithTag(ContentTag).getUnclippedBoundsInRoot()
        assertTrue(finalBounds.left > midBounds.left)
    }

    @Test
    fun hide_startsAnimatingImmediately() = runComposeUiTest {
        mainClock.autoAdvance = false
        lateinit var state: NavigationSuiteScaffoldState
        lateinit var scope: CoroutineScope

        setContent {
            state = rememberNavigationSuiteScaffoldState(
                initialValue = NavigationSuiteScaffoldValue.Visible,
            )
            scope = rememberCoroutineScope()
            TestScaffold(
                navigationSuiteType = NavigationSuiteType.WideNavigationRailCollapsed,
                state = state,
            )
        }
        mainClock.advanceTimeByFrame()

        val initialBounds = onNodeWithTag(ContentTag).getUnclippedBoundsInRoot()

        scope.launch { state.hide() }
        mainClock.advanceTimeBy(64L)

        val midBounds = onNodeWithTag(ContentTag).getUnclippedBoundsInRoot()
        assertTrue(
            midBounds.left < initialBounds.left,
            "Expected content left (${midBounds.left}) to shift left from ${initialBounds.left}",
        )
        assertTrue(
            midBounds.width > initialBounds.width,
            "Expected content width (${midBounds.width}) to expand above ${initialBounds.width}",
        )

        mainClock.advanceTimeBy(1000L)
        assertEquals(NavigationSuiteScaffoldValue.Hidden, state.currentValue)
        assertEquals(0.dp, onNodeWithTag(ContentTag).getUnclippedBoundsInRoot().left)
    }

    @Composable
    private fun TestScaffold(
        navigationSuiteType: NavigationSuiteType,
        state: NavigationSuiteScaffoldState,
    ) {
        ComicTheme {
            Box(modifier = Modifier.size(600.dp, 800.dp)) {
                AnimatableNavigationSuiteScaffold(
                    navigationSuiteType = navigationSuiteType,
                    state = state,
                    navigationItems = {
                        NavigationSuiteItem(
                            navigationSuiteType = navigationSuiteType,
                            selected = true,
                            onClick = {},
                            icon = { Icon(ComicIcons.Folder, contentDescription = null) },
                            label = { Text("Folder") },
                        )
                    },
                ) {
                    Box(modifier = Modifier.fillMaxSize().testTag(ContentTag))
                }
            }
        }
    }
}

private const val ContentTag = "Content"
