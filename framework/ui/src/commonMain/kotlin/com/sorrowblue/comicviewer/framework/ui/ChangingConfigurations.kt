/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.framework.ui

import androidx.compose.runtime.Composable

/**
 * Returns a callback reporting whether the host is currently being recreated due to a
 * configuration change (for example, screen rotation or foldable posture transition on Android).
 */
@Composable
expect fun rememberIsChangingConfigurations(): () -> Boolean
