/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.device.impl

import com.sorrowblue.comicviewer.data.storage.client.FileClient
import com.sorrowblue.comicviewer.data.storage.client.FileClientException
import com.sorrowblue.comicviewer.data.storage.client.FileReaderFactory
import com.sorrowblue.comicviewer.data.storage.client.LocalDownloadFileClientFactory
import com.sorrowblue.comicviewer.data.storage.client.SeekableInputStream
import com.sorrowblue.comicviewer.domain.model.bookshelf.DeviceStorage
import com.sorrowblue.comicviewer.domain.model.common.IoDispatcher
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.BookFolder
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.file.FileAttribute
import com.sorrowblue.comicviewer.domain.model.file.Folder
import com.sorrowblue.comicviewer.domain.model.file.SUPPORTED_IMAGE
import com.sorrowblue.comicviewer.domain.model.file.extension
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.Path
import kotlin.coroutines.cancellation.CancellationException
import kotlin.io.path.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.isDirectory
import kotlin.io.path.name
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.io.Source
import kotlinx.io.buffered
import kotlinx.io.files.SystemFileSystem
import logcat.LogPriority
import logcat.asLog
import logcat.logcat

@Inject
@ContributesBinding(AppScope::class)
internal class LocalDownloadFileClientFactoryImpl(
    private val fileReaderFactoryMap: FileReaderFactory.FactoryMap,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : LocalDownloadFileClientFactory {
    override fun create(): FileClient<DeviceStorage> = DownloadFileClient(
        bookshelf = DeviceStorage("downloads"),
        fileReaderFactoryMap = fileReaderFactoryMap,
        dispatcher = dispatcher,
    )
}

internal class DownloadFileClient(
    bookshelf: DeviceStorage,
    fileReaderFactoryMap: FileReaderFactory.FactoryMap,
    dispatcher: CoroutineDispatcher,
) : FileClient<DeviceStorage>(bookshelf, fileReaderFactoryMap, dispatcher) {

    override suspend fun listFiles(file: File, resolveImageFolder: Boolean): List<File> =
        runLocalCommand {
            Files.list(Path(file.path)).use { stream ->
                stream.map { it.toFileModel(resolveImageFolder) }.toList()
            }
        }

    override suspend fun exists(path: String): Boolean = Path(path).exists()

    override suspend fun current(path: String, resolveImageFolder: Boolean): File {
        val exists = runLocalCommand { Path(path).exists() }
        if (!exists) {
            throw FileClientException.InvalidPath()
        }
        return runLocalCommand { Path(path).toFileModel(resolveImageFolder) }
    }

    override suspend fun source(file: File): Source =
        SystemFileSystem.source(kotlinx.io.files.Path(file.path)).buffered()

    override suspend fun seekableInputStream(file: File): SeekableInputStream =
        AndroidLocalFileSeekableInputStream(Path(file.path))

    override suspend fun attribute(path: String): FileAttribute = FileAttribute()

    override suspend fun fileSize(path: String): Long {
        val ioPath = Path(path)
        return if (ioPath.isDirectory()) {
            withContext(dispatcher) {
                Files.list(ioPath).use { it.toList() }
            }.sumOf { fileSize(it.absolutePathString()) }
        } else {
            ioPath.fileSize()
        }
    }

    private fun Path.toFileModel(resolveImageFolder: Boolean): File =
        if (resolveImageFolder && isDirectory() && Files.list(this).use { stream ->
                stream.anyMatch { !it.isDirectory() && it.name.extension in SUPPORTED_IMAGE }
            }
        ) {
            BookFolder(
                path = absolutePathString(),
                bookshelfId = bookshelf.id,
                name = name.removeSuffix("/"),
                parent = parent?.absolutePathString().orEmpty(),
                size = fileSize(),
                lastModifier = getLastModifiedTime().toMillis(),
                isHidden = false,
            )
        } else if (!isDirectory()) {
            BookFile(
                path = absolutePathString(),
                bookshelfId = bookshelf.id,
                name = name.removeSuffix("/"),
                parent = parent?.absolutePathString().orEmpty(),
                size = fileSize(),
                lastModifier = getLastModifiedTime().toMillis(),
                isHidden = false,
            )
        } else {
            Folder(
                path = absolutePathString(),
                bookshelfId = bookshelf.id,
                name = name.removeSuffix("/"),
                parent = parent?.absolutePathString().orEmpty(),
                size = fileSize(),
                lastModifier = getLastModifiedTime().toMillis(),
                isHidden = false,
            )
        }

    private inline fun <T> runLocalCommand(block: () -> T): T = runCatching(block).getOrElse {
        if (it !is CancellationException) {
            logcat(LogPriority.ERROR) { it.asLog() }
        }
        throw when (it) {
            is SecurityException -> FileClientException.InvalidAuth()
            is IllegalArgumentException -> FileClientException.InvalidPath()
            else -> it
        }
    }
}

private class AndroidLocalFileSeekableInputStream(path: Path) : SeekableInputStream {
    private val file = RandomAccessFile(path.toFile(), "r")

    override fun read(buf: ByteArray): Int = file.read(buf)

    override fun read(buf: ByteArray, offset: Int, length: Int): Int =
        file.read(buf, offset, length)

    override fun seek(offset: Long, whence: Int): Long {
        when (whence) {
            SeekableInputStream.SEEK_SET -> file.seek(offset)
            SeekableInputStream.SEEK_CUR -> file.seek(file.filePointer + offset)
            SeekableInputStream.SEEK_END -> file.seek(file.length() + offset)
        }
        return file.filePointer
    }

    override fun seek(position: Long): Long {
        file.seek(position)
        return file.filePointer
    }

    override fun position(): Long = file.filePointer

    override fun length(): Long = file.length()

    override fun close() {
        file.close()
    }
}
