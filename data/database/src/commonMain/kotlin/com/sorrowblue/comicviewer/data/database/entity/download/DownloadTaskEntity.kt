/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.database.entity.download

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import com.sorrowblue.comicviewer.data.database.entity.file.FileEntity
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.download.DownloadStatus
import com.sorrowblue.comicviewer.domain.model.download.DownloadTask

@Entity(
    tableName = "download_task",
    primaryKeys = [DownloadTaskEntity.BookshelfId, DownloadTaskEntity.FilePath],
    foreignKeys = [
        ForeignKey(
            entity = FileEntity::class,
            parentColumns = [FileEntity.BookshelfId, FileEntity.PATH],
            childColumns = [DownloadTaskEntity.BookshelfId, DownloadTaskEntity.FilePath],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = [DownloadTaskEntity.FilePath, DownloadTaskEntity.BookshelfId]),
        Index(value = [DownloadTaskEntity.Status, DownloadTaskEntity.CreatedAt]),
    ],
)
internal data class DownloadTaskEntity(
    @ColumnInfo(BookshelfId) val bookshelfId: Int,
    @ColumnInfo(FilePath) val filePath: String,
    @ColumnInfo(Status) val status: String,
    @ColumnInfo("size") val size: Long,
    @ColumnInfo("error_message") val errorMessage: String?,
    @ColumnInfo(CreatedAt) val createdAt: Long,
) {
    companion object {
        const val BookshelfId = "bookshelf_id"
        const val FilePath = "file_path"
        const val Status = "status"
        const val CreatedAt = "created_at"

        fun fromModel(model: DownloadTask) = DownloadTaskEntity(
            bookshelfId = model.bookshelfId.value,
            filePath = model.filePath,
            status = model.status.name,
            size = model.totalBytes,
            errorMessage = model.errorMessage,
            createdAt = model.createdAt,
        )
    }
}

internal data class DownloadTaskWithFileEntity(
    @ColumnInfo("bookshelf_id") val bookshelfId: Int,
    @ColumnInfo("file_path") val filePath: String,
    @ColumnInfo("bookshelf_name") val bookshelfName: String,
    @ColumnInfo("file_name") val fileName: String,
    @ColumnInfo("parent_path") val parentPath: String,
    @ColumnInfo("file_type") val fileType: FileEntity.Type,
    @ColumnInfo("status") val status: String,
    @ColumnInfo("size") val size: Long,
    @ColumnInfo("total_page_count") val totalPageCount: Int,
    @ColumnInfo("last_read_page") val lastPageRead: Int,
    @ColumnInfo("last_read") val lastReadTime: Long,
    @ColumnInfo("last_modified") val lastModified: Long,
    @ColumnInfo("error_message") val errorMessage: String?,
    @ColumnInfo("created_at") val createdAt: Long,
) {
    fun toModel(): DownloadTask = DownloadTask(
        bookshelfId = BookshelfId(bookshelfId),
        filePath = filePath,
        bookshelfName = bookshelfName,
        fileName = fileName,
        parentPath = parentPath,
        isFolder = fileType == FileEntity.Type.IMAGE_FOLDER,
        status = DownloadStatus.valueOf(status),
        totalBytes = size,
        totalPageCount = totalPageCount,
        lastPageRead = lastPageRead,
        lastReadTime = lastReadTime,
        lastModified = lastModified,
        errorMessage = errorMessage,
        createdAt = createdAt,
    )
}
