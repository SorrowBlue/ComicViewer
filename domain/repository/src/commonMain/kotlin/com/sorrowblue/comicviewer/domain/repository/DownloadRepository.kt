/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.repository

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.download.DownloadStatus
import com.sorrowblue.comicviewer.domain.model.download.DownloadTask
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.Folder
import kotlinx.coroutines.flow.Flow

/**
 * Repository for managing download tasks linked to entries in the `file` table.
 */
interface DownloadRepository {

    /**
     * Observes all download tasks for non-deleted bookshelves ordered by newest first,
     * merged with in-memory progress updates for actively downloading tasks.
     */
    fun observeAll(): Flow<List<DownloadTask>>

    /**
     * Observes all download tasks belonging to [bookshelfId] ordered by newest first,
     * merged with in-memory progress updates for actively downloading tasks.
     */
    fun observeByBookshelf(bookshelfId: BookshelfId): Flow<List<DownloadTask>>

    /**
     * Observes the download task for the specified source book coordinates,
     * merged with in-memory progress updates while downloading.
     */
    fun observeBySource(bookshelfId: BookshelfId, filePath: String): Flow<DownloadTask?>

    /**
     * Finds the download task for the specified source book coordinates, or `null` if absent.
     */
    suspend fun findBySource(bookshelfId: BookshelfId, filePath: String): DownloadTask?

    /**
     * Finds a completed download task for the specified source book coordinates, or `null` if none.
     */
    suspend fun findCompletedBySource(bookshelfId: BookshelfId, filePath: String): DownloadTask?

    /**
     * Returns the oldest queued download task, or `null` if the queue is empty.
     */
    suspend fun findNextQueued(): DownloadTask?

    /**
     * Returns all download tasks whose status is in [statuses], ordered oldest first.
     */
    suspend fun findByStatuses(statuses: Set<DownloadStatus>): List<DownloadTask>

    /**
     * Returns all completed download tasks whose source books have been read to completion.
     */
    suspend fun findCompletedReadTasks(): List<DownloadTask>

    /**
     * Inserts missing [ancestorFolders] and [books] into the `file` table for [bookshelfId]
     * without overwriting existing rows or reading progress.
     */
    suspend fun ensureSourceFilesExist(
        bookshelfId: BookshelfId,
        books: List<Book>,
        ancestorFolders: List<Folder>,
    )

    /**
     * Inserts or updates a single download [task].
     */
    suspend fun upsert(task: DownloadTask)

    /**
     * Inserts or updates multiple download [tasks].
     */
    suspend fun upsertAll(tasks: List<DownloadTask>)

    /**
     * Updates the [status] and optional [errorMessage] for a task.
     */
    suspend fun updateStatus(
        bookshelfId: BookshelfId,
        filePath: String,
        status: DownloadStatus,
        errorMessage: String? = null,
    )

    /**
     * Marks a task as [DownloadStatus.COMPLETED] with its finalized local [size] and clears any
     * error message and in-memory progress state.
     */
    suspend fun markCompleted(bookshelfId: BookshelfId, filePath: String, size: Long)

    /**
     * Updates volatile transfer progress counters in memory only without writing to the database.
     */
    suspend fun updateProgress(
        bookshelfId: BookshelfId,
        filePath: String,
        bytesDownloaded: Long,
        totalBytes: Long,
        filesDownloaded: Int,
        totalFiles: Int,
    )

    /**
     * Resets any download tasks currently in [DownloadStatus.DOWNLOADING] back to
     * [DownloadStatus.QUEUED] and clears in-memory progress state, returning the number of rows
     * updated.
     */
    suspend fun resetDownloadingToQueued(): Int

    /**
     * Deletes the download task matching the given source book coordinates.
     */
    suspend fun deleteBySource(bookshelfId: BookshelfId, filePath: String)

    /**
     * Deletes all download tasks belonging to [bookshelfId].
     */
    suspend fun deleteByBookshelf(bookshelfId: BookshelfId)

    /**
     * Deletes all download tasks.
     */
    suspend fun deleteAll()
}
