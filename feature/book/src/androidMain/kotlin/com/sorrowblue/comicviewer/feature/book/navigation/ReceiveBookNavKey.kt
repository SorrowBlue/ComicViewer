/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.ui.NavDisplay
import com.sorrowblue.comicviewer.feature.book.receive.ReceiveBookScreenRoot
import com.sorrowblue.comicviewer.feature.settings.nav.SettingsNavKey
import com.sorrowblue.comicviewer.framework.navigation.NavigationEntry
import com.sorrowblue.comicviewer.framework.navigation.Navigator
import com.sorrowblue.comicviewer.framework.ui.animation.transitionMaterialSharedAxisZ
import kotlinx.serialization.Serializable

@Serializable
data class ReceiveBookNavKey(val uri: String) : NavKey

@NavigationEntry
context(scope: EntryProviderScope<NavKey>)
internal fun receiveBookNavEntry(navigator: Navigator) {
    scope.entry<ReceiveBookNavKey>(metadata = NavDisplay.transitionMaterialSharedAxisZ()) {
        ReceiveBookScreenRoot(
            uri = it.uri,
            onBackClick = navigator::goBack,
            onSettingsClick = { navigator.navigate(SettingsNavKey) },
            onContainerLongClick = { book ->
                navigator.navigate(
                    BookMenuNavKey(
                        bookshelfId = book.bookshelfId,
                        path = book.path,
                        totalPageCount = book.totalPageCount,
                    ),
                )
            },
        )
    }
}
