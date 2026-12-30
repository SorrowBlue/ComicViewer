/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.device.impl

import java.nio.file.Files
import kotlin.io.path.absolutePathString
import kotlin.io.path.exists
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSource
import kotlinx.io.buffered

class DownloadFileStorageImplTest {

    @Test
    fun saveFileAtomically_writesAndOverwritesAndCleansPartOnFailure() = runTest {
        val tempRoot = Files.createTempDirectory("download_storage_file_test")
        try {
            val storage = DownloadFileStorageImpl(
                dispatcher = StandardTestDispatcher(testScheduler),
                rootPathProvider = { tempRoot.absolutePathString() },
            )
            val targetPath = tempRoot.resolve("bookshelf_1/series/vol1.cbz").absolutePathString()

            val bytes1 = byteArrayOf(1, 2, 3, 4)
            val written1 = storage.saveFileAtomically(
                targetPath = targetPath,
                source = Buffer().apply { write(bytes1) },
            )
            assertEquals(4L, written1)
            assertTrue(storage.exists(targetPath))
            assertFalse(storage.exists(DownloadStoragePath.partPath(targetPath)))
            assertContentEquals(bytes1, java.nio.file.Path.of(targetPath).readBytes())

            // Overwrite with new contents
            val bytes2 = byteArrayOf(9, 8, 7, 6, 5)
            val written2 = storage.saveFileAtomically(
                targetPath = targetPath,
                source = Buffer().apply { write(bytes2) },
            )
            assertEquals(5L, written2)
            assertContentEquals(bytes2, java.nio.file.Path.of(targetPath).readBytes())

            // Failure during copy cleans up .part file and preserves existing target
            val failingSource = object : RawSource {
                override fun readAtMostTo(sink: Buffer, byteCount: Long): Long =
                    throw CancellationException("Aborted")

                override fun close() = Unit
            }.buffered()
            assertFailsWith<CancellationException> {
                storage.saveFileAtomically(
                    targetPath = tempRoot.resolve("bookshelf_1/fail.cbz").absolutePathString(),
                    source = failingSource,
                )
            }
            assertFalse(
                storage.exists(tempRoot.resolve("bookshelf_1/fail.cbz").absolutePathString()),
            )
            assertFalse(
                storage.exists(tempRoot.resolve("bookshelf_1/fail.cbz.part").absolutePathString()),
            )
        } finally {
            tempRoot.toFile().deleteRecursively()
        }
    }

    @Test
    fun saveFolderAtomically_savesEntriesAndCleansPartDirOnError() = runTest {
        val tempRoot = Files.createTempDirectory("download_storage_folder_test")
        try {
            val storage = DownloadFileStorageImpl(
                dispatcher = StandardTestDispatcher(testScheduler),
                rootPathProvider = { tempRoot.absolutePathString() },
            )
            val targetDir = tempRoot.resolve("bookshelf_1/chapter1").absolutePathString()
            val progressSnapshots = mutableListOf<Triple<Int, Int, Long>>()

            val total = storage.saveFolderAtomically(
                targetPath = targetDir,
                entries = listOf(
                    "001.jpg" to { Buffer().apply { write(byteArrayOf(1, 2, 3)) } },
                    "002.jpg" to { Buffer().apply { write(byteArrayOf(4, 5)) } },
                ),
                onProgress = { done, totalFiles, bytes ->
                    progressSnapshots.add(Triple(done, totalFiles, bytes))
                },
            )
            assertEquals(5L, total)
            assertEquals(5L, storage.fileSize(targetDir))
            assertFalse(storage.exists(DownloadStoragePath.partPath(targetDir)))
            assertTrue(progressSnapshots.any { it == Triple(2, 2, 5L) })

            val failDir = tempRoot.resolve("bookshelf_1/chapter2").absolutePathString()
            assertFailsWith<IOException> {
                storage.saveFolderAtomically(
                    targetPath = failDir,
                    entries = listOf(
                        "001.jpg" to { Buffer().apply { write(byteArrayOf(1)) } },
                        "002.jpg" to { throw IOException("Network dropped") },
                    ),
                )
            }
            assertFalse(storage.exists(failDir))
            assertFalse(storage.exists(DownloadStoragePath.partPath(failDir)))
        } finally {
            tempRoot.toFile().deleteRecursively()
        }
    }

    @Test
    fun usageCleanupPruneAndDeleteAll() = runTest {
        val tempRoot = Files.createTempDirectory("download_storage_ops_test")
        try {
            val storage = DownloadFileStorageImpl(
                dispatcher = StandardTestDispatcher(testScheduler),
                rootPathProvider = { tempRoot.absolutePathString() },
            )
            val book1 = tempRoot.resolve("bookshelf_1/series/vol1.cbz")
            val book2 = tempRoot.resolve("bookshelf_1/series/vol2.cbz")
            val orphanPart = tempRoot.resolve("bookshelf_1/series/stale.cbz.part")
            val orphanPartDir = tempRoot.resolve("bookshelf_1/stale_dir.part")
            Files.createDirectories(book1.parent)
            Files.createDirectories(orphanPartDir)
            book1.writeBytes(byteArrayOf(1, 2, 3))
            book2.writeBytes(byteArrayOf(4, 5))
            orphanPart.writeBytes(byteArrayOf(9, 9, 9, 9))
            orphanPartDir.resolve("tmp.jpg").writeBytes(byteArrayOf(7, 7))

            assertEquals(11L, storage.totalUsedBytes())

            storage.cleanupOrphanedPartFiles()
            assertFalse(orphanPart.exists())
            assertFalse(orphanPartDir.exists())
            assertEquals(5L, storage.totalUsedBytes())

            // Deleting book1 keeps series dir because book2 remains
            storage.deletePathAndPruneEmptyParents(book1.absolutePathString())
            assertFalse(book1.exists())
            assertTrue(book1.parent.exists())

            // Deleting book2 prunes series and bookshelf_1 while keeping tempRoot
            storage.deletePathAndPruneEmptyParents(book2.absolutePathString())
            assertFalse(book2.parent.exists())
            assertFalse(book2.parent.parent.exists())
            assertTrue(tempRoot.exists())

            // deleteAll clears remaining files inside root
            val extra = tempRoot.resolve("bookshelf_2/x.cbz")
            Files.createDirectories(extra.parent)
            extra.writeBytes(byteArrayOf(1))
            storage.deleteAll()
            assertEquals(0L, storage.totalUsedBytes())
            assertTrue(tempRoot.exists())
        } finally {
            tempRoot.toFile().deleteRecursively()
        }
    }
}
