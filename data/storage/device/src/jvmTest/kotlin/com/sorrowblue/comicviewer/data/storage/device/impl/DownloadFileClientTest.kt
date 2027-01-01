/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.device.impl

import com.sorrowblue.comicviewer.data.storage.client.SeekableInputStream
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.bookshelf.DeviceStorage
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.BookFolder
import com.sorrowblue.comicviewer.domain.model.file.Folder
import java.nio.file.Files
import kotlin.io.path.absolutePathString
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.io.readByteArray

@OptIn(InternalDataApi::class)
class DownloadFileClientTest {

    @Test
    fun listsFilesResolvesImageFolderReadsSourceAndSeeks() = runTest {
        val tempRoot = Files.createTempDirectory("download_client_test")
        try {
            val archive = tempRoot.resolve("vol1.cbz")
            archive.writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6))

            val imgDir = tempRoot.resolve("images")
            Files.createDirectory(imgDir)
            imgDir.resolve("001.jpg").writeBytes(byteArrayOf(9, 8, 7))

            val subDir = tempRoot.resolve("nested")
            Files.createDirectory(subDir)

            val bookshelf = DeviceStorage(
                id = BookshelfId(5),
                displayName = "Downloads",
                fileCount = 0,
                isDeleted = false,
            )
            val client = DownloadFileClient(
                bookshelf = bookshelf,
                fileReaderFactoryMap = emptyMap(),
                dispatcher = StandardTestDispatcher(testScheduler),
            )

            assertTrue(client.exists(archive.absolutePathString()))
            assertFalse(client.exists(tempRoot.resolve("missing.cbz").absolutePathString()))

            val rootFolder = assertIs<Folder>(
                client.current(tempRoot.absolutePathString(), resolveImageFolder = true),
            )
            val children = client.listFiles(rootFolder, resolveImageFolder = true)
            assertEquals(3, children.size)
            assertIs<BookFile>(children.first { it.name == "vol1.cbz" })
            assertIs<BookFolder>(children.first { it.name == "images" })
            assertIs<Folder>(children.first { it.name == "nested" })

            val bookFile = children.first { it.name == "vol1.cbz" }
            assertEquals(6L, client.fileSize(bookFile.path))
            assertEquals(9L, client.fileSize(tempRoot.absolutePathString()))

            val bytes = client.source(bookFile).use { it.readByteArray() }
            assertContentEquals(byteArrayOf(1, 2, 3, 4, 5, 6), bytes)

            client.seekableInputStream(bookFile).use { stream ->
                assertEquals(6L, stream.length())
                assertEquals(2L, stream.seek(2L, SeekableInputStream.SEEK_SET))
                val buf = ByteArray(2)
                assertEquals(2, stream.read(buf))
                assertContentEquals(byteArrayOf(3, 4), buf)
                assertEquals(5L, stream.seek(-1L, SeekableInputStream.SEEK_END))
                assertEquals(5L, stream.position())
            }
        } finally {
            tempRoot.toFile().deleteRecursively()
        }
    }
}
