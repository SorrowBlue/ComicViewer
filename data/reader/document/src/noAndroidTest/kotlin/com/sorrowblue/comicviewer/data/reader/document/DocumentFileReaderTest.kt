/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.reader.document

import com.sorrowblue.comicviewer.data.storage.client.SeekableInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.buffered
import kotlinx.io.readByteArray

class DocumentFileReaderTest {

    @Test
    fun constructorDoesNotPerformIoAndRendersPagesLazily() = runTest {
        val pdfBytes = buildMinimalPdf(pageCount = 2)
        val stream = FakePdfSeekableInputStream(pdfBytes)
        val reader = DocumentFileReader(
            seekableInputStream = stream,
            dispatcher = StandardTestDispatcher(testScheduler),
        )

        assertEquals(0, stream.ioCallCount)
        assertEquals("0", reader.fileName(0))
        assertEquals(0, stream.ioCallCount)

        assertEquals(2, reader.pageCount())
        assertTrue(stream.ioCallCount > 0)

        val ioCountAfterPageCount = stream.ioCallCount
        assertEquals(2, reader.pageCount())
        assertEquals(ioCountAfterPageCount, stream.ioCallCount)

        val rendered = reader.source(0).buffered().use { it.readByteArray() }
        assertTrue(rendered.isNotEmpty())

        val sinkBuffer = Buffer()
        reader.extractTo(1, sinkBuffer)
        assertTrue(sinkBuffer.readByteArray().isNotEmpty())
        assertEquals(1L, reader.fileSize(1))

        reader.close()
        assertTrue(stream.isClosed)
        assertFailsWith<IllegalStateException> {
            reader.fileName(0)
        }
    }

    @Test
    fun recoversAfterTransientReadFailureWithoutClosingStream() = runTest {
        val pdfBytes = buildMinimalPdf(pageCount = 1)
        val stream = FakePdfSeekableInputStream(pdfBytes)
        val reader = DocumentFileReader(
            seekableInputStream = stream,
            dispatcher = StandardTestDispatcher(testScheduler),
        )

        stream.failReads = true
        assertFailsWith<Throwable> {
            reader.pageCount()
        }
        assertFalse(stream.isClosed)

        stream.failReads = false
        assertEquals(1, reader.pageCount())

        reader.close()
        assertTrue(stream.isClosed)
    }
}

private class FakePdfSeekableInputStream(private val data: ByteArray) : SeekableInputStream {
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
            error("Simulated PDF read failure")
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

private fun buildMinimalPdf(pageCount: Int): ByteArray {
    val sb = StringBuilder()
    sb.append("%PDF-1.4\n")
    val offsets = mutableListOf<Int>()

    offsets += sb.length
    sb.append(
        """
        1 0 obj
        << /Type /Catalog /Pages 2 0 R >>
        endobj
        """.trimIndent(),
    ).append('\n')

    val kidsRefs = (0 until pageCount).joinToString(" ") { "${it + 3} 0 R" }
    offsets += sb.length
    sb.append(
        """
        2 0 obj
        << /Type /Pages /Kids [$kidsRefs] /Count $pageCount >>
        endobj
        """.trimIndent(),
    ).append('\n')

    repeat(pageCount) { index ->
        val objNum = index + 3
        offsets += sb.length
        sb.append(
            """
            $objNum 0 obj
            << /Type /Page /Parent 2 0 R /MediaBox [0 0 72 72] >>
            endobj
            """.trimIndent(),
        ).append('\n')
    }

    val xrefOffset = sb.length
    val totalObjects = offsets.size + 1
    sb.append("xref\n0 $totalObjects\n")
    sb.append("0000000000 65535 f \n")
    for (offset in offsets) {
        sb.append(offset.toString().padStart(10, '0')).append(" 00000 n \n")
    }
    sb.append("trailer\n<< /Size $totalObjects /Root 1 0 R >>\n")
    sb.append(
        """
        startxref
        $xrefOffset
        %%EOF
        """.trimIndent(),
    ).append('\n')
    return sb.toString().encodeToByteArray()
}
