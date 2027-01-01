/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.device.impl

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.common.IoDispatcher
import com.sorrowblue.comicviewer.domain.repository.download.DownloadFileStorage
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.io.Buffer
import kotlinx.io.Source
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

@ContributesBinding(AppScope::class)
internal class DownloadFileStorageImpl internal constructor(
    private val dispatcher: CoroutineDispatcher,
    private val rootPathProvider: () -> String,
    private val fileSystem: FileSystem = SystemFileSystem,
) : DownloadFileStorage {

    @Inject
    constructor(
        @IoDispatcher dispatcher: CoroutineDispatcher,
    ) : this(
        dispatcher = dispatcher,
        rootPathProvider = DownloadStoragePath::defaultRootPath,
        fileSystem = SystemFileSystem,
    )

    override fun rootPath(): String = rootPathProvider()

    override fun resolveLocalPath(sourceBookshelfId: BookshelfId, sourcePath: String): String =
        DownloadStoragePath.resolveLocalPath(
            rootPath = rootPath(),
            sourceBookshelfId = sourceBookshelfId,
            sourcePath = sourcePath,
        )

    @Suppress("TooGenericExceptionCaught")
    override suspend fun saveFileAtomically(
        targetPath: String,
        source: Source,
        onProgress: suspend (bytesWritten: Long) -> Unit,
    ): Long = withContext(dispatcher) {
        val target = Path(targetPath)
        val part = Path(DownloadStoragePath.partPath(targetPath))
        target.parent?.let { parent ->
            fileSystem.createDirectories(parent, mustCreate = false)
        }
        deleteRecursivelyIfExists(part)
        try {
            val totalWritten = writeSourceToFile(
                partPath = part,
                source = source,
                onChunk = { bytesWritten -> onProgress(bytesWritten) },
            )
            deleteRecursivelyIfExists(target)
            fileSystem.atomicMove(part, target)
            totalWritten
        } catch (e: Throwable) {
            withContext(NonCancellable) {
                deleteRecursivelyIfExists(part)
            }
            throw e
        }
    }

    @Suppress("TooGenericExceptionCaught")
    override suspend fun saveFolderAtomically(
        targetPath: String,
        entries: List<Pair<String, suspend () -> Source>>,
        onProgress: suspend (filesDone: Int, totalFiles: Int, bytesWritten: Long) -> Unit,
    ): Long = withContext(dispatcher) {
        val target = Path(targetPath)
        val partDir = Path(DownloadStoragePath.partPath(targetPath))
        target.parent?.let { parent ->
            fileSystem.createDirectories(parent, mustCreate = false)
        }
        deleteRecursivelyIfExists(partDir)
        fileSystem.createDirectories(partDir, mustCreate = false)
        val totalFiles = entries.size
        var filesDone = 0
        var totalWritten = 0L
        try {
            for ((entryName, openSource) in entries) {
                currentCoroutineContext().ensureActive()
                val safeName = sanitizeEntryName(entryName)
                val destFile = Path(partDir, safeName)
                val written = openSource().use { entrySource ->
                    writeSourceToFile(
                        partPath = destFile,
                        source = entrySource,
                        onChunk = { chunkTotal ->
                            onProgress(filesDone, totalFiles, totalWritten + chunkTotal)
                        },
                    )
                }
                totalWritten += written
                filesDone += 1
                onProgress(filesDone, totalFiles, totalWritten)
            }
            deleteRecursivelyIfExists(target)
            fileSystem.atomicMove(partDir, target)
            totalWritten
        } catch (e: Throwable) {
            withContext(NonCancellable) {
                deleteRecursivelyIfExists(partDir)
            }
            throw e
        }
    }

    override suspend fun exists(path: String): Boolean = withContext(dispatcher) {
        fileSystem.exists(Path(path))
    }

    override suspend fun fileSize(path: String): Long = withContext(dispatcher) {
        calculateSize(Path(path))
    }

    override suspend fun totalUsedBytes(): Long = withContext(dispatcher) {
        calculateSize(Path(rootPath()))
    }

    override suspend fun deletePathAndPruneEmptyParents(targetPath: String) {
        withContext(dispatcher) {
            val root = Path(rootPath())
            val target = Path(targetPath)
            deleteRecursivelyIfExists(target)
            val normalizedRoot = root.toString().trimEnd('/', '\\')
            var currentParent = target.parent
            while (currentParent != null &&
                currentParent.toString().trimEnd('/', '\\').length > normalizedRoot.length &&
                isEmptyDirectory(currentParent)
            ) {
                val _ = runCatching { fileSystem.delete(currentParent, mustExist = false) }
                currentParent = currentParent.parent
            }
        }
    }

    private fun isEmptyDirectory(path: Path): Boolean {
        val meta = fileSystem.metadataOrNull(path)
        return meta != null &&
            meta.isDirectory &&
            runCatching { fileSystem.list(path) }.getOrNull()?.isEmpty() == true
    }

    override suspend fun deleteBookshelfDir(bookshelfId: BookshelfId) {
        withContext(dispatcher) {
            val bookshelfDir = Path(Path(rootPath()), "bookshelf_${bookshelfId.value}")
            deleteRecursivelyIfExists(bookshelfDir)
        }
    }

    override suspend fun deleteAll() {
        withContext(dispatcher) {
            val root = Path(rootPath())
            val meta = fileSystem.metadataOrNull(root) ?: return@withContext
            if (!meta.isDirectory) return@withContext
            fileSystem.list(root).forEach { child ->
                deleteRecursivelyIfExists(child)
            }
        }
    }

    override suspend fun cleanupOrphanedPartFiles() {
        withContext(dispatcher) {
            val root = Path(rootPath())
            cleanupPartFilesIn(root)
        }
    }

    private suspend fun writeSourceToFile(
        partPath: Path,
        source: Source,
        onChunk: suspend (bytesWritten: Long) -> Unit,
    ): Long {
        val buffer = Buffer()
        var written = 0L
        var lastReported = 0L
        fileSystem.sink(partPath).buffered().use { sink ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = source.readAtMostTo(buffer, COPY_BUFFER_SIZE)
                if (read == -1L) break
                sink.write(buffer, read)
                written += read
                if (written - lastReported >= PROGRESS_INTERVAL_BYTES) {
                    lastReported = written
                    onChunk(written)
                }
            }
            sink.flush()
        }
        onChunk(written)
        return written
    }

    private fun calculateSize(path: Path): Long {
        val meta = fileSystem.metadataOrNull(path) ?: return 0L
        return if (meta.isDirectory) {
            runCatching { fileSystem.list(path) }
                .getOrDefault(emptyList())
                .sumOf(::calculateSize)
        } else {
            meta.size
        }
    }

    private fun deleteRecursivelyIfExists(path: Path) {
        val meta = fileSystem.metadataOrNull(path) ?: return
        if (meta.isDirectory) {
            runCatching { fileSystem.list(path) }
                .getOrDefault(emptyList())
                .forEach(::deleteRecursivelyIfExists)
        }
        fileSystem.delete(path, mustExist = false)
    }

    private fun cleanupPartFilesIn(directory: Path) {
        val meta = fileSystem.metadataOrNull(directory) ?: return
        if (!meta.isDirectory) return
        val children = runCatching { fileSystem.list(directory) }.getOrDefault(emptyList())
        children.forEach { child ->
            if (child.name.endsWith(PART_SUFFIX)) {
                deleteRecursivelyIfExists(child)
            } else if (fileSystem.metadataOrNull(child)?.isDirectory == true) {
                cleanupPartFilesIn(child)
            }
        }
    }

    private fun sanitizeEntryName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
        return DownloadStoragePath.resolveLocalPath(
            rootPath = "",
            sourceBookshelfId = BookshelfId(0),
            sourcePath = base,
        ).substringAfterLast('/')
    }

    private companion object {
        const val COPY_BUFFER_SIZE = 64L * 1024L
        const val PROGRESS_INTERVAL_BYTES = 256L * 1024L
        const val PART_SUFFIX = ".part"
    }
}
