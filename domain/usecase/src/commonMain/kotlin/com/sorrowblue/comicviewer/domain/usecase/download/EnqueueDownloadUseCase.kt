/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.download

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.bookshelf.SmbServer
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.download.DownloadStatus
import com.sorrowblue.comicviewer.domain.model.download.DownloadTask
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.BookFolder
import com.sorrowblue.comicviewer.domain.model.file.Folder
import com.sorrowblue.comicviewer.domain.model.file.extension
import com.sorrowblue.comicviewer.domain.repository.BookshelfRepository
import com.sorrowblue.comicviewer.domain.repository.DownloadRepository
import com.sorrowblue.comicviewer.domain.repository.FileRepository
import com.sorrowblue.comicviewer.domain.repository.SettingsRepository
import com.sorrowblue.comicviewer.domain.repository.download.DownloadFileStorage
import com.sorrowblue.comicviewer.domain.repository.download.DownloadManager
import com.sorrowblue.comicviewer.domain.repository.storage.RemoteStorageClient
import com.sorrowblue.comicviewer.domain.usecase.OneShotUseCase
import com.sorrowblue.comicviewer.domain.usecase.runCatchingCancellable
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlin.time.Clock
import kotlinx.coroutines.flow.first
import logcat.LogPriority
import logcat.asLog
import logcat.logcat

/**
 * Enqueues one book or all books inside a folder from a remote bookshelf for offline download.
 */
abstract class EnqueueDownloadUseCase :
    OneShotUseCase<EnqueueDownloadUseCase.Request, Int, EnqueueDownloadUseCase.Error>() {

    /**
     * Request parameters for [EnqueueDownloadUseCase].
     */
    sealed interface Request

    /**
     * Enqueues a single book ([BookFile] or [BookFolder]).
     */
    data class BookRequest(val bookshelfId: BookshelfId, val path: String) : Request

    /**
     * Enqueues all books inside a folder.
     */
    data class FolderRequest(
        val bookshelfId: BookshelfId,
        val path: String,
        val includeSubfolders: Boolean,
    ) : Request

    /**
     * Errors that can occur while enqueueing downloads.
     */
    enum class Error : Resource.AppError {
        /** The source bookshelf does not support downloading. */
        UnsupportedBookshelf,

        /** The requested source bookshelf or file could not be found. */
        NotFound,

        /** An unexpected storage or database error occurred. */
        System,
    }
}

@ContributesBinding(AppScope::class)
internal class EnqueueDownloadUseCaseImpl(
    private val bookshelfRepository: BookshelfRepository,
    private val fileRepository: FileRepository,
    private val settingsRepository: SettingsRepository,
    private val remoteStorageClientFactory: RemoteStorageClient.Factory,
    private val downloadRepository: DownloadRepository,
    private val downloadFileStorage: DownloadFileStorage,
    private val downloadManager: DownloadManager,
    private val clock: Clock,
) : EnqueueDownloadUseCase() {

    @Inject
    constructor(
        bookshelfRepository: BookshelfRepository,
        fileRepository: FileRepository,
        settingsRepository: SettingsRepository,
        remoteStorageClientFactory: RemoteStorageClient.Factory,
        downloadRepository: DownloadRepository,
        downloadFileStorage: DownloadFileStorage,
        downloadManager: DownloadManager,
    ) : this(
        bookshelfRepository = bookshelfRepository,
        fileRepository = fileRepository,
        settingsRepository = settingsRepository,
        remoteStorageClientFactory = remoteStorageClientFactory,
        downloadRepository = downloadRepository,
        downloadFileStorage = downloadFileStorage,
        downloadManager = downloadManager,
        clock = Clock.System,
    )

    override suspend fun run(request: Request): Resource<Int, Error> = runCatchingCancellable {
        val bookshelfId = when (request) {
            is BookRequest -> request.bookshelfId
            is FolderRequest -> request.bookshelfId
        }
        val bookshelf = bookshelfRepository.flow(bookshelfId).first()
            ?: return@runCatchingCancellable Resource.Error(Error.NotFound)
        if (bookshelf !is SmbServer) {
            return@runCatchingCancellable Resource.Error(Error.UnsupportedBookshelf)
        }

        val books = when (request) {
            is BookRequest -> {
                val book = resolveBook(bookshelf, request.path)
                    ?: return@runCatchingCancellable Resource.Error(Error.NotFound)
                listOf(book)
            }

            is FolderRequest -> resolveFolderBooks(
                bookshelf = bookshelf,
                folderPath = request.path,
                includeSubfolders = request.includeSubfolders,
            )
        }

        if (books.isEmpty()) {
            return@runCatchingCancellable Resource.Success(0)
        }

        val now = clock.now().toEpochMilliseconds()
        val ancestorFolders = buildAncestorFolders(bookshelf.id, books, now)
        downloadRepository.ensureSourceFilesExist(
            bookshelfId = bookshelf.id,
            books = books,
            ancestorFolders = ancestorFolders,
        )

        val tasksToEnqueue = mutableListOf<DownloadTask>()
        for (book in books) {
            val localPath = downloadFileStorage.resolveLocalPath(book.bookshelfId, book.path)
            if (shouldSkipExisting(book, localPath)) {
                continue
            }
            tasksToEnqueue += DownloadTask(
                bookshelfId = book.bookshelfId,
                filePath = book.path,
                bookshelfName = bookshelf.displayName,
                fileName = book.name,
                parentPath = book.parent,
                isFolder = book is BookFolder,
                status = DownloadStatus.QUEUED,
                bytesDownloaded = 0L,
                totalBytes = if (book is BookFolder) 0L else book.size.coerceAtLeast(0L),
                filesDownloaded = 0,
                totalFiles = if (book is BookFolder) book.totalPageCount.coerceAtLeast(0) else 1,
                totalPageCount = book.totalPageCount,
                lastPageRead = book.lastPageRead,
                lastReadTime = book.lastReadTime,
                lastModified = book.lastModifier,
                errorMessage = null,
                createdAt = now,
            )
        }

        if (tasksToEnqueue.isNotEmpty()) {
            downloadRepository.upsertAll(tasksToEnqueue)
            downloadManager.enqueue()
        }
        Resource.Success(tasksToEnqueue.size)
    }.getOrElse {
        logcat(LogPriority.ERROR) { it.asLog() }
        Resource.Error(Error.System)
    }

    private suspend fun shouldSkipExisting(book: Book, localPath: String): Boolean {
        val existing = downloadRepository.findBySource(book.bookshelfId, book.path)
        return existing != null &&
            existing.status == DownloadStatus.COMPLETED &&
            downloadFileStorage.exists(localPath) &&
            (
                book is BookFolder ||
                    book.size <= 0L ||
                    downloadFileStorage.fileSize(localPath) == book.size
                )
    }

    private suspend fun resolveBook(bookshelf: SmbServer, path: String): Book? {
        (fileRepository.findBy(bookshelf.id, path) as? Book)?.let { return it }
        val resolveImageFolder = settingsRepository.folderSettings.first().resolveImageFolder
        val client = remoteStorageClientFactory.create(bookshelf)
        return client.file(path, resolveImageFolder) as? Book
    }

    private suspend fun resolveFolderBooks(
        bookshelf: SmbServer,
        folderPath: String,
        includeSubfolders: Boolean,
    ): List<Book> {
        val cached = fileRepository.findBooksInFolder(bookshelf.id, folderPath, includeSubfolders)
        if (cached.isNotEmpty()) {
            return cached
        }
        val folderSettings = settingsRepository.folderSettings.first()
        val extensions = folderSettings.supportExtension.map { it.extension }.toSet()
        val resolveImageFolder = folderSettings.resolveImageFolder
        val client = remoteStorageClientFactory.create(bookshelf)
        val root = (fileRepository.findBy(bookshelf.id, folderPath) as? Folder)
            ?: (client.file(folderPath, resolveImageFolder = false) as? Folder)
            ?: return emptyList()
        val result = mutableListOf<Book>()
        val queue = ArrayDeque<Folder>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val children = client.listFiles(current, resolveImageFolder) { file ->
                file is Folder || file is BookFolder || file.name.extension in extensions
            }
            for (child in children) {
                when (child) {
                    is Book -> result += child
                    is Folder -> if (includeSubfolders) queue.add(child)
                }
            }
        }
        return result
    }

    @OptIn(InternalDataApi::class)
    private fun buildAncestorFolders(
        bookshelfId: BookshelfId,
        books: List<Book>,
        timestamp: Long,
    ): List<Folder> {
        val foldersByPath = linkedMapOf<String, Folder>()
        books.forEach { book ->
            val useTrailingSlash = book.parent.endsWith('/') || book.parent.endsWith('\\')
            val separator = if (book.parent.endsWith('\\')) '\\' else '/'
            var current = book.parent.trimEnd('/', '\\')
            while (current.isNotEmpty()) {
                val path = if (useTrailingSlash) "$current$separator" else current
                val name = current.substringAfterLast('/').substringAfterLast('\\')
                if (path in foldersByPath || name.isEmpty()) break
                val parentTrimmed = parentPathOrEmpty(current)
                val parent = when {
                    parentTrimmed.isEmpty() -> if (useTrailingSlash) separator.toString() else ""
                    useTrailingSlash -> "$parentTrimmed$separator"
                    else -> parentTrimmed
                }
                foldersByPath[path] = Folder(
                    bookshelfId = bookshelfId,
                    name = name,
                    parent = parent,
                    path = path,
                    size = 0L,
                    lastModifier = timestamp,
                    isHidden = false,
                )
                current = parentTrimmed
            }
        }
        return foldersByPath.values.toList().asReversed()
    }

    private fun parentPathOrEmpty(path: String): String {
        val trimmed = path.trimEnd('/', '\\')
        val lastSlash = maxOf(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'))
        return if (lastSlash <= 0) "" else trimmed.substring(0, lastSlash)
    }
}
