/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.download

import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.download.DownloadStatus
import com.sorrowblue.comicviewer.domain.model.download.DownloadTask
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.BookFolder
import com.sorrowblue.comicviewer.domain.model.file.SUPPORTED_IMAGE
import com.sorrowblue.comicviewer.domain.model.file.extension
import com.sorrowblue.comicviewer.domain.repository.BookshelfRepository
import com.sorrowblue.comicviewer.domain.repository.DownloadRepository
import com.sorrowblue.comicviewer.domain.repository.FileRepository
import com.sorrowblue.comicviewer.domain.repository.SettingsRepository
import com.sorrowblue.comicviewer.domain.repository.download.DownloadFileStorage
import com.sorrowblue.comicviewer.domain.repository.storage.RemoteStorageClient
import com.sorrowblue.comicviewer.domain.usecase.OneShotUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.io.Source
import logcat.LogPriority
import logcat.asLog
import logcat.logcat

/**
 * Drains all queued download tasks sequentially, persisting files atomically into app-private
 * storage so transparent offline reading can resolve them from the source bookshelf entries.
 */
abstract class ExecuteDownloadQueueUseCase :
    OneShotUseCase<ExecuteDownloadQueueUseCase.Request, Unit, Unit>() {

    /**
     * Callback hooks invoked while draining the queue.
     *
     * @property onProgress Invoked with throttled progress updates for the active task.
     * @property onTaskCompleted Invoked after a task finishes and is marked completed in DB.
     * @property onTaskFailed Invoked when a task fails with an error before moving to the next task.
     */
    class Request(
        val onProgress: suspend (DownloadTask) -> Unit = {},
        val onTaskCompleted: suspend (DownloadTask) -> Unit = {},
        val onTaskFailed: suspend (DownloadTask, Throwable) -> Unit = { _, _ -> },
    )
}

@ContributesBinding(AppScope::class)
internal class ExecuteDownloadQueueUseCaseImpl(
    private val bookshelfRepository: BookshelfRepository,
    private val fileRepository: FileRepository,
    private val settingsRepository: SettingsRepository,
    private val remoteStorageClientFactory: RemoteStorageClient.Factory,
    private val downloadRepository: DownloadRepository,
    private val downloadFileStorage: DownloadFileStorage,
    private val clock: Clock,
) : ExecuteDownloadQueueUseCase() {

    @Inject
    constructor(
        bookshelfRepository: BookshelfRepository,
        fileRepository: FileRepository,
        settingsRepository: SettingsRepository,
        remoteStorageClientFactory: RemoteStorageClient.Factory,
        downloadRepository: DownloadRepository,
        downloadFileStorage: DownloadFileStorage,
    ) : this(
        bookshelfRepository = bookshelfRepository,
        fileRepository = fileRepository,
        settingsRepository = settingsRepository,
        remoteStorageClientFactory = remoteStorageClientFactory,
        downloadRepository = downloadRepository,
        downloadFileStorage = downloadFileStorage,
        clock = Clock.System,
    )

    @Suppress("TooGenericExceptionCaught")
    override suspend fun run(request: Request): Resource<Unit, Unit> {
        val _ = downloadRepository.resetDownloadingToQueued()
        downloadFileStorage.cleanupOrphanedPartFiles()
        var task = downloadRepository.findNextQueued()
        while (task != null) {
            try {
                executeSingleTask(task, request)
            } catch (ce: CancellationException) {
                val currentStatus = withContext(NonCancellable) {
                    downloadRepository.findBySource(task.bookshelfId, task.filePath)?.status
                }
                if (currentStatus != DownloadStatus.CANCELLED) {
                    withContext(NonCancellable) {
                        downloadRepository.updateStatus(
                            bookshelfId = task.bookshelfId,
                            filePath = task.filePath,
                            status = DownloadStatus.CANCELLED,
                        )
                    }
                    throw ce
                }
            } catch (e: Throwable) {
                logcat(LogPriority.ERROR) { e.asLog() }
                val message = e.message ?: e::class.simpleName
                withContext(NonCancellable) {
                    downloadRepository.updateStatus(
                        bookshelfId = task.bookshelfId,
                        filePath = task.filePath,
                        status = DownloadStatus.FAILED,
                        errorMessage = message,
                    )
                }
                request.onTaskFailed(
                    task.copy(
                        status = DownloadStatus.FAILED,
                        errorMessage = message,
                    ),
                    e,
                )
            }
            task = downloadRepository.findNextQueued()
        }
        return Resource.Success(Unit)
    }

    private suspend fun executeSingleTask(initialTask: DownloadTask, request: Request) {
        downloadRepository.updateStatus(
            bookshelfId = initialTask.bookshelfId,
            filePath = initialTask.filePath,
            status = DownloadStatus.DOWNLOADING,
            errorMessage = null,
        )
        val bookshelf = checkNotNull(
            bookshelfRepository.flow(initialTask.bookshelfId).first(),
        ) { "Source bookshelf not found: ${initialTask.bookshelfId}" }
        val client = remoteStorageClientFactory.create(bookshelf)
        val resolveImageFolder = settingsRepository.folderSettings.first().resolveImageFolder
        val sourceBook = (fileRepository.findBy(bookshelf.id, initialTask.filePath) as? Book)
            ?: checkNotNull(client.file(initialTask.filePath, resolveImageFolder) as? Book) {
                "Source book not found: ${initialTask.filePath}"
            }

        var lastProgressEmitMs = 0L
        coroutineScope {
            val workerJob = launch {
                val transferMetrics = transferBook(
                    client = client,
                    sourceBook = sourceBook,
                    task = initialTask,
                    onProgress = { bytes, totalBytes, filesDone, totalFiles ->
                        val now = nowMillis()
                        if (now - lastProgressEmitMs >= PROGRESS_THROTTLE_MS ||
                            (totalBytes > 0L && bytes >= totalBytes) ||
                            (totalFiles > 0 && filesDone >= totalFiles)
                        ) {
                            lastProgressEmitMs = now
                            downloadRepository.updateProgress(
                                bookshelfId = initialTask.bookshelfId,
                                filePath = initialTask.filePath,
                                bytesDownloaded = bytes,
                                totalBytes = totalBytes,
                                filesDownloaded = filesDone,
                                totalFiles = totalFiles,
                            )
                            request.onProgress(
                                initialTask.copy(
                                    status = DownloadStatus.DOWNLOADING,
                                    bytesDownloaded = bytes,
                                    totalBytes = totalBytes,
                                    filesDownloaded = filesDone,
                                    totalFiles = totalFiles,
                                ),
                            )
                        }
                    },
                )
                markTaskCompleted(
                    initialTask = initialTask,
                    sourceBook = sourceBook,
                    totalBytes = transferMetrics.first,
                    totalFiles = transferMetrics.second,
                )
            }

            val watchJob = launch {
                downloadRepository
                    .observeBySource(initialTask.bookshelfId, initialTask.filePath)
                    .collect { observed ->
                        if (observed?.status == DownloadStatus.CANCELLED) {
                            workerJob.cancel(CancellationException("Download cancelled by user"))
                        }
                    }
            }
            workerJob.join()
            watchJob.cancel()
        }

        val completed = downloadRepository.findBySource(
            initialTask.bookshelfId,
            initialTask.filePath,
        )
        if (completed?.status == DownloadStatus.COMPLETED) {
            request.onTaskCompleted(completed)
        }
    }

    private suspend fun transferBook(
        client: RemoteStorageClient,
        sourceBook: Book,
        task: DownloadTask,
        onProgress: suspend (Long, Long, Int, Int) -> Unit,
    ): Pair<Long, Int> {
        val localPath = downloadFileStorage.resolveLocalPath(task.bookshelfId, task.filePath)
        return when (sourceBook) {
            is BookFile -> {
                val expectedTotal = sourceBook.size.coerceAtLeast(0L)
                val written = client.openSource(sourceBook).use { source ->
                    downloadFileStorage.saveFileAtomically(
                        targetPath = localPath,
                        source = source,
                    ) { bytesWritten ->
                        onProgress(bytesWritten, maxOf(expectedTotal, bytesWritten), 0, 1)
                    }
                }
                written to 1
            }

            is BookFolder -> {
                val imageFiles = client
                    .listFiles(sourceBook, resolveImageFolder = false) { file ->
                        file is BookFile && file.name.extension in SUPPORTED_IMAGE
                    }
                    .sortedBy { it.name }
                val expectedTotalBytes = imageFiles.sumOf { it.size.coerceAtLeast(0L) }
                val entries: List<Pair<String, suspend () -> Source>> = imageFiles.map { entry ->
                    entry.name to { client.openSource(entry) }
                }
                val written = downloadFileStorage.saveFolderAtomically(
                    targetPath = localPath,
                    entries = entries,
                ) { filesDone, totalFiles, bytesWritten ->
                    onProgress(
                        bytesWritten,
                        maxOf(expectedTotalBytes, bytesWritten),
                        filesDone,
                        totalFiles,
                    )
                }
                written to imageFiles.size
            }
        }
    }

    private suspend fun markTaskCompleted(
        initialTask: DownloadTask,
        sourceBook: Book,
        totalBytes: Long,
        totalFiles: Int,
    ) {
        if (sourceBook is BookFolder && sourceBook.totalPageCount <= 0 && totalFiles > 0) {
            fileRepository.updateAdditionalInfo(
                path = sourceBook.path,
                bookshelfId = sourceBook.bookshelfId,
                cacheKey = sourceBook.cacheKey,
                totalPage = totalFiles,
            )
        }
        downloadRepository.markCompleted(
            bookshelfId = initialTask.bookshelfId,
            filePath = initialTask.filePath,
            size = totalBytes,
        )
    }

    private fun nowMillis(): Long = clock.now().toEpochMilliseconds()

    private companion object {
        const val PROGRESS_THROTTLE_MS = 250L
    }
}
