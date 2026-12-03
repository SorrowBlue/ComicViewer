/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.smb.impl

import com.sorrowblue.comicviewer.data.storage.client.StorageConnectionHandler
import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding

@ContributesIntoSet(AppScope::class, binding = binding<StorageConnectionHandler>())
@Inject
internal class SmbStorageConnectionHandler(private val pool: SmbConnectionPool) :
    StorageConnectionHandler {
    override suspend fun disconnect(bookshelf: Bookshelf) {
        pool.disconnect(bookshelf)
    }

    override suspend fun closeIdleConnections() {
        pool.closeIdleConnections()
    }
}
