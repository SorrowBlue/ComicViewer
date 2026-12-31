/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book.nav

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Navigation key for opening a book received via an external Android intent URI.
 *
 * @property uri String representation of the received content or file URI.
 */
@Serializable
data class ReceiveBookNavKey(val uri: String) : NavKey
