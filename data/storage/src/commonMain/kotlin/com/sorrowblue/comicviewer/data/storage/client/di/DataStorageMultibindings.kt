/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.client.di

import com.sorrowblue.comicviewer.data.storage.client.StorageConnectionHandler
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Multibinds

/**
 * Multibinding declarations contributed by storage backends to [AppScope].
 */
@ContributesTo(AppScope::class)
interface DataStorageMultibindings {
    /**
     * Optional set of backend-specific [StorageConnectionHandler] implementations.
     */
    @Multibinds(allowEmpty = true)
    val storageConnectionHandlers: Set<StorageConnectionHandler>
}
