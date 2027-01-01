/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.authentication.section

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sorrowblue.comicviewer.feature.authentication.AuthenticationScreenUiState
import com.sorrowblue.comicviewer.framework.designsystem.icon.ComicIcons
import com.sorrowblue.comicviewer.framework.designsystem.icon.Launcher
import com.sorrowblue.comicviewer.framework.designsystem.theme.ComicTheme

private val DefaultIconSize = 80.dp
private val CompactIconSize = 56.dp

@Composable
internal fun AuthenticationRowContents(
    uiState: AuthenticationScreenUiState,
    pinState: TextFieldState,
    onBackClick: () -> Unit,
    onNextClick: () -> Unit,
    modifier: Modifier = Modifier,
    leftWeight: Float = 1f,
    rightWeight: Float = 1f,
    centerSpacing: Dp = 0.dp,
) {
    Column(modifier = modifier) {
        AuthenticationBackButton(
            uiState = uiState,
            onBackClick = onBackClick,
        )
        Row(modifier = Modifier.weight(1f)) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(leftWeight)
                    .fillMaxHeight(),
            ) {
                AuthenticationBrandHeader(
                    uiState = uiState,
                    iconSize = DefaultIconSize,
                )
            }
            if (centerSpacing > 0.dp) {
                Spacer(Modifier.width(centerSpacing))
            }
            InputContents(
                uiState = uiState,
                pinState = pinState,
                onNextClick = onNextClick,
                modifier = Modifier
                    .weight(rightWeight)
                    .align(Alignment.CenterVertically),
            )
        }
    }
}

@Composable
internal fun AuthenticationColumnContents(
    uiState: AuthenticationScreenUiState,
    pinState: TextFieldState,
    onBackClick: () -> Unit,
    onNextClick: () -> Unit,
    modifier: Modifier = Modifier,
    isCompactHeight: Boolean = false,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AuthenticationBackButton(
            uiState = uiState,
            onBackClick = onBackClick,
            modifier = Modifier.align(Alignment.Start),
        )
        if (isCompactHeight) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                AuthenticationBrandHeader(
                    uiState = uiState,
                    iconSize = CompactIconSize,
                )
                Spacer(Modifier.size(ComicTheme.dimension.padding))
                InputContents(
                    uiState = uiState,
                    pinState = pinState,
                    onNextClick = onNextClick,
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.weight(1f))
                AuthenticationBrandHeader(
                    uiState = uiState,
                    iconSize = DefaultIconSize,
                )
                Spacer(Modifier.size(ComicTheme.dimension.padding * 2))
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                InputContents(
                    uiState = uiState,
                    pinState = pinState,
                    onNextClick = onNextClick,
                )
            }
        }
    }
}

@Composable
private fun AuthenticationBackButton(
    uiState: AuthenticationScreenUiState,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(
        onClick = onBackClick,
        modifier = modifier,
    ) {
        if (uiState is AuthenticationScreenUiState.Authentication) {
            Icon(imageVector = ComicIcons.Close, contentDescription = null)
        } else {
            Icon(imageVector = ComicIcons.ArrowBack, contentDescription = null)
        }
    }
}

@Composable
private fun AuthenticationBrandHeader(
    uiState: AuthenticationScreenUiState,
    iconSize: Dp,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            imageVector = ComicIcons.Launcher,
            contentDescription = null,
            modifier = Modifier.size(iconSize),
        )
        Spacer(Modifier.size(ComicTheme.dimension.padding))
        Text(
            text = when (uiState) {
                is AuthenticationScreenUiState.Authentication -> ""
                is AuthenticationScreenUiState.Change -> "PINを変更"
                is AuthenticationScreenUiState.Erase -> "PINを削除"
                is AuthenticationScreenUiState.Register -> "PINを登録"
            },
            style = ComicTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
    }
}
