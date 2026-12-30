/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.database.impl

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import com.sorrowblue.comicviewer.data.database.dao.BookshelfDao
import com.sorrowblue.comicviewer.data.database.dao.DownloadTaskDao
import com.sorrowblue.comicviewer.data.database.dao.FileDao
import com.sorrowblue.comicviewer.data.database.entity.download.DownloadTaskEntity
import com.sorrowblue.comicviewer.data.database.entity.download.DownloadTaskWithFileEntity
import com.sorrowblue.comicviewer.data.database.entity.file.FileEntity
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.common.IoDispatcher
import com.sorrowblue.comicviewer.domain.model.download.DownloadStatus
import com.sorrowblue.comicviewer.domain.model.download.DownloadTask
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.Folder
import com.sorrowblue.comicviewer.domain.repository.DownloadRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

@SingleIn(AppScope::class)
@Inject
@ContributesBinding(AppScope::class)
internal class DownloadRepositoryImpl(
    private val downloadTaskDao: DownloadTaskDao,
    private val bookshelfDao: BookshelfDao,
    private val fileDao: FileDao,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : DownloadRepository {

    private val progressFlow = MutableStateFlow<Map<TaskKey, TransferProgress>>(emptyMap())

    override fun observeAll(): Flow<List<DownloadTask>> = combine(
        downloadTaskDao.observeAll(),
        progressFlow,
    ) { list, progressMap ->
        list.map { entity -> entity.toModel().mergeProgress(progressMap) }
    }.flowOn(dispatcher)

    override fun observeByBookshelf(bookshelfId: BookshelfId): Flow<List<DownloadTask>> = combine(
        downloadTaskDao.observeByBookshelf(bookshelfId.value),
        progressFlow,
    ) { list, progressMap ->
        list.map { entity -> entity.toModel().mergeProgress(progressMap) }
    }.flowOn(dispatcher)

    override fun observeBySource(bookshelfId: BookshelfId, filePath: String): Flow<DownloadTask?> =
        combine(
            downloadTaskDao.observeBySource(bookshelfId.value, filePath),
            progressFlow,
        ) { entity, progressMap ->
            entity?.toModel()?.mergeProgress(progressMap)
        }.flowOn(dispatcher)

    override suspend fun findBySource(bookshelfId: BookshelfId, filePath: String): DownloadTask? =
        withContext(dispatcher) {
            downloadTaskDao.findBySource(bookshelfId.value, filePath)?.toModel()
                ?.mergeProgress(progressFlow.value)
        }

    override suspend fun findCompletedBySource(
        bookshelfId: BookshelfId,
        filePath: String,
    ): DownloadTask? = withContext(dispatcher) {
        downloadTaskDao.findCompletedBySource(bookshelfId.value, filePath)?.toModel()
    }

    override suspend fun findNextQueued(): DownloadTask? = withContext(dispatcher) {
        downloadTaskDao.findNextQueued()?.toModel()
    }

    override suspend fun findByStatuses(statuses: Set<DownloadStatus>): List<DownloadTask> =
        withContext(dispatcher) {
            if (statuses.isEmpty()) {
                emptyList()
            } else {
                val progressMap = progressFlow.value
                downloadTaskDao.findByStatuses(statuses.map(DownloadStatus::name))
                    .map(DownloadTaskWithFileEntity::toModel)
                    .map { it.mergeProgress(progressMap) }
            }
        }

    override suspend fun findCompletedReadTasks(): List<DownloadTask> = withContext(dispatcher) {
        downloadTaskDao.findCompletedReadTasks().map(DownloadTaskWithFileEntity::toModel)
    }

    override suspend fun ensureSourceFilesExist(
        bookshelfId: BookshelfId,
        books: List<Book>,
        ancestorFolders: List<Folder>,
    ) {
        if (books.isEmpty() && ancestorFolders.isEmpty()) return
        withContext(dispatcher) {
            bookshelfDao.database.useWriterConnection { transactor ->
                transactor.immediateTransaction {
                    val existingRoot = fileDao.findRootFile(bookshelfId.value)
                    val normalizedRoot = existingRoot?.path?.trimEnd('/', '\\').orEmpty()
                    var hasRoot = existingRoot != null
                    ancestorFolders.forEach { folder ->
                        if (shouldSkipAncestorFolder(folder, normalizedRoot, hasRoot)) {
                            return@forEach
                        }
                        val altPath = if (folder.path.endsWith('/')) {
                            folder.path.trimEnd('/')
                        } else {
                            "${folder.path}/"
                        }
                        val existsSame = fileDao.find(bookshelfId.value, folder.path) != null
                        val existsAlt = altPath.isNotEmpty() &&
                            altPath != folder.path &&
                            fileDao.find(bookshelfId.value, altPath) != null
                        if (!existsSame && !existsAlt) {
                            val _ = fileDao.upsert(FileEntity.fromModel(folder))
                            if (folder.parent.isEmpty()) {
                                hasRoot = true
                            }
                        }
                    }
                    books.forEach { book ->
                        if (fileDao.find(bookshelfId.value, book.path) == null) {
                            val _ = fileDao.upsert(FileEntity.fromModel(book))
                        }
                    }
                }
            }
        }
    }

    override suspend fun upsert(task: DownloadTask) {
        withContext(dispatcher) {
            downloadTaskDao.upsert(DownloadTaskEntity.fromModel(task))
        }
    }

    override suspend fun upsertAll(tasks: List<DownloadTask>) {
        if (tasks.isEmpty()) return
        withContext(dispatcher) {
            downloadTaskDao.upsertAll(tasks.map(DownloadTaskEntity::fromModel))
        }
    }

    override suspend fun updateStatus(
        bookshelfId: BookshelfId,
        filePath: String,
        status: DownloadStatus,
        errorMessage: String?,
    ) {
        withContext(dispatcher) {
            downloadTaskDao.updateStatus(
                bookshelfId = bookshelfId.value,
                filePath = filePath,
                status = status.name,
                errorMessage = errorMessage,
            )
            if (status != DownloadStatus.DOWNLOADING) {
                clearProgress(bookshelfId, filePath)
            }
        }
    }

    override suspend fun markCompleted(bookshelfId: BookshelfId, filePath: String, size: Long) {
        withContext(dispatcher) {
            downloadTaskDao.markCompleted(
                bookshelfId = bookshelfId.value,
                filePath = filePath,
                size = size,
            )
            clearProgress(bookshelfId, filePath)
        }
    }

    override suspend fun updateProgress(
        bookshelfId: BookshelfId,
        filePath: String,
        bytesDownloaded: Long,
        totalBytes: Long,
        filesDownloaded: Int,
        totalFiles: Int,
    ) {
        val key = TaskKey(bookshelfId, filePath)
        val progress = TransferProgress(
            bytesDownloaded = bytesDownloaded,
            totalBytes = totalBytes,
            filesDownloaded = filesDownloaded,
            totalFiles = totalFiles,
        )
        progressFlow.update { current -> current + (key to progress) }
    }

    override suspend fun resetDownloadingToQueued(): Int = withContext(dispatcher) {
        progressFlow.value = emptyMap()
        downloadTaskDao.resetDownloadingToQueued()
    }

    override suspend fun deleteBySource(bookshelfId: BookshelfId, filePath: String) {
        withContext(dispatcher) {
            clearProgress(bookshelfId, filePath)
            downloadTaskDao.deleteBySource(bookshelfId.value, filePath)
        }
    }

    override suspend fun deleteByBookshelf(bookshelfId: BookshelfId) {
        withContext(dispatcher) {
            progressFlow.update { current ->
                current.filterKeys { it.bookshelfId != bookshelfId }
            }
            downloadTaskDao.deleteByBookshelf(bookshelfId.value)
        }
    }

    override suspend fun deleteAll() {
        withContext(dispatcher) {
            progressFlow.value = emptyMap()
            downloadTaskDao.deleteAll()
        }
    }

    private fun shouldSkipAncestorFolder(
        folder: Folder,
        normalizedRoot: String,
        hasRoot: Boolean,
    ): Boolean {
        if (hasRoot && folder.parent.isEmpty()) {
            return true
        }
        if (normalizedRoot.isEmpty()) {
            return false
        }
        val normalizedFolder = folder.path.trimEnd('/', '\\')
        return normalizedFolder.isEmpty() ||
            normalizedFolder == normalizedRoot ||
            normalizedRoot.startsWith("$normalizedFolder/") ||
            normalizedRoot.startsWith("$normalizedFolder\\")
    }

    private fun clearProgress(bookshelfId: BookshelfId, filePath: String) {
        val key = TaskKey(bookshelfId, filePath)
        progressFlow.update { current ->
            if (key in current) current - key else current
        }
    }

    private fun DownloadTask.mergeProgress(
        progressMap: Map<TaskKey, TransferProgress>,
    ): DownloadTask {
        if (status != DownloadStatus.DOWNLOADING) return this
        val progress = progressMap[TaskKey(bookshelfId, filePath)] ?: return this
        return copy(
            bytesDownloaded = progress.bytesDownloaded,
            totalBytes = maxOf(progress.totalBytes, totalBytes),
            filesDownloaded = progress.filesDownloaded,
            totalFiles = progress.totalFiles,
        )
    }

    private data class TaskKey(val bookshelfId: BookshelfId, val filePath: String)

    private data class TransferProgress(
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val filesDownloaded: Int,
        val totalFiles: Int,
    )
}
