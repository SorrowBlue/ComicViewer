/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.client

import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf

/**
 * Backend-specific handler for closing and sweeping pooled storage connections.
 */
interface StorageConnectionHandler {
    /**
     * Closes active and cached connections associated with [bookshelf].
     */
    suspend fun disconnect(bookshelf: Bookshelf)

    /**
     * Closes cached connections that currently have no active consumers.
     */
    suspend fun closeIdleConnections()
}
