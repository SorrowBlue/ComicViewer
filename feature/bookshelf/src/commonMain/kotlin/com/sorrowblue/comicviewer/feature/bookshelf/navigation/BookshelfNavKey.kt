/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.bookshelf.navigation

import androidx.compose.material3.adaptive.navigation3.SupportingPaneSceneStrategy
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.metadata
import com.sorrowblue.comicviewer.feature.book.nav.BookNavKey
import com.sorrowblue.comicviewer.feature.bookshelf.BookshelfScreenRoot
import com.sorrowblue.comicviewer.feature.bookshelf.nav.BookshelfInfoNavKey
import com.sorrowblue.comicviewer.feature.folder.nav.FolderNavKey
import com.sorrowblue.comicviewer.feature.settings.nav.SettingsNavKey
import com.sorrowblue.comicviewer.framework.designsystem.icon.ComicIcons
import com.sorrowblue.comicviewer.framework.designsystem.icon.composeicons.Shelves
import com.sorrowblue.comicviewer.framework.navigation.NavigationEntry
import com.sorrowblue.comicviewer.framework.navigation.NavigationKey
import com.sorrowblue.comicviewer.framework.navigation.Navigator
import com.sorrowblue.comicviewer.framework.ui.adaptive.navigationSuite
import com.sorrowblue.comicviewer.framework.ui.animation.transitionMaterialFadeThrough
import comicviewer.feature.bookshelf.generated.resources.Res
import comicviewer.feature.bookshelf.generated.resources.bookshelf_label_bookshelf
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.binding
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource

@ContributesIntoSet(AppScope::class, binding = binding<NavigationKey>())
@Serializable
internal data object BookshelfNavKey : NavigationKey {
    override val title
        @Composable
        get() = stringResource(Res.string.bookshelf_label_bookshelf)

    override val icon get() = ComicIcons.Shelves

    override val order get() = 1
}

@NavigationEntry
context(scope: EntryProviderScope<NavKey>)
internal fun bookshelfNavEntry(navigator: Navigator) {
    scope.entry<BookshelfNavKey>(
        metadata = metadata {
            transitionMaterialFadeThrough()
            navigationSuite()
        } + SupportingPaneSceneStrategy.mainPane("Bookshelf"),
    ) {
        BookshelfScreenRoot(
            onSettingsClick = dropUnlessResumed {
                navigator.navigate(SettingsNavKey)
            },
            onBookshelfClick = dropUnlessResumed { id, path ->
                navigator.navigate(FolderNavKey(id, path, showSearch = true))
            },
            onBookshelfInfoClick = dropUnlessResumed { bookshelfFolder ->
                navigator.popNavigate<BookshelfInfoNavKey>(
                    BookshelfInfoNavKey(bookshelfFolder.bookshelf.id),
                )
            },
            onOpenDownloadedBookClick = dropUnlessResumed { task ->
                navigator.navigate(
                    BookNavKey(
                        bookshelfId = task.bookshelfId,
                        path = task.filePath,
                        name = task.fileName,
                    ),
                )
            },
        )
    }
}
