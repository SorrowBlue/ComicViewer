/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.authentication

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.skydoves.navgraph.annotations.NavDestination
import com.github.skydoves.navgraph.annotations.NavPreview
import com.sorrowblue.comicviewer.feature.authentication.nav.AuthenticationNavKey
import com.sorrowblue.comicviewer.feature.authentication.section.AuthenticationColumnContents
import com.sorrowblue.comicviewer.feature.authentication.section.AuthenticationRowContents
import com.sorrowblue.comicviewer.framework.designsystem.theme.ComicTheme
import com.sorrowblue.comicviewer.framework.ui.adaptive.FoldPosture
import com.sorrowblue.comicviewer.framework.ui.adaptive.calculateBookModeSplit
import com.sorrowblue.comicviewer.framework.ui.adaptive.calculateTabletopBottomExclusionPx
import com.sorrowblue.comicviewer.framework.ui.adaptive.currentFoldPosture
import com.sorrowblue.comicviewer.framework.ui.preview.PreviewMultiplatform
import com.sorrowblue.comicviewer.framework.ui.preview.PreviewTheme
import comicviewer.feature.authentication.generated.resources.Res
import comicviewer.feature.authentication.generated.resources.authentication_error_incorrect_pin
import comicviewer.feature.authentication.generated.resources.authentication_error_pin_4_more
import comicviewer.feature.authentication.generated.resources.authentication_error_pin_not_match
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource

@Serializable
internal sealed interface AuthenticationScreenUiState {
    val error: ErrorType?
    val loading: Boolean

    @Serializable
    sealed interface Register : AuthenticationScreenUiState {
        @Serializable
        data class Input(
            override val error: ErrorType? = null,
            override val loading: Boolean = false,
        ) : Register

        @Serializable
        data class Confirm(
            override val error: ErrorType? = null,
            override val loading: Boolean = false,
        ) : Register
    }

    @Serializable
    data class Authentication(
        override val error: ErrorType? = null,
        override val loading: Boolean = false,
    ) : AuthenticationScreenUiState

    @Serializable
    sealed interface Change : AuthenticationScreenUiState {
        @Serializable
        data class ConfirmOld(
            override val error: ErrorType? = null,
            override val loading: Boolean = false,
        ) : Change

        @Serializable
        data class Input(
            override val error: ErrorType? = null,
            override val loading: Boolean = false,
        ) : Change

        @Serializable
        data class Confirm(
            override val error: ErrorType? = null,
            override val loading: Boolean = false,
        ) : Change
    }

    @Serializable
    data class Erase(
        override val error: ErrorType? = null,
        override val loading: Boolean = false,
    ) : AuthenticationScreenUiState
}

internal enum class ErrorType(val resource: StringResource) {
    IncorrectPin(Res.string.authentication_error_incorrect_pin),
    Pin4More(Res.string.authentication_error_pin_4_more),
    PinNotMatch(Res.string.authentication_error_pin_not_match),
}

@NavDestination(AuthenticationNavKey::class)
@Composable
internal fun AuthenticationScreen(
    uiState: AuthenticationScreenUiState,
    pinState: TextFieldState,
    snackbarHostState: SnackbarHostState,
    onBackClick: () -> Unit,
    onNextClick: () -> Unit,
    modifier: Modifier = Modifier,
    foldPosture: FoldPosture = currentFoldPosture(),
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    var rootBoundsInWindow by remember { mutableStateOf(Rect.Zero) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates ->
                rootBoundsInWindow = coordinates.boundsInWindow()
            },
    ) {
        val windowIsLandscape = maxHeight < maxWidth
        val containerTopPx = rootBoundsInWindow.top
        val containerLeftPx = rootBoundsInWindow.left
        val containerWidthPx = if (rootBoundsInWindow.width > 0f) {
            rootBoundsInWindow.width.roundToInt()
        } else {
            constraints.maxWidth
        }
        val containerHeightPx = if (rootBoundsInWindow.height > 0f) {
            rootBoundsInWindow.height.roundToInt()
        } else {
            constraints.maxHeight
        }

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = ComicTheme.colorScheme.surfaceContainer,
            contentWindowInsets = WindowInsets.safeDrawing,
        ) { contentPadding ->
            val tabletopExclusionDp = when (foldPosture) {
                is FoldPosture.Tabletop -> {
                    val exclusionPx = calculateTabletopBottomExclusionPx(
                        containerWindowTopPx = containerTopPx,
                        containerHeightPx = containerHeightPx,
                        hingeWindowBounds = foldPosture.hingeBounds,
                    )
                    with(density) { exclusionPx.toDp() }
                }

                FoldPosture.Flat,
                is FoldPosture.Book,
                -> 0.dp
            }
            val effectiveBottomPadding = maxOf(
                contentPadding.calculateBottomPadding(),
                tabletopExclusionDp,
            )
            val contentModifier = Modifier
                .fillMaxSize()
                .padding(
                    start = contentPadding.calculateStartPadding(layoutDirection),
                    top = contentPadding.calculateTopPadding(),
                    end = contentPadding.calculateEndPadding(layoutDirection),
                    bottom = effectiveBottomPadding,
                )
                .padding(ComicTheme.dimension.margin)

            when (foldPosture) {
                is FoldPosture.Book -> {
                    val bookSplit = calculateBookModeSplit(
                        containerWindowLeftPx = containerLeftPx,
                        containerWidthPx = containerWidthPx,
                        hingeWindowBounds = foldPosture.hingeBounds,
                    )
                    val hingeGapDp = if (bookSplit != null) {
                        with(density) { bookSplit.hingeWidthPx.toDp() } +
                            ComicTheme.dimension.margin
                    } else {
                        0.dp
                    }
                    AuthenticationRowContents(
                        uiState = uiState,
                        pinState = pinState,
                        onBackClick = onBackClick,
                        onNextClick = onNextClick,
                        leftWeight = bookSplit?.leftWidthPx?.toFloat() ?: 1f,
                        rightWeight = bookSplit?.rightWidthPx?.toFloat() ?: 1f,
                        centerSpacing = hingeGapDp,
                        modifier = contentModifier,
                    )
                }

                is FoldPosture.Tabletop -> {
                    val upperHeightDp = (maxHeight - tabletopExclusionDp).coerceAtLeast(0.dp)
                    if (maxWidth > upperHeightDp) {
                        AuthenticationRowContents(
                            uiState = uiState,
                            pinState = pinState,
                            onBackClick = onBackClick,
                            onNextClick = onNextClick,
                            modifier = contentModifier,
                        )
                    } else {
                        AuthenticationColumnContents(
                            uiState = uiState,
                            pinState = pinState,
                            onBackClick = onBackClick,
                            onNextClick = onNextClick,
                            isCompactHeight = true,
                            modifier = contentModifier,
                        )
                    }
                }

                FoldPosture.Flat -> {
                    if (windowIsLandscape) {
                        AuthenticationRowContents(
                            uiState = uiState,
                            pinState = pinState,
                            onBackClick = onBackClick,
                            onNextClick = onNextClick,
                            modifier = contentModifier,
                        )
                    } else {
                        AuthenticationColumnContents(
                            uiState = uiState,
                            pinState = pinState,
                            onBackClick = onBackClick,
                            onNextClick = onNextClick,
                            modifier = contentModifier,
                        )
                    }
                }
            }
        }
    }
}

private val PreviewHingeColor = Color(0x66F59E0B)

private class AuthenticationUiStatePreviewProvider :
    PreviewParameterProvider<AuthenticationScreenUiState> {
    override val values: Sequence<AuthenticationScreenUiState> = sequenceOf(
        AuthenticationScreenUiState.Authentication(),
        AuthenticationScreenUiState.Authentication(error = ErrorType.IncorrectPin),
        AuthenticationScreenUiState.Authentication(loading = true),
        AuthenticationScreenUiState.Register.Input(),
        AuthenticationScreenUiState.Change.Input(),
        AuthenticationScreenUiState.Erase(),
    )
}

@NavPreview(AuthenticationNavKey::class)
@PreviewMultiplatform
@Composable
internal fun AuthenticationScreenPreview() = PreviewTheme {
    AuthenticationScreen(
        uiState = AuthenticationScreenUiState.Register.Input(),
        pinState = rememberTextFieldState("1234"),
        snackbarHostState = remember { SnackbarHostState() },
        onBackClick = {},
        onNextClick = {},
    )
}

@Preview(name = "States", group = "States", showBackground = true)
@Composable
private fun AuthenticationScreenStatesPreview(
    @PreviewParameter(AuthenticationUiStatePreviewProvider::class)
    uiState: AuthenticationScreenUiState,
) = PreviewTheme {
    AuthenticationScreen(
        uiState = uiState,
        pinState = rememberTextFieldState("1234"),
        snackbarHostState = remember { SnackbarHostState() },
        onBackClick = {},
        onNextClick = {},
    )
}

@Preview(
    name = "Book Mode (0dp Hinge)",
    group = "Foldable",
    device = Devices.FOLDABLE,
    showBackground = true,
)
@Composable
private fun AuthenticationScreenBookModePreview() = PreviewTheme {
    FoldablePreviewContainer(isVerticalHinge = true, hingeThickness = 0.dp) { posture ->
        AuthenticationScreen(
            uiState = AuthenticationScreenUiState.Authentication(),
            pinState = rememberTextFieldState("1234"),
            snackbarHostState = remember { SnackbarHostState() },
            onBackClick = {},
            onNextClick = {},
            foldPosture = posture,
        )
    }
}

@Preview(
    name = "Book Mode (34dp Hinge)",
    group = "Foldable",
    device = Devices.FOLDABLE,
    showBackground = true,
)
@Composable
private fun AuthenticationScreenBookModePhysicalHingePreview() = PreviewTheme {
    FoldablePreviewContainer(isVerticalHinge = true, hingeThickness = 34.dp) { posture ->
        AuthenticationScreen(
            uiState = AuthenticationScreenUiState.Authentication(),
            pinState = rememberTextFieldState("1234"),
            snackbarHostState = remember { SnackbarHostState() },
            onBackClick = {},
            onNextClick = {},
            foldPosture = posture,
        )
    }
}

@Preview(
    name = "Tabletop - Book Landscape",
    group = "Foldable",
    device = "spec:width=852dp,height=804dp,dpi=390",
    showBackground = true,
)
@Preview(
    name = "Tabletop - Flip",
    group = "Foldable",
    device = "spec:width=412dp,height=915dp,dpi=420",
    showBackground = true,
)
@Composable
private fun AuthenticationScreenTabletopPreview() = PreviewTheme {
    FoldablePreviewContainer(isVerticalHinge = false, hingeThickness = 0.dp) { posture ->
        AuthenticationScreen(
            uiState = AuthenticationScreenUiState.Authentication(),
            pinState = rememberTextFieldState("1234"),
            snackbarHostState = remember { SnackbarHostState() },
            onBackClick = {},
            onNextClick = {},
            foldPosture = posture,
        )
    }
}

@Composable
private fun FoldablePreviewContainer(
    isVerticalHinge: Boolean,
    hingeThickness: Dp,
    content: @Composable (FoldPosture) -> Unit,
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val hingePx = with(density) { hingeThickness.toPx() }
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        val posture = if (isVerticalHinge) {
            val left = (widthPx - hingePx) / 2f
            FoldPosture.Book(
                hingeBounds = Rect(
                    left = left,
                    top = 0f,
                    right = left + hingePx,
                    bottom = heightPx,
                ),
            )
        } else {
            val top = (heightPx - hingePx) / 2f
            FoldPosture.Tabletop(
                hingeBounds = Rect(
                    left = 0f,
                    top = top,
                    right = widthPx,
                    bottom = top + hingePx,
                ),
            )
        }

        content(posture)

        val indicatorThickness = if (hingeThickness > 0.dp) hingeThickness else 2.dp
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .then(
                    if (isVerticalHinge) {
                        Modifier.fillMaxHeight().width(indicatorThickness)
                    } else {
                        Modifier.fillMaxWidth().height(indicatorThickness)
                    },
                )
                .background(PreviewHingeColor),
        )
    }
}
