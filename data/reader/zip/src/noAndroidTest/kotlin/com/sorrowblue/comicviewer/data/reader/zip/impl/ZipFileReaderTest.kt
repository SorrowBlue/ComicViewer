/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.reader.zip.impl

import com.sorrowblue.comicviewer.data.storage.client.SeekableInputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.buffered
import kotlinx.io.readByteArray

class ZipFileReaderTest {

    @Test
    fun constructorDoesNotPerformIoUntilFirstSuspendCall() = runTest {
        val zipBytes = buildStoredZip(
            "page2.jpg" to byteArrayOf(10, 20, 30),
            "page1.png" to byteArrayOf(1, 2, 3, 4),
            "notes.txt" to byteArrayOf(99),
        )
        val stream = FakeSeekableInputStream(zipBytes)

        val reader = ZipFileReader(
            seekableInputStream = stream,
            supportedExtension = setOf("jpg", "png"),
            dispatcher = StandardTestDispatcher(testScheduler),
        )

        // Instantiation must not touch the underlying stream
        assertEquals(0, stream.ioCallCount)

        assertEquals(2, reader.pageCount())
        assertTrue(stream.ioCallCount > 0)

        // Entries are sorted by name and filtered by supported extensions
        assertEquals("page1.png", reader.fileName(0))
        assertEquals("page2.jpg", reader.fileName(1))
        assertEquals(4L, reader.fileSize(0))
        assertEquals(3L, reader.fileSize(1))

        val ioCountAfterMetadata = stream.ioCallCount
        // Subsequent metadata lookups use cached entries without extra I/O
        assertEquals(2, reader.pageCount())
        assertEquals("page1.png", reader.fileName(0))
        assertEquals(ioCountAfterMetadata, stream.ioCallCount)

        val page0 = reader.source(0).buffered().use { it.readByteArray() }
        assertContentEquals(byteArrayOf(1, 2, 3, 4), page0)

        val sinkBuffer = Buffer()
        reader.extractTo(1, sinkBuffer)
        assertContentEquals(byteArrayOf(10, 20, 30), sinkBuffer.readByteArray())

        reader.close()
        assertTrue(stream.isClosed)
        assertFailsWith<IllegalStateException> {
            reader.pageCount()
        }
    }

    @Test
    fun recoversAfterTransientReadFailureWithoutClosingStream() = runTest {
        val zipBytes = buildStoredZip(
            "01.jpg" to byteArrayOf(7, 8, 9),
        )
        val stream = FakeSeekableInputStream(zipBytes)
        val reader = ZipFileReader(
            seekableInputStream = stream,
            supportedExtension = setOf("jpg"),
            dispatcher = StandardTestDispatcher(testScheduler),
        )

        // Force initial open/getEntries failure
        stream.failReads = true
        assertFailsWith<Throwable> {
            reader.source(0)
        }
        assertFalse(stream.isClosed)

        // Next call re-opens ArchiveReader cleanly and extracts entry
        stream.failReads = false
        val extracted = reader.source(0).buffered().use { it.readByteArray() }
        assertContentEquals(byteArrayOf(7, 8, 9), extracted)

        reader.close()
        assertTrue(stream.isClosed)
    }
}

private class FakeSeekableInputStream(private val data: ByteArray) : SeekableInputStream {
    private var pos: Int = 0
    var ioCallCount: Int = 0
        private set
    var isClosed: Boolean = false
        private set
    var failReads: Boolean = false

    override fun read(buf: ByteArray): Int = read(buf, 0, buf.size)

    override fun read(buf: ByteArray, offset: Int, length: Int): Int {
        check(!isClosed) { "Stream is already closed" }
        ioCallCount++
        if (failReads) {
            error("Simulated read failure")
        }
        if (length == 0) return 0
        if (pos >= data.size) return -1
        val toRead = minOf(length, data.size - pos)
        data.copyInto(buf, destinationOffset = offset, startIndex = pos, endIndex = pos + toRead)
        pos += toRead
        return toRead
    }

    override fun seek(offset: Long, whence: Int): Long {
        check(!isClosed) { "Stream is already closed" }
        ioCallCount++
        val target = when (whence) {
            SeekableInputStream.SEEK_SET -> offset
            SeekableInputStream.SEEK_CUR -> pos + offset
            SeekableInputStream.SEEK_END -> data.size + offset
            else -> throw IllegalArgumentException("Invalid whence: $whence")
        }
        pos = target.toInt().coerceIn(0, data.size)
        return pos.toLong()
    }

    override fun seek(position: Long): Long = seek(position, SeekableInputStream.SEEK_SET)

    override fun position(): Long {
        check(!isClosed) { "Stream is already closed" }
        ioCallCount++
        return pos.toLong()
    }

    override fun length(): Long {
        check(!isClosed) { "Stream is already closed" }
        ioCallCount++
        return data.size.toLong()
    }

    override fun close() {
        isClosed = true
    }
}

private fun buildStoredZip(vararg entries: Pair<String, ByteArray>): ByteArray {
    val out = Buffer()
    var offset = 0
    data class CdRecord(val nameBytes: ByteArray, val crc: Int, val size: Int, val localOffset: Int)
    val cdRecords = mutableListOf<CdRecord>()

    for (entry in entries) {
        val name = entry.first
        val payload = entry.second
        val nameBytes = name.encodeToByteArray()
        val crc = crc32(payload)
        val localOffset = offset

        out.writeIntLe(0x04034b50) // Local file header signature
        out.writeShortLe(20) // Version needed to extract
        out.writeShortLe(0) // General purpose bit flag
        out.writeShortLe(0) // Compression method (0 = stored)
        out.writeShortLe(0) // Last mod file time
        out.writeShortLe(0) // Last mod file date
        out.writeIntLe(crc)
        out.writeIntLe(payload.size) // Compressed size
        out.writeIntLe(payload.size) // Uncompressed size
        out.writeShortLe(nameBytes.size)
        out.writeShortLe(0) // Extra field length
        out.write(nameBytes)
        out.write(payload)

        offset += 30 + nameBytes.size + payload.size
        cdRecords += CdRecord(nameBytes, crc, payload.size, localOffset)
    }

    val cdOffset = offset
    var cdSize = 0
    for (rec in cdRecords) {
        out.writeIntLe(0x02014b50) // Central directory file header signature
        out.writeShortLe(20) // Version made by
        out.writeShortLe(20) // Version needed to extract
        out.writeShortLe(0) // Flags
        out.writeShortLe(0) // Compression method
        out.writeShortLe(0) // Mod time
        out.writeShortLe(0) // Mod date
        out.writeIntLe(rec.crc)
        out.writeIntLe(rec.size)
        out.writeIntLe(rec.size)
        out.writeShortLe(rec.nameBytes.size)
        out.writeShortLe(0) // Extra length
        out.writeShortLe(0) // Comment length
        out.writeShortLe(0) // Disk number start
        out.writeShortLe(0) // Internal file attributes
        out.writeIntLe(0) // External file attributes
        out.writeIntLe(rec.localOffset)
        out.write(rec.nameBytes)
        cdSize += 46 + rec.nameBytes.size
    }

    out.writeIntLe(0x06054b50) // End of central directory signature
    out.writeShortLe(0) // Number of this disk
    out.writeShortLe(0) // Disk where central directory starts
    out.writeShortLe(cdRecords.size)
    out.writeShortLe(cdRecords.size)
    out.writeIntLe(cdSize)
    out.writeIntLe(cdOffset)
    out.writeShortLe(0) // Comment length

    return out.readByteArray()
}

private fun Buffer.writeShortLe(value: Int) {
    writeByte((value and 0xFF).toByte())
    writeByte(((value ushr 8) and 0xFF).toByte())
}

private fun Buffer.writeIntLe(value: Int) {
    writeByte((value and 0xFF).toByte())
    writeByte(((value ushr 8) and 0xFF).toByte())
    writeByte(((value ushr 16) and 0xFF).toByte())
    writeByte(((value ushr 24) and 0xFF).toByte())
}

private fun crc32(bytes: ByteArray): Int {
    var crc = -1
    for (b in bytes) {
        crc = crc xor (b.toInt() and 0xFF)
        repeat(8) {
            crc = if ((crc and 1) != 0) {
                (crc ushr 1) xor 0xEDB88320.toInt()
            } else {
                crc ushr 1
            }
        }
    }
    return crc.inv()
}
