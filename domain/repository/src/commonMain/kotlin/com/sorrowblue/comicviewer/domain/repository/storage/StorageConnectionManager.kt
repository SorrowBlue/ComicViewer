/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.repository.storage

import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf

/**
 * Coordinates lifecycle operations for active storage client connections.
 */
interface StorageConnectionManager {
    /**
     * Closes active and cached connections associated with [bookshelf].
     */
    suspend fun disconnect(bookshelf: Bookshelf)

    /**
     * Closes cached connections that currently have no active consumers.
     */
    suspend fun closeIdleConnections()
}
