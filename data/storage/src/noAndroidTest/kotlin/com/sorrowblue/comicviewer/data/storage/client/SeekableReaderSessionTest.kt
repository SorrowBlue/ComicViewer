/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.client

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class SeekableReaderSessionTest {

    @Test
    fun opensLazilyAndReusesActiveReader() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val stream = RecordingSeekableInputStream()
        val openedReaders = mutableListOf<FakeCloseableReader>()
        val session = SeekableReaderSession(stream, dispatcher) { borrowedStream ->
            FakeCloseableReader(borrowedStream).also { openedReaders += it }
        }

        assertEquals(0, openedReaders.size)
        assertEquals(emptyList(), stream.seekHistory)

        val first = session.withReader { reader, _ -> reader }
        val second = session.withReader { reader, _ -> reader }

        assertEquals(1, openedReaders.size)
        assertSame(first, second)
        assertEquals(listOf(0L), stream.seekHistory)

        session.close()
        assertTrue(first.closed)
        assertEquals(1, stream.closeCount)
    }

    @Test
    fun borrowedStreamShieldsUnderlyingStreamFromReaderClose() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val stream = RecordingSeekableInputStream()
        stream.seek(42L)
        stream.seekHistory.clear()

        val openedReaders = mutableListOf<FakeCloseableReader>()
        val session = SeekableReaderSession(stream, dispatcher) { borrowedStream ->
            FakeCloseableReader(borrowedStream).also { openedReaders += it }
        }

        assertFailsWith<IllegalStateException> {
            session.withReader { _, _ ->
                stream.seek(128L)
                error("Interrupted read")
            }
        }

        // FakeCloseableReader.close() calls borrowedStream.close(), which must NOT close `stream`
        assertEquals(1, openedReaders.size)
        assertTrue(openedReaders[0].closed)
        assertFalse(stream.closed)
        assertEquals(0, stream.closeCount)

        val reopened = session.withReader { reader, _ -> reader }
        assertEquals(2, openedReaders.size)
        assertFalse(reopened.closed)
        assertEquals(0L, stream.position())

        session.close()
        assertTrue(reopened.closed)
        assertTrue(stream.closed)
        assertEquals(1, stream.closeCount)
    }

    @Test
    fun metadataCachesAcrossReaderRecoveryWithoutReopening() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val stream = RecordingSeekableInputStream()
        var openCount = 0
        var metadataLoadCount = 0
        val session = SeekableReaderSession(
            stream = stream,
            dispatcher = dispatcher,
            open = { borrowedStream ->
                openCount++
                FakeCloseableReader(borrowedStream)
            },
            loadMetadata = {
                metadataLoadCount++
                "toc-entries"
            },
        )

        assertEquals("toc-entries", session.metadata())
        assertEquals(1, openCount)
        assertEquals(1, metadataLoadCount)

        // Simulate mid-read cancellation closing the active reader
        assertFailsWith<IllegalStateException> {
            session.withReader { _, _ -> error("Cancelled") }
        }

        // Cached metadata lookup must return immediately without reopening the reader
        assertEquals("toc-entries", session.metadata())
        assertEquals(1, openCount)
        assertEquals(1, metadataLoadCount)

        // Subsequent withReader reopens the reader but reuses the already cached metadata
        val seenMetadata = session.withReader { _, metadata -> metadata }
        assertEquals("toc-entries", seenMetadata)
        assertEquals(2, openCount)
        assertEquals(1, metadataLoadCount)

        session.close()
        assertFailsWith<IllegalStateException> {
            session.metadata()
        }
        assertFailsWith<IllegalStateException> {
            session.checkOpen()
        }
    }

    @Test
    fun closeDuringActiveReadDefersResourceCleanupUntilReadCompletes() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val stream = RecordingSeekableInputStream()
        lateinit var openedReader: FakeCloseableReader
        val session = SeekableReaderSession(stream, dispatcher) { borrowedStream ->
            FakeCloseableReader(borrowedStream).also { openedReader = it }
        }
        val enteredRead = CompletableDeferred<Unit>()
        val finishRead = CompletableDeferred<Unit>()

        val readJob = launch {
            session.withReader { _, _ ->
                enteredRead.complete(Unit)
                finishRead.await()
            }
        }
        enteredRead.await()

        // Non-blocking close while read is still in flight
        session.close()
        assertFalse(openedReader.closed)
        assertFalse(stream.closed)

        // Once the active read finishes, finally handoff closes both reader and stream once
        finishRead.complete(Unit)
        readJob.join()

        assertTrue(openedReader.closed)
        assertTrue(stream.closed)
        assertEquals(1, stream.closeCount)
    }

    @Test
    fun queuedCancelledCallerExitsBeforeAcquiringReader() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val stream = RecordingSeekableInputStream()
        val session = SeekableReaderSession(stream, dispatcher) { borrowedStream ->
            FakeCloseableReader(borrowedStream)
        }
        val enteredFirst = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        var secondExecuted = false

        val firstJob = launch {
            session.withReader { _, _ ->
                enteredFirst.complete(Unit)
                releaseFirst.await()
            }
        }
        enteredFirst.await()

        val secondJob = launch {
            session.withReader { _, _ ->
                secondExecuted = true
            }
        }
        secondJob.cancel()
        secondJob.join()

        releaseFirst.complete(Unit)
        firstJob.join()

        assertFalse(secondExecuted)
        session.close()
    }
}

private class FakeCloseableReader(private val borrowedStream: SeekableInputStream) :
    AutoCloseable {
    var closed: Boolean = false
        private set

    override fun close() {
        closed = true
        borrowedStream.close()
    }
}

private class RecordingSeekableInputStream : SeekableInputStream {
    private var currentPos: Long = 0L
    val seekHistory = mutableListOf<Long>()
    var closeCount: Int = 0
        private set
    val closed: Boolean
        get() = closeCount > 0

    override fun read(buf: ByteArray): Int = -1

    override fun read(buf: ByteArray, offset: Int, length: Int): Int = -1

    override fun seek(offset: Long, whence: Int): Long {
        currentPos = offset
        seekHistory += offset
        return currentPos
    }

    override fun seek(position: Long): Long = seek(position, SeekableInputStream.SEEK_SET)

    override fun position(): Long = currentPos

    override fun length(): Long = 256L

    override fun close() {
        closeCount++
    }
}
