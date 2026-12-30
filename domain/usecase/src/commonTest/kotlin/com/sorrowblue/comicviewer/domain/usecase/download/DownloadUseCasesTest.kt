/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.download

import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.bookshelf.DeviceStorage
import com.sorrowblue.comicviewer.domain.model.bookshelf.SmbServer
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.download.DownloadStatus
import com.sorrowblue.comicviewer.domain.model.download.DownloadTask
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.BookFolder
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.file.Folder
import com.sorrowblue.comicviewer.domain.model.settings.FolderSettings
import com.sorrowblue.comicviewer.domain.repository.DownloadRepository
import com.sorrowblue.comicviewer.domain.repository.download.DownloadFileStorage
import com.sorrowblue.comicviewer.domain.repository.download.DownloadManager
import com.sorrowblue.comicviewer.domain.repository.storage.RemoteStorageClient
import com.sorrowblue.comicviewer.domain.usecase.StubBookPageRepository
import com.sorrowblue.comicviewer.domain.usecase.StubBookshelfRepository
import com.sorrowblue.comicviewer.domain.usecase.StubFileRepository
import com.sorrowblue.comicviewer.domain.usecase.StubRemoteStorageClient
import com.sorrowblue.comicviewer.domain.usecase.StubSettingsRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.Source
import kotlinx.io.readByteArray

@OptIn(InternalDataApi::class)
class DownloadUseCasesTest {

    private val fixedClock = object : Clock {
        private var current = 1_000L
        override fun now(): Instant = Instant.fromEpochMilliseconds(current++)
    }

    private val smbShelf = SmbServer(
        id = BookshelfId(1),
        displayName = "NAS",
        host = "192.168.0.10",
        port = 445,
        auth = SmbServer.Auth.Guest,
        isDeleted = false,
    )

    private val deviceShelf = DeviceStorage(
        id = BookshelfId(2),
        displayName = "Local",
        fileCount = 0,
        isDeleted = false,
    )

    @Test
    fun enqueueDownloadRejectsNonSmbAndEnsuresSourceFiles() = runTest {
        val repo = FakeDownloadRepository()
        val storage = FakeDownloadFileStorage()
        val manager = FakeDownloadManager()
        val book = BookFile(
            bookshelfId = smbShelf.id,
            name = "vol1.cbz",
            parent = "/manga",
            path = "/manga/vol1.cbz",
            size = 4L,
            lastModifier = 10L,
            isHidden = false,
        )
        val useCase = EnqueueDownloadUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> = flowOf(
                    when (bookshelfId) {
                        smbShelf.id -> smbShelf
                        deviceShelf.id -> deviceShelf
                        else -> null
                    },
                )
            },
            fileRepository = object : StubFileRepository() {
                override suspend fun findBy(bookshelfId: BookshelfId, path: String): File? =
                    if (path == book.path) book else null
            },
            settingsRepository = object : StubSettingsRepository() {
                override val folderSettings: Flow<FolderSettings> = flowOf(FolderSettings())
            },
            remoteStorageClientFactory = object : RemoteStorageClient.Factory {
                override fun create(bookshelf: Bookshelf): RemoteStorageClient =
                    StubRemoteStorageClient()
            },
            downloadRepository = repo,
            downloadFileStorage = storage,
            downloadManager = manager,
            clock = fixedClock,
        )

        val unsupported = useCase(EnqueueDownloadUseCase.BookRequest(deviceShelf.id, book.path))
        assertEquals(
            Resource.Error(EnqueueDownloadUseCase.Error.UnsupportedBookshelf),
            unsupported,
        )

        val enqueued = useCase(EnqueueDownloadUseCase.BookRequest(smbShelf.id, book.path))
        assertEquals(Resource.Success(1), enqueued)
        assertEquals(1, manager.enqueueCalls)
        assertTrue(book.path in repo.ensuredBookPaths)
        assertTrue("/manga" in repo.ensuredFolderPaths)

        val localPath = storage.resolveLocalPath(smbShelf.id, book.path)
        storage.files[localPath] = byteArrayOf(1, 2, 3, 4)
        repo.updateStatus(smbShelf.id, book.path, DownloadStatus.COMPLETED, null)

        val skipped = useCase(EnqueueDownloadUseCase.BookRequest(smbShelf.id, book.path))
        assertEquals(Resource.Success(0), skipped)
    }

    @Test
    fun enqueueDownloadPreservesTrailingSlashForSmbAncestorFolders() = runTest {
        val repo = FakeDownloadRepository()
        val storage = FakeDownloadFileStorage()
        val manager = FakeDownloadManager()
        val book = BookFile(
            bookshelfId = smbShelf.id,
            name = "vol1.cbz",
            parent = "/comic/series/",
            path = "/comic/series/vol1.cbz",
            size = 4L,
            lastModifier = 10L,
            isHidden = false,
        )
        val useCase = EnqueueDownloadUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> = flowOf(smbShelf)
            },
            fileRepository = object : StubFileRepository() {
                override suspend fun findBy(bookshelfId: BookshelfId, path: String): File? =
                    if (path == book.path) book else null
            },
            settingsRepository = object : StubSettingsRepository() {
                override val folderSettings: Flow<FolderSettings> = flowOf(FolderSettings())
            },
            remoteStorageClientFactory = object : RemoteStorageClient.Factory {
                override fun create(bookshelf: Bookshelf): RemoteStorageClient =
                    StubRemoteStorageClient()
            },
            downloadRepository = repo,
            downloadFileStorage = storage,
            downloadManager = manager,
            clock = fixedClock,
        )

        val enqueued = useCase(EnqueueDownloadUseCase.BookRequest(smbShelf.id, book.path))
        assertEquals(Resource.Success(1), enqueued)
        assertEquals(setOf("/comic/", "/comic/series/"), repo.ensuredFolderPaths)
    }

    @Test
    fun executeQueueHandlesFailureSuccessAndBookFolder() = runTest {
        val repo = FakeDownloadRepository()
        val storage = FakeDownloadFileStorage()
        val failingBook = BookFile(
            bookshelfId = smbShelf.id,
            name = "fail.cbz",
            parent = "/series",
            path = "/series/fail.cbz",
            size = 4L,
            lastModifier = 1L,
            isHidden = false,
        )
        val okBook = BookFile(
            bookshelfId = smbShelf.id,
            name = "ok.cbz",
            parent = "/series",
            path = "/series/ok.cbz",
            size = 4L,
            lastModifier = 1L,
            isHidden = false,
            totalPageCount = 20,
        )
        val folderBook = BookFolder(
            bookshelfId = smbShelf.id,
            name = "ch1",
            parent = "/series",
            path = "/series/ch1",
            size = 0L,
            lastModifier = 1L,
            isHidden = false,
            totalPageCount = 0,
        )
        val img1 = BookFile(
            smbShelf.id,
            "001.jpg",
            "/series/ch1",
            "/series/ch1/001.jpg",
            2L,
            1L,
            false,
        )
        val img2 = BookFile(
            smbShelf.id,
            "002.jpg",
            "/series/ch1",
            "/series/ch1/002.jpg",
            3L,
            1L,
            false,
        )
        val booksByPath = mapOf(
            failingBook.path to failingBook,
            okBook.path to okBook,
            folderBook.path to folderBook,
        )
        repo.upsertAll(
            listOf(
                DownloadTask(
                    bookshelfId = smbShelf.id,
                    filePath = failingBook.path,
                    fileName = failingBook.name,
                    isFolder = false,
                    status = DownloadStatus.QUEUED,
                    createdAt = 1L,
                ),
                DownloadTask(
                    bookshelfId = smbShelf.id,
                    filePath = okBook.path,
                    fileName = okBook.name,
                    isFolder = false,
                    status = DownloadStatus.QUEUED,
                    createdAt = 2L,
                ),
                DownloadTask(
                    bookshelfId = smbShelf.id,
                    filePath = folderBook.path,
                    fileName = folderBook.name,
                    isFolder = true,
                    status = DownloadStatus.QUEUED,
                    createdAt = 3L,
                ),
            ),
        )
        val updatedFolderPages = mutableListOf<Pair<String, Int>>()
        val completed = mutableListOf<DownloadTask>()
        val failed = mutableListOf<DownloadTask>()
        val useCase = ExecuteDownloadQueueUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> = flowOf(smbShelf)
            },
            fileRepository = object : StubFileRepository() {
                override suspend fun findBy(bookshelfId: BookshelfId, path: String): File? =
                    booksByPath[path]

                override suspend fun updateAdditionalInfo(
                    path: String,
                    bookshelfId: BookshelfId,
                    cacheKey: String,
                    totalPage: Int,
                ) {
                    updatedFolderPages.add(path to totalPage)
                }
            },
            settingsRepository = object : StubSettingsRepository() {
                override val folderSettings: Flow<FolderSettings> = flowOf(FolderSettings())
            },
            remoteStorageClientFactory = object : RemoteStorageClient.Factory {
                override fun create(bookshelf: Bookshelf): RemoteStorageClient =
                    object : StubRemoteStorageClient() {
                        override suspend fun openSource(file: File): Source = when (file.path) {
                            failingBook.path -> throw IOException("SMB timeout")
                            okBook.path -> Buffer().apply { write(byteArrayOf(1, 2, 3, 4)) }
                            img1.path -> Buffer().apply { write(byteArrayOf(10, 11)) }
                            img2.path -> Buffer().apply { write(byteArrayOf(12, 13, 14)) }
                            else -> error("Unexpected file ${file.path}")
                        }

                        override suspend fun listFiles(
                            file: File,
                            resolveImageFolder: Boolean,
                            filter: (File) -> Boolean,
                        ): List<File> = listOf(img2, img1).filter(filter)
                    }
            },
            downloadRepository = repo,
            downloadFileStorage = storage,
            clock = fixedClock,
        )

        val result = useCase(
            ExecuteDownloadQueueUseCase.Request(
                onTaskCompleted = { completed.add(it) },
                onTaskFailed = { task, _ -> failed.add(task) },
            ),
        )

        assertIs<Resource.Success<Unit>>(result)
        assertTrue(storage.cleanupCalled)
        assertEquals(listOf(failingBook.path), failed.map(DownloadTask::filePath))
        assertEquals(listOf(okBook.path, folderBook.path), completed.map(DownloadTask::filePath))
        assertEquals(listOf(folderBook.path to 2), updatedFolderPages)
    }

    @Test
    fun deleteCompletedDeleteSingleClearAllCloseReadersFirst() = runTest {
        val repo = FakeDownloadRepository()
        val storage = FakeDownloadFileStorage()
        val manager = FakeDownloadManager()
        val callOrder = mutableListOf<String>()
        val bookPageRepo = object : StubBookPageRepository() {
            override suspend fun closeReadersFor(bookshelfId: BookshelfId, pathPrefix: String?) {
                super.closeReadersFor(bookshelfId, pathPrefix)
                callOrder.add("close:$bookshelfId:$pathPrefix")
            }
        }
        val recordingStorage = object : DownloadFileStorage by storage {
            override suspend fun deletePathAndPruneEmptyParents(targetPath: String) {
                callOrder.add("delete:$targetPath")
                storage.deletePathAndPruneEmptyParents(targetPath)
            }

            override suspend fun deleteAll() {
                callOrder.add("deleteAll")
                storage.deleteAll()
            }
        }

        val readPath = "/series/read.cbz"
        val readingPath = "/series/reading.cbz"
        val readLocal = storage.resolveLocalPath(smbShelf.id, readPath)
        val readingLocal = storage.resolveLocalPath(smbShelf.id, readingPath)
        storage.files[readLocal] = byteArrayOf(1, 2, 3)
        storage.files[readingLocal] = byteArrayOf(4, 5, 6)
        repo.upsertAll(
            listOf(
                DownloadTask(
                    bookshelfId = smbShelf.id,
                    filePath = readPath,
                    fileName = "read.cbz",
                    isFolder = false,
                    status = DownloadStatus.COMPLETED,
                    totalPageCount = 10,
                    lastPageRead = 9,
                    lastReadTime = 500L,
                ),
                DownloadTask(
                    bookshelfId = smbShelf.id,
                    filePath = readingPath,
                    fileName = "reading.cbz",
                    isFolder = false,
                    status = DownloadStatus.COMPLETED,
                    totalPageCount = 10,
                    lastPageRead = 3,
                    lastReadTime = 500L,
                ),
            ),
        )

        val deleteCompleted = DeleteCompletedDownloadsUseCaseImpl(
            repo,
            recordingStorage,
            bookPageRepo,
        )
        assertEquals(Resource.Success(1), deleteCompleted(Unit))
        assertTrue(readLocal !in storage.files)
        assertTrue(readingLocal in storage.files)
        assertEquals(listOf("close:${smbShelf.id}:$readPath", "delete:$readLocal"), callOrder)

        callOrder.clear()
        val deleteSingle = DeleteDownloadedBookUseCaseImpl(repo, recordingStorage, bookPageRepo)
        assertEquals(
            Resource.Success(Unit),
            deleteSingle(DeleteDownloadedBookUseCase.Request(smbShelf.id, readingPath)),
        )
        assertTrue(readingLocal !in storage.files)
        assertEquals(listOf("close:${smbShelf.id}:$readingPath", "delete:$readingLocal"), callOrder)

        callOrder.clear()
        repo.upsert(
            DownloadTask(
                bookshelfId = smbShelf.id,
                filePath = readingPath,
                fileName = "reading.cbz",
                isFolder = false,
                status = DownloadStatus.COMPLETED,
            ),
        )
        storage.files[readingLocal] = byteArrayOf(4, 5, 6)
        val clearAll = ClearAllDownloadsUseCaseImpl(manager, recordingStorage, repo, bookPageRepo)
        assertEquals(Resource.Success(Unit), clearAll(Unit))
        assertEquals(1, manager.cancelAllCalls)
        assertTrue(storage.files.isEmpty())
        assertEquals(listOf("close:${smbShelf.id}:null", "deleteAll"), callOrder)
    }

    @Test
    fun recoverDownloadsResetsStaleTasksCleansPartsAndEnqueuesWhenNeeded() = runTest {
        val repo = FakeDownloadRepository()
        val storage = FakeDownloadFileStorage()
        val manager = FakeDownloadManager()
        val staleTask = DownloadTask(
            bookshelfId = smbShelf.id,
            filePath = "/stale.cbz",
            fileName = "stale.cbz",
            isFolder = false,
            status = DownloadStatus.DOWNLOADING,
            createdAt = 1L,
        )
        repo.upsert(staleTask)

        val recover = RecoverDownloadsUseCaseImpl(repo, storage, manager)

        manager.setRunning(true)
        assertEquals(Resource.Success(0), recover(Unit))
        assertEquals(
            DownloadStatus.DOWNLOADING,
            repo.findBySource(smbShelf.id, "/stale.cbz")?.status,
        )
        assertEquals(0, manager.enqueueCalls)

        manager.setRunning(false)
        assertEquals(Resource.Success(1), recover(Unit))
        assertEquals(DownloadStatus.QUEUED, repo.findBySource(smbShelf.id, "/stale.cbz")?.status)
        assertTrue(storage.cleanupCalled)
        assertEquals(1, manager.enqueueCalls)
    }
}

private class FakeDownloadManager : DownloadManager {
    var enqueueCalls = 0
    var cancelAllCalls = 0
    private val running = MutableStateFlow(false)
    override fun enqueue() {
        enqueueCalls++
    }

    override fun cancelAll() {
        cancelAllCalls++
    }

    override fun isRunning(): Flow<Boolean> = running

    fun setRunning(value: Boolean) {
        running.value = value
    }
}

private class FakeDownloadFileStorage : DownloadFileStorage {
    val files = mutableMapOf<String, ByteArray>()
    var cleanupCalled = false
    private val root = "/app/downloads"

    override fun rootPath(): String = root

    override fun resolveLocalPath(sourceBookshelfId: BookshelfId, sourcePath: String): String =
        "$root/bookshelf_${sourceBookshelfId.value}/${sourcePath.trimStart('/')}"

    override suspend fun saveFileAtomically(
        targetPath: String,
        source: Source,
        onProgress: suspend (Long) -> Unit,
    ): Long {
        val bytes = source.use { it.readByteArray() }
        files[targetPath] = bytes
        onProgress(bytes.size.toLong())
        return bytes.size.toLong()
    }

    override suspend fun saveFolderAtomically(
        targetPath: String,
        entries: List<Pair<String, suspend () -> Source>>,
        onProgress: suspend (Int, Int, Long) -> Unit,
    ): Long {
        var total = 0L
        entries.forEachIndexed { index, (name, open) ->
            val bytes = open().use { it.readByteArray() }
            files["$targetPath/$name"] = bytes
            total += bytes.size
            onProgress(index + 1, entries.size, total)
        }
        return total
    }

    override suspend fun exists(path: String): Boolean = path in files

    override suspend fun fileSize(path: String): Long = files[path]?.size?.toLong()
        ?: files.filterKeys { it.startsWith("$path/") }.values.sumOf { it.size.toLong() }

    override suspend fun totalUsedBytes(): Long = files.values.sumOf { it.size.toLong() }

    override suspend fun deletePathAndPruneEmptyParents(targetPath: String) {
        files.remove(targetPath)
        files.keys.removeAll { it.startsWith("$targetPath/") }
    }

    override suspend fun deleteBookshelfDir(bookshelfId: BookshelfId) {
        files.keys.removeAll { it.startsWith("$root/bookshelf_${bookshelfId.value}/") }
    }

    override suspend fun deleteAll() {
        files.clear()
    }

    override suspend fun cleanupOrphanedPartFiles() {
        cleanupCalled = true
    }
}

private class FakeDownloadRepository : DownloadRepository {
    private val tasks = MutableStateFlow<Map<Pair<BookshelfId, String>, DownloadTask>>(emptyMap())
    val ensuredBookPaths = mutableSetOf<String>()
    val ensuredFolderPaths = mutableSetOf<String>()

    override fun observeAll(): Flow<List<DownloadTask>> =
        tasks.map { it.values.sortedByDescending(DownloadTask::createdAt) }

    override fun observeByBookshelf(bookshelfId: BookshelfId): Flow<List<DownloadTask>> =
        tasks.map { map ->
            map.values
                .filter { it.bookshelfId == bookshelfId }
                .sortedByDescending(DownloadTask::createdAt)
        }

    override fun observeBySource(bookshelfId: BookshelfId, filePath: String): Flow<DownloadTask?> =
        tasks.map { it[bookshelfId to filePath] }

    override suspend fun findBySource(bookshelfId: BookshelfId, filePath: String): DownloadTask? =
        tasks.value[bookshelfId to filePath]

    override suspend fun findCompletedBySource(
        bookshelfId: BookshelfId,
        filePath: String,
    ): DownloadTask? = tasks.value[bookshelfId to filePath]
        ?.takeIf { it.status == DownloadStatus.COMPLETED }

    override suspend fun findNextQueued(): DownloadTask? = tasks.value.values
        .filter { it.status == DownloadStatus.QUEUED }
        .minByOrNull { it.createdAt }

    override suspend fun findByStatuses(statuses: Set<DownloadStatus>): List<DownloadTask> =
        tasks.value.values.filter { it.status in statuses }

    override suspend fun findCompletedReadTasks(): List<DownloadTask> =
        tasks.value.values.filter { it.status == DownloadStatus.COMPLETED && it.isReadCompleted }

    override suspend fun ensureSourceFilesExist(
        bookshelfId: BookshelfId,
        books: List<Book>,
        ancestorFolders: List<Folder>,
    ) {
        books.forEach { ensuredBookPaths.add(it.path) }
        ancestorFolders.forEach { ensuredFolderPaths.add(it.path) }
    }

    override suspend fun upsert(task: DownloadTask) {
        tasks.value = tasks.value + ((task.bookshelfId to task.filePath) to task)
    }

    override suspend fun upsertAll(tasks: List<DownloadTask>) {
        val next = this.tasks.value.toMutableMap()
        tasks.forEach { next[it.bookshelfId to it.filePath] = it }
        this.tasks.value = next
    }

    override suspend fun updateStatus(
        bookshelfId: BookshelfId,
        filePath: String,
        status: DownloadStatus,
        errorMessage: String?,
    ) {
        val existing = tasks.value[bookshelfId to filePath] ?: return
        upsert(existing.copy(status = status, errorMessage = errorMessage))
    }

    override suspend fun markCompleted(bookshelfId: BookshelfId, filePath: String, size: Long) {
        val existing = tasks.value[bookshelfId to filePath] ?: return
        upsert(
            existing.copy(
                status = DownloadStatus.COMPLETED,
                totalBytes = size,
                bytesDownloaded = 0L,
                filesDownloaded = 0,
                totalFiles = 0,
                errorMessage = null,
            ),
        )
    }

    override suspend fun updateProgress(
        bookshelfId: BookshelfId,
        filePath: String,
        bytesDownloaded: Long,
        totalBytes: Long,
        filesDownloaded: Int,
        totalFiles: Int,
    ) {
        val existing = tasks.value[bookshelfId to filePath] ?: return
        upsert(
            existing.copy(
                bytesDownloaded = bytesDownloaded,
                totalBytes = totalBytes,
                filesDownloaded = filesDownloaded,
                totalFiles = totalFiles,
            ),
        )
    }

    override suspend fun resetDownloadingToQueued(): Int {
        var count = 0
        tasks.value = tasks.value.mapValues { (_, task) ->
            if (task.status == DownloadStatus.DOWNLOADING) {
                count++
                task.copy(status = DownloadStatus.QUEUED)
            } else {
                task
            }
        }
        return count
    }

    override suspend fun deleteBySource(bookshelfId: BookshelfId, filePath: String) {
        tasks.value = tasks.value - (bookshelfId to filePath)
    }

    override suspend fun deleteByBookshelf(bookshelfId: BookshelfId) {
        tasks.value = tasks.value.filterValues { it.bookshelfId != bookshelfId }
    }

    override suspend fun deleteAll() {
        tasks.value = emptyMap()
    }
}
