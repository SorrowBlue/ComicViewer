/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.framework.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Theme appearance mode used by [ComicTheme] on non-Android platforms.
 */
enum class ThemeMode {
    /** Follow the system theme setting. */
    System,

    /** Always use the dark color scheme. */
    Dark,

    /** Always use the light color scheme. */
    Light,
}

/**
 * CompositionLocal providing the active [ThemeMode] on non-Android platforms.
 */
val LocalThemeMode = staticCompositionLocalOf { ThemeMode.System }

@ReadOnlyComposable
@Composable
internal actual fun colorScheme(darkTheme: Boolean, dynamicColor: Boolean): ColorScheme =
    when (LocalThemeMode.current) {
        ThemeMode.System -> if (darkTheme) darkScheme else lightScheme
        ThemeMode.Dark -> darkScheme
        ThemeMode.Light -> lightScheme
    }
