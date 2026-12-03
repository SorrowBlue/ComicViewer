/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.client.impl

import com.sorrowblue.comicviewer.data.storage.client.StorageConnectionHandler
import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.bookshelf.SmbServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

class StorageConnectionManagerImplTest {

    @Test
    fun delegatesDisconnectAndCloseIdleToAllHandlers() = runTest {
        val handler1 = RecordingHandler()
        val handler2 = RecordingHandler()
        val manager = StorageConnectionManagerImpl(setOf(handler1, handler2))
        val bookshelf = SmbServer(
            id = BookshelfId(1),
            displayName = "NAS",
            host = "192.168.0.10",
            port = 445,
            auth = SmbServer.Auth.Guest,
        )

        manager.disconnect(bookshelf)
        manager.closeIdleConnections()

        assertEquals(listOf<Bookshelf>(bookshelf), handler1.disconnected)
        assertEquals(listOf<Bookshelf>(bookshelf), handler2.disconnected)
        assertEquals(1, handler1.closeIdleCount)
        assertEquals(1, handler2.closeIdleCount)
    }

    private class RecordingHandler : StorageConnectionHandler {
        val disconnected = mutableListOf<Bookshelf>()
        var closeIdleCount: Int = 0
            private set

        override suspend fun disconnect(bookshelf: Bookshelf) {
            disconnected += bookshelf
        }

        override suspend fun closeIdleConnections() {
            closeIdleCount++
        }
    }
}
