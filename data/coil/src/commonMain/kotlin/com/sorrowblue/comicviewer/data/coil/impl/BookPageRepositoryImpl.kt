/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.coil.impl

import com.sorrowblue.comicviewer.data.coil.closeQuietly
import com.sorrowblue.comicviewer.domain.model.book.BookPageImage
import com.sorrowblue.comicviewer.domain.model.book.BookPageSession
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.bookshelf.ShareContents
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.common.IoDispatcher
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.BookFolder
import com.sorrowblue.comicviewer.domain.repository.BookPageRepository
import com.sorrowblue.comicviewer.domain.repository.BookshelfRepository
import com.sorrowblue.comicviewer.domain.repository.DownloadRepository
import com.sorrowblue.comicviewer.domain.repository.download.LocalDownloadReader
import com.sorrowblue.comicviewer.domain.repository.file.BookFileReader
import com.sorrowblue.comicviewer.domain.repository.storage.RemoteStorageClient
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.Buffer
import kotlinx.io.Source
import kotlinx.io.readByteArray

internal data class BookPageReadResult(val source: Source, val fromMemoryCache: Boolean)

internal interface BookPageReaderScope {
    suspend fun readPage(pageIndex: Int): BookPageReadResult
}

internal class PageByteLruCache(
    private val maxEntries: Int = DEFAULT_MAX_CACHED_PAGES_PER_BOOK,
    private val maxBytes: Int = DEFAULT_MAX_CACHED_BYTES_PER_BOOK,
) {
    private val entries = LinkedHashMap<Int, ByteArray>()
    private var totalBytes: Int = 0

    fun get(pageIndex: Int): ByteArray? {
        val value = entries.remove(pageIndex) ?: return null
        entries[pageIndex] = value
        return value
    }

    fun put(pageIndex: Int, bytes: ByteArray) {
        entries.remove(pageIndex)?.let { totalBytes -= it.size }
        if (bytes.size > maxBytes) return
        entries[pageIndex] = bytes
        totalBytes += bytes.size
        val iterator = entries.entries.iterator()
        while ((entries.size > maxEntries || totalBytes > maxBytes) && iterator.hasNext()) {
            val eldest = iterator.next()
            totalBytes -= eldest.value.size
            iterator.remove()
        }
    }

    fun clear() {
        entries.clear()
        totalBytes = 0
    }
}

private const val DEFAULT_MAX_CACHED_PAGES_PER_BOOK = 4
private const val DEFAULT_MAX_CACHED_BYTES_PER_BOOK = 16 * 1024 * 1024

@Inject
@ContributesBinding(AppScope::class)
internal class BookPageRepositoryImpl(private val bookPageReaderPool: BookPageReaderPool) :
    BookPageRepository {

    override suspend fun openSession(book: Book): BookPageSession =
        bookPageReaderPool.acquireLease(book)

    override suspend fun closeIdleReaders() = bookPageReaderPool.closeIdleReaders()

    override suspend fun closeReadersFor(bookshelfId: BookshelfId, pathPrefix: String?) =
        bookPageReaderPool.closeReadersFor(bookshelfId, pathPrefix)
}

/**
 * Reference-counted pool of [BookFileReader] handles keyed by immutable book coordinates.
 *
 * Keeps archive central directories and remote file handles warm while a reading screen holds a
 * [BookPageSession] lease, while ensuring in-flight Coil fetchers temporarily increment the same
 * entry's reference count so handles are physically closed only when both screen leases and active
 * fetches reach zero.
 */
@SingleIn(AppScope::class)
@Inject
internal class BookPageReaderPool(
    private val remoteStorageClientFactory: RemoteStorageClient.Factory,
    private val bookshelfRepository: BookshelfRepository,
    private val downloadRepository: DownloadRepository,
    private val localDownloadReader: LocalDownloadReader,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val poolMutex = Mutex()
    private val entries = mutableMapOf<PoolKey, PooledEntry>()
    private val cleanupScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    @OptIn(ExperimentalAtomicApi::class)
    suspend fun acquireLease(book: Book): BookPageSession {
        val descriptor = BookDescriptor.from(book)
        val entry = poolMutex.withLock {
            val pooled = entries.getOrPut(descriptor.key) { PooledEntry(descriptor) }
            pooled.leaseCount += 1
            pooled
        }
        val released = AtomicBoolean(false)
        return BookPageSession {
            if (released.compareAndSet(expectedValue = false, newValue = true)) {
                val _ = cleanupScope.launch {
                    releaseLease(descriptor.key, entry)
                }
            }
        }
    }

    suspend fun <T> withPageReader(
        image: BookPageImage,
        block: suspend (BookPageReaderScope) -> T,
    ): T {
        val descriptor = BookDescriptor.from(image)
        val entry = poolMutex.withLock {
            val pooled = entries.getOrPut(descriptor.key) { PooledEntry(descriptor) }
            pooled.activeBorrowCount += 1
            pooled
        }
        return try {
            entry.withSerializedScope(block)
        } finally {
            withContext(NonCancellable) {
                releaseBorrow(descriptor.key, entry)
            }
        }
    }

    suspend fun closeIdleReaders() {
        val idleEntries = poolMutex.withLock {
            val toClose = mutableListOf<PooledEntry>()
            entries.values.forEach { entry ->
                if (entry.activeBorrowCount <= 0) {
                    entry.closeReaderWhenIdle = false
                    toClose += entry
                } else {
                    entry.closeReaderWhenIdle = true
                }
            }
            toClose
        }
        idleEntries.forEach { it.closeReader() }
    }

    suspend fun closeReadersFor(bookshelfId: BookshelfId, pathPrefix: String? = null) {
        val normalizedPrefix = pathPrefix?.trimEnd('/', '\\')
        val matchingEntries = poolMutex.withLock {
            val matched = entries.entries.filter { (_, entry) ->
                entry.matchesTarget(bookshelfId, normalizedPrefix)
            }
            val toClose = matched.map { (key, entry) ->
                entries.remove(key)
                entry.leaseCount = 0
                entry.closeReaderWhenIdle = true
                entry
            }
            toClose
        }
        matchingEntries.forEach { it.closeReaderAndClearCache() }
    }

    suspend fun clearPageCache(bookshelfId: BookshelfId, paths: Set<String> = emptySet()) {
        val matchingEntries = poolMutex.withLock {
            entries.values.filter { entry ->
                entry.bookshelfId == bookshelfId &&
                    (paths.isEmpty() || entry.path in paths)
            }
        }
        matchingEntries.forEach { it.clearPageCache() }
    }

    suspend fun closeAll() {
        val idleEntries = poolMutex.withLock {
            val allEntries = entries.values.toList()
            entries.clear()
            allEntries.forEach { it.leaseCount = 0 }
            allEntries.filter { it.activeBorrowCount == 0 }
        }
        idleEntries.forEach { it.closeReader() }
    }

    private suspend fun releaseLease(key: PoolKey, entry: PooledEntry) {
        val shouldClose = poolMutex.withLock {
            if (entry.leaseCount > 0) {
                entry.leaseCount -= 1
            }
            detachIfUnusedLocked(key, entry)
        }
        if (shouldClose) {
            entry.closeReader()
        }
    }

    private suspend fun releaseBorrow(key: PoolKey, entry: PooledEntry) {
        val shouldClose = poolMutex.withLock {
            entry.activeBorrowCount -= 1
            val detached = detachIfUnusedLocked(key, entry)
            val pendingClose = entry.activeBorrowCount <= 0 && entry.closeReaderWhenIdle
            if (pendingClose) {
                entry.closeReaderWhenIdle = false
            }
            detached || pendingClose
        }
        if (shouldClose) {
            entry.closeReader()
        }
    }

    private fun detachIfUnusedLocked(key: PoolKey, entry: PooledEntry): Boolean {
        val unused = entry.leaseCount <= 0 && entry.activeBorrowCount <= 0
        if (unused && entries[key] === entry) {
            entries.remove(key)
        }
        return unused
    }

    @OptIn(InternalDataApi::class)
    private suspend fun openFileReader(descriptor: BookDescriptor): BookFileReader {
        if (descriptor.bookshelfId != BookshelfId()) {
            val completed = downloadRepository.findCompletedBySource(
                descriptor.bookshelfId,
                descriptor.path,
            )
            if (completed != null &&
                localDownloadReader.exists(descriptor.bookshelfId, descriptor.path)
            ) {
                return localDownloadReader.fileReader(
                    descriptor.bookshelfId,
                    descriptor.path,
                    descriptor.isFolder,
                )
            }
        }
        val bookshelf = if (descriptor.bookshelfId == BookshelfId()) {
            ShareContents
        } else {
            val found = checkNotNull(bookshelfRepository.flow(descriptor.bookshelfId).first()) {
                "Bookshelf not found. id: ${descriptor.bookshelfId}"
            }
            check(!found.isDeleted) {
                "Bookshelf is deleted. id: ${descriptor.bookshelfId}"
            }
            found
        }
        val storageClient = remoteStorageClientFactory.create(bookshelf)
        check(storageClient.exists(descriptor.path)) {
            "File not found. id: ${descriptor.bookshelfId}, path: ${descriptor.path}"
        }
        val targetBook: Book = if (descriptor.isFolder) {
            BookFolder(
                bookshelfId = descriptor.bookshelfId,
                name = descriptor.name,
                parent = descriptor.parent,
                path = descriptor.path,
                size = descriptor.size,
                lastModifier = descriptor.lastModifier,
                isHidden = false,
            )
        } else {
            BookFile(
                bookshelfId = descriptor.bookshelfId,
                name = descriptor.name,
                parent = descriptor.parent,
                path = descriptor.path,
                size = descriptor.size,
                lastModifier = descriptor.lastModifier,
                isHidden = false,
            )
        }
        return storageClient.fileReader(targetBook)
    }

    private inner class PooledEntry(private val descriptor: BookDescriptor) {
        private val ioMutex = Mutex()
        private val pageCache = PageByteLruCache()
        private var activeReader: BookFileReader? = null

        val bookshelfId: BookshelfId get() = descriptor.bookshelfId
        val path: String get() = descriptor.path

        var leaseCount: Int = 0
        var activeBorrowCount: Int = 0
        var closeReaderWhenIdle: Boolean = false

        suspend fun <T> withSerializedScope(block: suspend (BookPageReaderScope) -> T): T =
            ioMutex.withLock {
                executeWithReaderRecovery(allowRetry = true, block = block)
            }

        suspend fun clearPageCache() {
            ioMutex.withLock {
                pageCache.clear()
            }
        }

        fun matchesTarget(targetBookshelfId: BookshelfId, normalizedPrefix: String?): Boolean {
            if (bookshelfId != targetBookshelfId) return false
            if (normalizedPrefix == null) return true
            return path.trimEnd('/', '\\') == normalizedPrefix ||
                path.startsWith("$normalizedPrefix/") ||
                path.startsWith("$normalizedPrefix\\")
        }

        suspend fun closeReaderAndClearCache() {
            val readerToClose = ioMutex.withLock {
                pageCache.clear()
                activeReader.also { activeReader = null }
            }
            if (readerToClose != null) {
                withContext(NonCancellable + ioDispatcher) {
                    readerToClose.closeQuietly()
                }
            }
        }

        suspend fun closeReader() {
            val readerToClose = ioMutex.withLock {
                activeReader.also { activeReader = null }
            }
            if (readerToClose != null) {
                withContext(NonCancellable + ioDispatcher) {
                    readerToClose.closeQuietly()
                }
            }
        }

        private suspend fun <T> executeWithReaderRecovery(
            allowRetry: Boolean,
            block: suspend (BookPageReaderScope) -> T,
        ): T {
            val scope = ScopeImpl()
            val outcome = runCatching { block(scope) }
            val error = outcome.exceptionOrNull() ?: return outcome.getOrThrow()
            if (error is CancellationException) {
                throw error
            }
            if (scope.usedReader) {
                closeActiveReader()
            }
            if (allowRetry && scope.reusedExistingReader && currentCoroutineContext().isActive) {
                return executeWithReaderRecovery(allowRetry = false, block = block)
            }
            throw error
        }

        private suspend fun closeActiveReader() {
            val readerToClose = activeReader.also { activeReader = null }
            if (readerToClose != null) {
                withContext(NonCancellable + ioDispatcher) {
                    readerToClose.closeQuietly()
                }
            }
        }

        private suspend fun getOrOpenReader(): Pair<BookFileReader, Boolean> {
            val existing = activeReader
            if (existing != null) {
                return existing to true
            }
            val opened = openFileReader(descriptor)
            activeReader = opened
            return opened to false
        }

        private inner class ScopeImpl : BookPageReaderScope {
            var usedReader: Boolean = false
                private set
            var reusedExistingReader: Boolean = false
                private set

            override suspend fun readPage(pageIndex: Int): BookPageReadResult {
                pageCache.get(pageIndex)?.let { cached ->
                    return BookPageReadResult(
                        source = Buffer().apply { write(cached) },
                        fromMemoryCache = true,
                    )
                }
                val (fileReader, reused) = getOrOpenReader()
                usedReader = true
                if (reused) {
                    reusedExistingReader = true
                }
                val buffer = Buffer()
                fileReader.extractTo(pageIndex, buffer)
                val bytes = buffer.readByteArray()
                pageCache.put(pageIndex, bytes)
                return BookPageReadResult(
                    source = Buffer().apply { write(bytes) },
                    fromMemoryCache = false,
                )
            }
        }
    }

    private data class PoolKey(
        val bookshelfId: BookshelfId,
        val path: String,
        val size: Long,
        val lastModifier: Long,
    )

    private data class BookDescriptor(
        val key: PoolKey,
        val name: String,
        val parent: String,
        val isFolder: Boolean,
    ) {
        val bookshelfId: BookshelfId get() = key.bookshelfId
        val path: String get() = key.path
        val size: Long get() = key.size
        val lastModifier: Long get() = key.lastModifier

        companion object {
            fun from(book: Book): BookDescriptor = BookDescriptor(
                key = PoolKey(
                    bookshelfId = book.bookshelfId,
                    path = book.path,
                    size = book.size,
                    lastModifier = book.lastModifier,
                ),
                name = book.name,
                parent = book.parent,
                isFolder = book is BookFolder,
            )

            fun from(image: BookPageImage): BookDescriptor = BookDescriptor(
                key = PoolKey(
                    bookshelfId = image.bookshelfId,
                    path = image.path,
                    size = image.size,
                    lastModifier = image.lastModifier,
                ),
                name = image.name,
                parent = image.parent,
                isFolder = image.isFolder,
            )
        }
    }
}
