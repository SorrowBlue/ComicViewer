/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.repository.download

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import kotlinx.io.Source

/**
 * Local file system storage port for persisting downloaded comic books in app-private storage.
 */
interface DownloadFileStorage {

    /**
     * Returns the absolute root directory path where downloaded books are stored.
     */
    fun rootPath(): String

    /**
     * Resolves the sanitized destination path for a remote book under [rootPath].
     */
    fun resolveLocalPath(sourceBookshelfId: BookshelfId, sourcePath: String): String

    /**
     * Writes [source] to a temporary `.part` file and atomically moves it into [targetPath].
     *
     * @param targetPath Destination absolute file path.
     * @param source Input byte stream (closed by the caller or implementation).
     * @param onProgress Throttled callback invoked with cumulative bytes written.
     * @return Total bytes written.
     */
    suspend fun saveFileAtomically(
        targetPath: String,
        source: Source,
        onProgress: suspend (bytesWritten: Long) -> Unit = {},
    ): Long

    /**
     * Writes all image [entries] into a temporary `.part` directory and atomically moves it into
     * [targetPath].
     *
     * @param targetPath Destination absolute directory path.
     * @param entries Pairs of relative file name and lazy stream opener.
     * @param onProgress Callback invoked with completed file count, total file count, and bytes written.
     * @return Total bytes written across all entries.
     */
    suspend fun saveFolderAtomically(
        targetPath: String,
        entries: List<Pair<String, suspend () -> Source>>,
        onProgress: suspend (filesDone: Int, totalFiles: Int, bytesWritten: Long) -> Unit =
            { _, _, _ -> },
    ): Long

    /**
     * Returns `true` if a file or directory exists at [path].
     */
    suspend fun exists(path: String): Boolean

    /**
     * Returns the total byte size of the file or directory (recursively) at [path].
     */
    suspend fun fileSize(path: String): Long

    /**
     * Returns the total disk space in bytes currently used under [rootPath].
     */
    suspend fun totalUsedBytes(): Long

    /**
     * Deletes the file or directory at [targetPath] and prunes empty parent directories up to (but
     * not including) [rootPath].
     */
    suspend fun deletePathAndPruneEmptyParents(targetPath: String)

    /**
     * Deletes the directory containing all downloaded files belonging to [bookshelfId].
     */
    suspend fun deleteBookshelfDir(bookshelfId: BookshelfId)

    /**
     * Deletes all downloaded files and directories inside [rootPath].
     */
    suspend fun deleteAll()

    /**
     * Removes any orphaned `.part` temporary files or directories under [rootPath].
     */
    suspend fun cleanupOrphanedPartFiles()
}
