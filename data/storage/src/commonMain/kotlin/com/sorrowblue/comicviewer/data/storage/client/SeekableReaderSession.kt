/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.client

import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Manages serialized, cancellable I/O access, immutable metadata caching, and automatic reopen
 * recovery for a stateful reader [R] backed by a reusable [SeekableInputStream].
 *
 * When a read fails or is cancelled mid-stream, the active [R] instance is closed while keeping
 * [stream] open (via a non-closing wrapper) so the next call seeks back to `0` and opens a clean
 * reader without reconnecting the underlying storage. Once loaded, immutable [M] metadata stays
 * cached for the lifetime of this session.
 *
 * @param R Type of the underlying stateful reader.
 * @param M Type of the immutable metadata loaded once from [R].
 * @param stream Underlying random-access stream shared across reader reopens.
 * @param dispatcher Coroutine dispatcher used for blocking I/O and native reader operations.
 * @param open Factory that opens a fresh reader from a non-closing [SeekableInputStream] at `0`.
 * @param loadMetadata Loader invoked once against an open reader to cache [M] metadata.
 */
class SeekableReaderSession<R : AutoCloseable, M : Any>(
    private val stream: SeekableInputStream,
    private val dispatcher: CoroutineDispatcher,
    private val open: suspend (SeekableInputStream) -> R,
    private val loadMetadata: suspend (R) -> M,
) : AutoCloseable {

    private val nonClosingStream: SeekableInputStream = stream.nonClosing()
    private val mutex = Mutex()

    @Volatile
    private var closed = false

    @Volatile
    private var cachedMetadata: M? = null

    private var resourcesClosed = false
    private var activeReader: R? = null

    /**
     * Verifies that this session has not been closed.
     *
     * @throws IllegalStateException if [close] has already been invoked.
     */
    fun checkOpen() {
        check(!closed) { "Reader session is already closed" }
    }

    /**
     * Returns the cached metadata [M], opening the reader once to load it if not yet cached.
     *
     * @return Cached or newly loaded metadata [M].
     */
    suspend fun metadata(): M {
        checkOpen()
        cachedMetadata?.let { return it }
        return withLockAndCleanup {
            checkOpen()
            cachedMetadata ?: runIoWithRecovery { reader ->
                loadMetadata(reader).also { cachedMetadata = it }
            }
        }
    }

    /**
     * Executes [block] on [dispatcher] with an open reader [R] and cached metadata [M] while
     * propagating the caller's coroutine job to [stream].
     *
     * If [block] throws or is cancelled, the active reader is closed so the next call reopens a
     * clean reader from offset `0`.
     *
     * @param block Operation to perform with the active reader and metadata.
     * @return Result of [block].
     */
    suspend fun <T> withReader(block: suspend (reader: R, metadata: M) -> T): T =
        withLockAndCleanup {
            checkOpen()
            runIoWithRecovery { reader ->
                val metadata = cachedMetadata ?: loadMetadata(reader).also { cachedMetadata = it }
                block(reader, metadata)
            }
        }

    override fun close() {
        closed = true
        tryCloseIfRequested()
    }

    private suspend fun <T> withLockAndCleanup(block: suspend () -> T): T = try {
        mutex.withLock {
            block()
        }
    } finally {
        tryCloseIfRequested()
    }

    private suspend fun <T> runIoWithRecovery(block: suspend (R) -> T): T =
        withContext(dispatcher) {
            stream.withCallerJob {
                val reader = activeReader ?: run {
                    stream.seek(0L)
                    open(nonClosingStream).also { activeReader = it }
                }
                runCatching {
                    block(reader)
                }.onFailure {
                    reader.closeQuietly()
                    activeReader = null
                }.getOrThrow()
            }
        }

    private fun tryCloseIfRequested() {
        if (closed && mutex.tryLock()) {
            try {
                closeResourcesLocked()
            } finally {
                mutex.unlock()
            }
        }
    }

    private fun closeResourcesLocked() {
        if (resourcesClosed) return
        resourcesClosed = true
        try {
            activeReader?.closeQuietly()
            activeReader = null
        } finally {
            stream.close()
        }
    }

    companion object {
        /**
         * Creates a [SeekableReaderSession] that does not require custom metadata (`M = Unit`).
         *
         * @param R Type of the underlying stateful reader.
         * @param stream Underlying random-access stream shared across reader reopens.
         * @param dispatcher Coroutine dispatcher used for blocking I/O and native reader operations.
         * @param open Factory that opens a fresh reader from a non-closing [SeekableInputStream].
         * @return Configured [SeekableReaderSession].
         */
        operator fun <R : AutoCloseable> invoke(
            stream: SeekableInputStream,
            dispatcher: CoroutineDispatcher,
            open: suspend (SeekableInputStream) -> R,
        ): SeekableReaderSession<R, Unit> = SeekableReaderSession(
            stream = stream,
            dispatcher = dispatcher,
            open = open,
            loadMetadata = {},
        )
    }
}

private fun SeekableInputStream.nonClosing(): SeekableInputStream =
    object : SeekableInputStream by this {
        override fun close() = Unit
    }

@Suppress("TooGenericExceptionCaught")
private fun AutoCloseable.closeQuietly() {
    try {
        close()
    } catch (_: Throwable) {
    }
}
