/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.model.download

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId

/**
 * Lifecycle status of a book download task.
 */
enum class DownloadStatus {
    /** Waiting in the download queue. */
    QUEUED,

    /** Actively transferring bytes from remote storage. */
    DOWNLOADING,

    /** Completed and available for transparent offline reading. */
    COMPLETED,

    /** Failed during transfer; eligible for retry. */
    FAILED,

    /** Cancelled by the user; eligible for retry. */
    CANCELLED,
}

/**
 * Represents a download task linked to a source book in the `file` table.
 *
 * Volatile transfer progress fields are maintained in memory while a task is actively downloading
 * and are not persisted as separate database columns.
 *
 * @property bookshelfId Source bookshelf identifier.
 * @property filePath Path of the source book inside its bookshelf.
 * @property bookshelfName Display name of the source bookshelf from joined metadata.
 * @property fileName Display name of the source book.
 * @property parentPath Parent folder path of the source book.
 * @property isFolder Whether the source book is an image folder (`BookFolder`).
 * @property status Current [DownloadStatus].
 * @property bytesDownloaded Number of bytes written so far (in-memory during transfer).
 * @property totalBytes Persisted final size when completed, or expected bytes during transfer.
 * @property filesDownloaded Completed image count for a `BookFolder` (in-memory during transfer).
 * @property totalFiles Total image count for a `BookFolder` (in-memory during transfer).
 * @property totalPageCount Persisted total page count from the joined source file.
 * @property lastPageRead Zero-based last read page index from the joined source file.
 * @property lastReadTime Epoch milliseconds when the source book was last read.
 * @property lastModified Epoch milliseconds when the source file was last modified.
 * @property errorMessage Optional error summary when [status] is [DownloadStatus.FAILED].
 * @property createdAt Epoch milliseconds when the task was queued.
 */
data class DownloadTask(
    val bookshelfId: BookshelfId,
    val filePath: String,
    val bookshelfName: String = "",
    val fileName: String,
    val parentPath: String = "",
    val isFolder: Boolean,
    val status: DownloadStatus,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val filesDownloaded: Int = 0,
    val totalFiles: Int = 0,
    val totalPageCount: Int = 0,
    val lastPageRead: Int = 0,
    val lastReadTime: Long = 0L,
    val lastModified: Long = 0L,
    val errorMessage: String? = null,
    val createdAt: Long = 0L,
) {
    /**
     * Whether the linked source book has been read to completion.
     */
    val isReadCompleted: Boolean
        get() = totalPageCount > 0 && lastReadTime > 0L && lastPageRead + 1 >= totalPageCount
}
