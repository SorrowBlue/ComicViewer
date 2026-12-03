/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.client.impl

import com.sorrowblue.comicviewer.data.storage.client.StorageConnectionHandler
import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.repository.storage.StorageConnectionManager
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
internal class StorageConnectionManagerImpl(private val handlers: Set<StorageConnectionHandler>) :
    StorageConnectionManager {
    override suspend fun disconnect(bookshelf: Bookshelf) {
        handlers.forEach { it.disconnect(bookshelf) }
    }

    override suspend fun closeIdleConnections() {
        handlers.forEach { it.closeIdleConnections() }
    }
}
