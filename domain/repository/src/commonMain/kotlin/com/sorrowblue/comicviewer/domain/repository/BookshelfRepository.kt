/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.repository

import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfFolder
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.file.IFolder
import kotlinx.coroutines.flow.Flow

/**
 * Repository interface for managing [Bookshelf] entities.
 */
interface BookshelfRepository {
    /**
     * Result of persisting a bookshelf together with its root folder.
     *
     * @property bookshelf Persisted bookshelf including any database-assigned ID.
     * @property removedCacheKeys Thumbnail cache keys cleared after a root path change.
     */
    data class UpsertResult(val bookshelf: Bookshelf, val removedCacheKeys: List<String>)

    /**
     * Persists [bookshelf] and [rootFolder], clearing stale files when the root path changed.
     */
    suspend fun upsertBookshelf(bookshelf: Bookshelf, rootFolder: IFolder): UpsertResult?

    /**
     * Observes a single [Bookshelf] by its [bookshelfId].
     */
    fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?>

    /**
     * Observes paginated [BookshelfFolder] items.
     */
    fun pagingSource(pagingConfig: PagingConfig): Flow<PagingData<BookshelfFolder>>

    /**
     * Observes the list of all registered [Bookshelf] items.
     */
    fun allBookshelf(): Resource<Flow<List<Bookshelf>>, Resource.SystemError>

    /**
     * Updates the soft-deletion state [isDeleted] of the bookshelf identified by [bookshelfId].
     */
    suspend fun updateDeleted(bookshelfId: BookshelfId, isDeleted: Boolean)
}
