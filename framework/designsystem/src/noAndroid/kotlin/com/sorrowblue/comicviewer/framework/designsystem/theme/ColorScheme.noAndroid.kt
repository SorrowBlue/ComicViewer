/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.framework.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable

@ReadOnlyComposable
@Composable
internal actual fun colorScheme(darkTheme: Boolean, dynamicColor: Boolean): ColorScheme =
    when (LocalThemeMode.current) {
        ThemeMode.System -> if (darkTheme) darkScheme else lightScheme
        ThemeMode.Dark -> darkScheme
        ThemeMode.Light -> lightScheme
    }
