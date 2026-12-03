/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.smb.impl

import com.sorrowblue.comicviewer.data.storage.client.FileClientException
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.decrementAndFetch
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@OptIn(ExperimentalAtomicApi::class)
internal class SmbConnectionPoolEngine<C : Any, S : Any>(
    private val scope: CoroutineScope,
    private val ops: ResourceOps<C, S>,
    private val idleTimeout: Duration = DEFAULT_IDLE_TIMEOUT,
) {
    interface ResourceOps<C : Any, S : Any> {
        fun isClientClosed(client: C): Boolean

        fun closeClient(client: C)

        fun isShareClosed(share: S): Boolean

        suspend fun closeShare(share: S)

        suspend fun openShare(client: C, shareName: String): S
    }

    class Lease internal constructor(private val onRelease: () -> Unit) {
        private val released = AtomicBoolean(false)

        fun release() {
            if (released.compareAndSet(expectedValue = false, newValue = true)) {
                onRelease()
            }
        }
    }

    data class ClientHandle<C : Any>(val client: C, val reused: Boolean, val lease: Lease)

    data class ShareHandle<C : Any, S : Any>(
        val client: C,
        val share: S,
        val reused: Boolean,
        val lease: Lease,
        private val streamLeaseFactory: () -> Lease,
    ) {
        fun acquireStreamLease(): Lease = streamLeaseFactory()
    }

    private class PoolEntry<C : Any, S : Any>(
        val client: C,
        val shares: MutableMap<String, S> = mutableMapOf(),
        val activeCount: AtomicInt = AtomicInt(0),
        val evicted: AtomicBoolean = AtomicBoolean(false),
        var idleJob: Job? = null,
        var idleToken: Long = 0L,
    )

    private data class CloseBatch<C : Any, S : Any>(
        val shares: List<S> = emptyList(),
        val clients: List<C> = emptyList(),
    ) {
        val isEmpty: Boolean get() = shares.isEmpty() && clients.isEmpty()
    }

    private val mutex = Mutex()
    private val entries = mutableMapOf<SmbConnectionKey, PoolEntry<C, S>>()

    suspend fun acquireClient(
        key: SmbConnectionKey,
        createClient: suspend () -> C,
    ): ClientHandle<C> {
        val cached = tryAcquireExistingClient(key)
        if (cached != null) return cached

        val created = createClient()
        return try {
            storeOrReuseClient(key, created)
        } catch (e: CancellationException) {
            closeInNonCancellable(CloseBatch(clients = listOf(created)))
            throw e
        }
    }

    suspend fun acquireShare(
        key: SmbConnectionKey,
        shareName: String,
        createClient: suspend () -> C,
    ): ShareHandle<C, S> {
        val cachedShare = tryAcquireExistingShare(key, shareName)
        if (cachedShare != null) return cachedShare

        val clientHandle = acquireClient(key, createClient)
        var succeeded = false
        return try {
            acquireShareWithClientHandle(key, shareName, clientHandle).also {
                succeeded = true
            }
        } finally {
            if (!succeeded) {
                clientHandle.lease.release()
            }
        }
    }

    suspend fun invalidateShare(
        key: SmbConnectionKey,
        shareName: String?,
        failedShare: S?,
    ): Boolean {
        val shareKey = shareName?.lowercase()
        var shareToClose: S? = null
        var removedFromPool = false
        mutex.withLock {
            val entry = entries[key]
            if (entry != null && shareKey != null) {
                val cached = entry.shares[shareKey]
                if (cached != null &&
                    (
                        failedShare == null || cached === failedShare || ops.isShareClosed(
                            cached,
                        )
                        )
                ) {
                    val _ = entry.shares.remove(shareKey)
                    shareToClose = cached
                    removedFromPool = true
                }
            }
        }
        val extraShare = failedShare?.takeIf { it !== shareToClose && !ops.isShareClosed(it) }
        val toClose = listOfNotNull(shareToClose, extraShare)
        closeInNonCancellable(CloseBatch(shares = toClose))
        return removedFromPool
    }

    suspend fun invalidateClient(key: SmbConnectionKey, failedClient: C?): Boolean {
        var removedEntry: PoolEntry<C, S>? = null
        mutex.withLock {
            val entry = entries[key]
            if (entry != null && (failedClient == null || entry.client === failedClient)) {
                removedEntry = detachEntryLocked(key, entry)
            }
        }
        val shares = removedEntry?.shares?.values?.toList().orEmpty()
        removedEntry?.shares?.clear()
        val clients = buildList {
            removedEntry?.client?.let(::add)
            if (failedClient != null && failedClient !== removedEntry?.client &&
                !ops.isClientClosed(
                    failedClient,
                )
            ) {
                add(failedClient)
            }
        }
        closeInNonCancellable(CloseBatch(shares = shares, clients = clients))
        return removedEntry != null
    }

    suspend fun disconnect(key: SmbConnectionKey) {
        val batch = mutex.withLock {
            val entry = entries[key]
            if (entry == null) {
                CloseBatch()
            } else {
                detachEntryLocked(key, entry).drainToBatch()
            }
        }
        closeInNonCancellable(batch)
    }

    suspend fun closeIdleConnections() {
        val batch = mutex.withLock {
            val idleShares = mutableListOf<S>()
            val idleClients = mutableListOf<C>()
            val iterator = entries.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next().value
                if (entry.activeCount.load() == 0) {
                    iterator.remove()
                    entry.evicted.store(true)
                    entry.idleJob?.cancel()
                    entry.idleJob = null
                    idleShares.addAll(entry.shares.values)
                    entry.shares.clear()
                    idleClients.add(entry.client)
                }
            }
            CloseBatch(shares = idleShares, clients = idleClients)
        }
        closeInNonCancellable(batch)
    }

    fun activeLeaseCount(key: SmbConnectionKey): Int = entries[key]?.activeCount?.load() ?: 0

    fun hasEntry(key: SmbConnectionKey): Boolean = entries.containsKey(key)

    fun hasShare(key: SmbConnectionKey, shareName: String): Boolean =
        entries[key]?.shares?.containsKey(shareName.lowercase()) == true

    private suspend fun tryAcquireExistingClient(key: SmbConnectionKey): ClientHandle<C>? {
        var staleBatch = CloseBatch<C, S>()
        var handle: ClientHandle<C>? = null
        mutex.withLock {
            val existing = entries[key]
            if (existing != null) {
                if (!ops.isClientClosed(existing.client)) {
                    existing.markActive()
                    handle = ClientHandle(
                        client = existing.client,
                        reused = true,
                        lease = makeLease(key, existing),
                    )
                } else {
                    staleBatch = detachEntryLocked(key, existing).drainToBatch()
                }
            }
        }
        closeInNonCancellable(staleBatch)
        return handle
    }

    private suspend fun storeOrReuseClient(key: SmbConnectionKey, created: C): ClientHandle<C> {
        var batchToClose = CloseBatch<C, S>()
        val handle = mutex.withLock {
            val raced = entries[key]
            if (raced != null && !ops.isClientClosed(raced.client)) {
                raced.markActive()
                batchToClose = CloseBatch(clients = listOf(created))
                ClientHandle(
                    client = raced.client,
                    reused = true,
                    lease = makeLease(key, raced),
                )
            } else {
                if (raced != null) {
                    batchToClose = detachEntryLocked(key, raced).drainToBatch()
                }
                val entry = PoolEntry<C, S>(client = created)
                val _ = entry.activeCount.incrementAndFetch()
                entries[key] = entry
                ClientHandle(
                    client = created,
                    reused = false,
                    lease = makeLease(key, entry),
                )
            }
        }
        closeInNonCancellable(batchToClose)
        return handle
    }

    private suspend fun tryAcquireExistingShare(
        key: SmbConnectionKey,
        shareName: String,
    ): ShareHandle<C, S>? {
        val shareKey = shareName.lowercase()
        var staleShare: S? = null
        var handle: ShareHandle<C, S>? = null
        mutex.withLock {
            val entry = entries[key]
            if (entry != null && !ops.isClientClosed(entry.client)) {
                val existingShare = entry.shares[shareKey]
                if (existingShare != null) {
                    if (!ops.isShareClosed(existingShare)) {
                        entry.markActive()
                        handle = buildShareHandle(
                            key,
                            entry,
                            existingShare,
                            reused = true,
                            existingLease = null,
                        )
                    } else {
                        staleShare = entry.shares.remove(shareKey)
                    }
                }
            }
        }
        staleShare?.let { closeInNonCancellable(CloseBatch(shares = listOf(it))) }
        return handle
    }

    private suspend fun acquireShareWithClientHandle(
        key: SmbConnectionKey,
        shareName: String,
        clientHandle: ClientHandle<C>,
    ): ShareHandle<C, S> {
        val existingHandle = checkLiveShareForClientHandle(key, shareName, clientHandle)
        if (existingHandle != null) return existingHandle

        val openedShare = ops.openShare(clientHandle.client, shareName)
        return try {
            storeOrReuseShare(key, shareName, clientHandle, openedShare)
        } catch (e: CancellationException) {
            closeInNonCancellable(CloseBatch(shares = listOf(openedShare)))
            throw e
        }
    }

    private suspend fun checkLiveShareForClientHandle(
        key: SmbConnectionKey,
        shareName: String,
        clientHandle: ClientHandle<C>,
    ): ShareHandle<C, S>? {
        val shareKey = shareName.lowercase()
        var staleShare: S? = null
        var liveHandle: ShareHandle<C, S>? = null
        mutex.withLock {
            val entry = entries[key]
            if (entry == null || entry.client !== clientHandle.client) {
                throw FileClientException.InvalidServer()
            }
            val existingShare = entry.shares[shareKey]
            if (existingShare != null) {
                if (!ops.isShareClosed(existingShare)) {
                    liveHandle = buildShareHandle(
                        key = key,
                        entry = entry,
                        share = existingShare,
                        reused = true,
                        existingLease = clientHandle.lease,
                    )
                } else {
                    staleShare = entry.shares.remove(shareKey)
                }
            }
        }
        staleShare?.let { closeInNonCancellable(CloseBatch(shares = listOf(it))) }
        return liveHandle
    }

    private suspend fun storeOrReuseShare(
        key: SmbConnectionKey,
        shareName: String,
        clientHandle: ClientHandle<C>,
        openedShare: S,
    ): ShareHandle<C, S> {
        val shareKey = shareName.lowercase()
        var sharesToClose = emptyList<S>()
        var invalidated = false
        val handle = mutex.withLock {
            val entry = entries[key]
            if (entry == null || entry.client !== clientHandle.client || ops.isClientClosed(
                    entry.client,
                )
            ) {
                invalidated = true
                sharesToClose = listOf(openedShare)
                null
            } else {
                val concurrent = entry.shares[shareKey]
                if (concurrent != null && !ops.isShareClosed(concurrent)) {
                    sharesToClose = listOf(openedShare)
                    buildShareHandle(
                        key = key,
                        entry = entry,
                        share = concurrent,
                        reused = true,
                        existingLease = clientHandle.lease,
                    )
                } else {
                    val previous = entry.shares.remove(shareKey)
                    if (previous != null) {
                        sharesToClose = listOf(previous)
                    }
                    entry.shares[shareKey] = openedShare
                    buildShareHandle(
                        key = key,
                        entry = entry,
                        share = openedShare,
                        reused = clientHandle.reused,
                        existingLease = clientHandle.lease,
                    )
                }
            }
        }
        closeInNonCancellable(CloseBatch(shares = sharesToClose))
        if (invalidated || handle == null) {
            throw FileClientException.InvalidServer()
        }
        return handle
    }

    private fun buildShareHandle(
        key: SmbConnectionKey,
        entry: PoolEntry<C, S>,
        share: S,
        reused: Boolean,
        existingLease: Lease?,
    ): ShareHandle<C, S> {
        val lease = existingLease ?: makeLease(key, entry)
        return ShareHandle(
            client = entry.client,
            share = share,
            reused = reused,
            lease = lease,
            streamLeaseFactory = { acquireAdditionalLease(key, entry) },
        )
    }

    private fun acquireAdditionalLease(key: SmbConnectionKey, entry: PoolEntry<C, S>): Lease {
        if (entry.evicted.load()) {
            throw FileClientException.InvalidServer()
        }
        val _ = entry.activeCount.incrementAndFetch()
        return makeLease(key, entry)
    }

    private fun PoolEntry<C, S>.markActive() {
        idleJob?.cancel()
        idleJob = null
        idleToken++
        val _ = activeCount.incrementAndFetch()
    }

    private fun makeLease(key: SmbConnectionKey, entry: PoolEntry<C, S>): Lease = Lease {
        val remaining = entry.activeCount.decrementAndFetch()
        if (remaining == 0 && !entry.evicted.load()) {
            scheduleIdleEviction(key, entry)
        }
    }

    private fun scheduleIdleEviction(key: SmbConnectionKey, entry: PoolEntry<C, S>) {
        val _ = scope.launch {
            val token: Long? = mutex.withLock {
                if (entries[key] === entry && !entry.evicted.load() &&
                    entry.activeCount.load() == 0
                ) {
                    entry.idleJob?.cancel()
                    entry.idleJob = coroutineContext[Job]
                    entry.idleToken += 1L
                    entry.idleToken
                } else {
                    null
                }
            }
            if (token != null) {
                delay(idleTimeout)
                evictIfIdle(key, entry, token)
            }
        }
    }

    private suspend fun evictIfIdle(key: SmbConnectionKey, entry: PoolEntry<C, S>, token: Long) {
        val batch = mutex.withLock {
            val canEvict = entries[key] === entry &&
                !entry.evicted.load() &&
                entry.activeCount.load() == 0 &&
                entry.idleToken == token
            if (canEvict) {
                detachEntryLocked(key, entry).drainToBatch()
            } else {
                CloseBatch()
            }
        }
        closeInNonCancellable(batch)
    }

    private fun detachEntryLocked(key: SmbConnectionKey, entry: PoolEntry<C, S>): PoolEntry<C, S> {
        val _ = entries.remove(key)
        entry.evicted.store(true)
        entry.idleJob?.cancel()
        entry.idleJob = null
        return entry
    }

    private fun PoolEntry<C, S>.drainToBatch(): CloseBatch<C, S> {
        val shareList = shares.values.toList()
        shares.clear()
        return CloseBatch(shares = shareList, clients = listOf(client))
    }

    private suspend fun closeInNonCancellable(batch: CloseBatch<C, S>) {
        if (batch.isEmpty) return
        withContext(NonCancellable) {
            batch.shares.forEach { share ->
                val _ = runCatching { ops.closeShare(share) }
            }
            batch.clients.forEach { client ->
                val _ = runCatching { ops.closeClient(client) }
            }
        }
    }

    private companion object {
        val DEFAULT_IDLE_TIMEOUT = 2.minutes
    }
}
