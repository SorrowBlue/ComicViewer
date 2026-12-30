/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.database.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import com.sorrowblue.comicviewer.data.database.entity.download.DownloadTaskEntity
import com.sorrowblue.comicviewer.data.database.entity.download.DownloadTaskWithFileEntity
import kotlinx.coroutines.flow.Flow

private const val SelectJoinQuery = """
    SELECT
        dt.bookshelf_id,
        dt.file_path,
        b.display_name AS bookshelf_name,
        f.name AS file_name,
        f.parent AS parent_path,
        f.file_type,
        dt.status,
        dt.size,
        f.total_page_count,
        f.last_read_page,
        f.last_read,
        f.last_modified,
        dt.error_message,
        dt.created_at
    FROM download_task dt
    INNER JOIN file f ON dt.bookshelf_id = f.bookshelf_id AND dt.file_path = f.path
    INNER JOIN bookshelf b ON dt.bookshelf_id = b.id
    WHERE b.deleted = 0
"""

@Dao
internal interface DownloadTaskDao {

    @Query("$SelectJoinQuery ORDER BY dt.created_at DESC")
    fun observeAll(): Flow<List<DownloadTaskWithFileEntity>>

    @Query("$SelectJoinQuery AND dt.bookshelf_id = :bookshelfId ORDER BY dt.created_at DESC")
    fun observeByBookshelf(bookshelfId: Int): Flow<List<DownloadTaskWithFileEntity>>

    @Query(
        "$SelectJoinQuery AND dt.bookshelf_id = :bookshelfId AND dt.file_path = :filePath LIMIT 1",
    )
    fun observeBySource(bookshelfId: Int, filePath: String): Flow<DownloadTaskWithFileEntity?>

    @Query(
        "$SelectJoinQuery AND dt.bookshelf_id = :bookshelfId AND dt.file_path = :filePath LIMIT 1",
    )
    suspend fun findBySource(bookshelfId: Int, filePath: String): DownloadTaskWithFileEntity?

    @Query(
        "$SelectJoinQuery AND dt.bookshelf_id = :bookshelfId AND dt.file_path = :filePath AND dt.status = 'COMPLETED' LIMIT 1",
    )
    suspend fun findCompletedBySource(
        bookshelfId: Int,
        filePath: String,
    ): DownloadTaskWithFileEntity?

    @Query("$SelectJoinQuery AND dt.status = 'QUEUED' ORDER BY dt.created_at ASC LIMIT 1")
    suspend fun findNextQueued(): DownloadTaskWithFileEntity?

    @Query("$SelectJoinQuery AND dt.status IN (:statuses) ORDER BY dt.created_at ASC")
    suspend fun findByStatuses(statuses: List<String>): List<DownloadTaskWithFileEntity>

    @Query(
        """
        $SelectJoinQuery
          AND dt.status = 'COMPLETED'
          AND f.total_page_count > 0
          AND f.last_read > 0
          AND (f.last_read_page + 1) >= f.total_page_count
        ORDER BY dt.created_at DESC
        """,
    )
    suspend fun findCompletedReadTasks(): List<DownloadTaskWithFileEntity>

    @Upsert
    suspend fun upsert(entity: DownloadTaskEntity)

    @Upsert
    suspend fun upsertAll(entities: List<DownloadTaskEntity>)

    @Query(
        """
        UPDATE download_task
        SET status = :status, error_message = :errorMessage
        WHERE bookshelf_id = :bookshelfId AND file_path = :filePath
        """,
    )
    suspend fun updateStatus(
        bookshelfId: Int,
        filePath: String,
        status: String,
        errorMessage: String?,
    )

    @Query(
        """
        UPDATE download_task
        SET status = 'COMPLETED', size = :size, error_message = NULL
        WHERE bookshelf_id = :bookshelfId AND file_path = :filePath
        """,
    )
    suspend fun markCompleted(bookshelfId: Int, filePath: String, size: Long)

    @Query("UPDATE download_task SET status = 'QUEUED' WHERE status = 'DOWNLOADING'")
    suspend fun resetDownloadingToQueued(): Int

    @Query("DELETE FROM download_task WHERE bookshelf_id = :bookshelfId AND file_path = :filePath")
    suspend fun deleteBySource(bookshelfId: Int, filePath: String)

    @Query("DELETE FROM download_task WHERE bookshelf_id = :bookshelfId")
    suspend fun deleteByBookshelf(bookshelfId: Int)

    @Query("DELETE FROM download_task")
    suspend fun deleteAll()
}
