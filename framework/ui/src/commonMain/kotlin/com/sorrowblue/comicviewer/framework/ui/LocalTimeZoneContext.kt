/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.framework.ui

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.datetime.TimeZoneContext

/**
 * CompositionLocal providing the [TimeZoneContext] used for formatting timestamps in the UI.
 */
val LocalTimeZoneContext = staticCompositionLocalOf<TimeZoneContext> {
    TimeZoneContext.System
}
