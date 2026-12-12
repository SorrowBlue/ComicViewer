/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.DialogSceneStrategy
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.file.PathString
import com.sorrowblue.comicviewer.feature.book.menu.BookMenuScreenRoot
import com.sorrowblue.comicviewer.framework.navigation.NavigationEntry
import com.sorrowblue.comicviewer.framework.navigation.Navigator
import kotlinx.serialization.Serializable

@Serializable
internal data class BookMenuNavKey(
    val bookshelfId: BookshelfId,
    val path: PathString,
    val totalPageCount: Int = 0,
) : NavKey

@NavigationEntry
context(scope: EntryProviderScope<NavKey>)
internal fun bookMenuNavEntry(navigator: Navigator) {
    scope.entry<BookMenuNavKey>(metadata = DialogSceneStrategy.dialog()) {
        BookMenuScreenRoot(
            bookshelfId = it.bookshelfId,
            path = it.path,
            totalPageCount = it.totalPageCount,
            onDismissRequest = navigator::goBack,
        )
    }
}
