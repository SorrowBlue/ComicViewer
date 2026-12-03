/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.smb.impl

import com.sorrowblue.comicviewer.data.storage.client.SeekableInputStream
import com.sorrowblue.kmcifs.client.SmbRandomAccessFile
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.Job

@OptIn(ExperimentalAtomicApi::class)
internal class SmbSeekableInputStream(
    private val raf: SmbRandomAccessFile,
    private val onClose: () -> Unit = {},
) : SeekableInputStream {
    private val closed = AtomicBoolean(false)

    override var callerJob: Job?
        get() = raf.callerJob
        set(value) {
            raf.callerJob = value
        }
    override fun read(buf: ByteArray): Int = raf.read(buf)

    override fun read(buf: ByteArray, offset: Int, length: Int): Int = raf.read(buf, offset, length)

    override fun seek(offset: Long, whence: Int): Long {
        val target = when (whence) {
            SeekableInputStream.SEEK_SET -> offset
            SeekableInputStream.SEEK_CUR -> raf.position + offset
            SeekableInputStream.SEEK_END -> raf.length + offset
            else -> throw IllegalArgumentException("Invalid whence: $whence")
        }
        raf.seek(target)
        return raf.position
    }

    override fun seek(position: Long): Long {
        raf.seek(position)
        return raf.position
    }

    override fun position(): Long = raf.position
    override fun length(): Long = raf.length
    override fun close() {
        if (!closed.compareAndSet(expectedValue = false, newValue = true)) return
        try {
            val _ = runCatching { raf.close() }
        } finally {
            onClose()
        }
    }
}
