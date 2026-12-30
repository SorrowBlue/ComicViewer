/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.client.impl

import com.sorrowblue.comicviewer.data.storage.client.LocalDownloadFileClientFactory
import com.sorrowblue.comicviewer.data.storage.client.toRemoteException
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.common.IoDispatcher
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.BookFolder
import com.sorrowblue.comicviewer.domain.repository.download.DownloadFileStorage
import com.sorrowblue.comicviewer.domain.repository.download.LocalDownloadReader
import com.sorrowblue.comicviewer.domain.repository.file.BookFileReader
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

@SingleIn(AppScope::class)
@Inject
@ContributesBinding(AppScope::class)
internal class LocalDownloadReaderImpl(
    localClientFactory: LocalDownloadFileClientFactory,
    private val downloadFileStorage: DownloadFileStorage,
    private val imageFolderFileReaderFactory: ImageFolderFileReader.Factory,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : LocalDownloadReader {

    private val fileClient = localClientFactory.create()

    override suspend fun exists(bookshelfId: BookshelfId, filePath: String): Boolean = runLocal {
        val localPath = downloadFileStorage.resolveLocalPath(bookshelfId, filePath)
        withContext(dispatcher) {
            fileClient.exists(localPath)
        }
    }

    override suspend fun fileReader(
        bookshelfId: BookshelfId,
        filePath: String,
        isFolder: Boolean,
    ): BookFileReader = runLocal {
        val localPath = downloadFileStorage.resolveLocalPath(bookshelfId, filePath)
        fileClient.fileReader(
            book = createLocalBook(localPath, isFolder),
            imageFolderFileReaderFactory = imageFolderFileReaderFactory,
        )
    }

    override suspend fun pageCount(
        bookshelfId: BookshelfId,
        filePath: String,
        isFolder: Boolean,
    ): Int = runLocal {
        val localPath = downloadFileStorage.resolveLocalPath(bookshelfId, filePath)
        fileClient.fileReader(
            book = createLocalBook(localPath, isFolder),
            imageFolderFileReaderFactory = imageFolderFileReaderFactory,
        ).use { it.pageCount() }
    }

    @OptIn(InternalDataApi::class)
    private fun createLocalBook(localPath: String, isFolder: Boolean): Book {
        val trimmed = localPath.trimEnd('/', '\\')
        val name = trimmed.substringAfterLast('/').substringAfterLast('\\')
        val lastSlash = maxOf(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'))
        val parent = if (lastSlash <= 0) "" else trimmed.substring(0, lastSlash)
        return if (isFolder) {
            BookFolder(
                bookshelfId = BookshelfId(0),
                name = name,
                parent = parent,
                path = localPath,
                size = 0L,
                lastModifier = 0L,
                isHidden = false,
            )
        } else {
            BookFile(
                bookshelfId = BookshelfId(0),
                name = name,
                parent = parent,
                path = localPath,
                size = 0L,
                lastModifier = 0L,
                isHidden = false,
            )
        }
    }

    private inline fun <T> runLocal(block: () -> T): T = runCatching(block).getOrElse {
        if (it is CancellationException) throw it
        throw it.toRemoteException()
    }
}
