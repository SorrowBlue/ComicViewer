/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.smb.impl

import com.sorrowblue.comicviewer.domain.model.bookshelf.DeviceStorage
import com.sorrowblue.comicviewer.domain.model.bookshelf.SmbServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class SmbConnectionPoolTest {

    private val defaultKey = SmbConnectionKey(
        host = "192.168.0.10",
        port = 445,
        auth = SmbServer.Auth.Guest,
    )

    private val otherKey = SmbConnectionKey(
        host = "192.168.0.20",
        port = 445,
        auth = SmbServer.Auth.UsernamePassword(
            domain = "WORKGROUP",
            username = "user",
            password = "secret",
        ),
    )

    @Test
    fun acquireShareReusesClientAndShareCaseInsensitively() = runTest {
        val ops = FakeResourceOps()
        val engine = SmbConnectionPoolEngine(backgroundScope, ops, idleTimeout = 2.minutes)

        val first = engine.acquireShare(defaultKey, "Comics") { ops.createClient("c1") }
        first.lease.release()
        runCurrent()

        val second = engine.acquireShare(defaultKey, "comics") { ops.createClient("c2") }
        second.lease.release()
        runCurrent()

        assertSame(first.client, second.client)
        assertSame(first.share, second.share)
        assertFalse(first.reused)
        assertTrue(second.reused)
        assertEquals(1, ops.createdClients.size)
        assertEquals(listOf("Comics"), ops.openedShares)
    }

    @Test
    fun idleTimeoutClosesSharesBeforeClientAndResetsOnReacquire() = runTest {
        val ops = FakeResourceOps()
        val engine = SmbConnectionPoolEngine(backgroundScope, ops, idleTimeout = 2.minutes)

        val first = engine.acquireShare(defaultKey, "ShareA") { ops.createClient("c1") }
        first.lease.release()
        runCurrent()

        advanceTimeBy(1.minutes)
        runCurrent()
        assertTrue(engine.hasEntry(defaultKey))
        assertFalse(first.client.closed)
        assertFalse(first.share.closed)

        val second = engine.acquireShare(defaultKey, "ShareA") { ops.createClient("c2") }
        second.lease.release()
        runCurrent()

        // Only 1m59s elapsed since second release; must stay open
        advanceTimeBy(2.minutes - 1.seconds)
        runCurrent()
        assertTrue(engine.hasEntry(defaultKey))
        assertFalse(first.client.closed)
        assertFalse(first.share.closed)

        // Crossing 2m from second release evicts shares before client
        advanceTimeBy(1.seconds)
        runCurrent()
        assertFalse(engine.hasEntry(defaultKey))
        assertFalse(engine.hasShare(defaultKey, "ShareA"))
        assertTrue(first.share.closed)
        assertTrue(first.client.closed)
        assertEquals(listOf("closeShare:ShareA", "closeClient:c1"), ops.closeEvents)
    }

    @Test
    fun streamLeasePreventsEvictionUntilIdempotentRelease() = runTest {
        val ops = FakeResourceOps()
        val engine = SmbConnectionPoolEngine(backgroundScope, ops, idleTimeout = 2.minutes)

        val handle = engine.acquireShare(defaultKey, "Comics") { ops.createClient("c1") }
        val streamLease = handle.acquireStreamLease()
        handle.lease.release()
        runCurrent()

        assertEquals(1, engine.activeLeaseCount(defaultKey))

        // Idle sweep and timeout must both spare entries with an active stream lease
        engine.closeIdleConnections()
        advanceTimeBy(5.minutes)
        runCurrent()
        assertTrue(engine.hasEntry(defaultKey))
        assertFalse(handle.client.closed)
        assertFalse(handle.share.closed)

        // Double release must only decrement once
        streamLease.release()
        streamLease.release()
        runCurrent()
        assertEquals(0, engine.activeLeaseCount(defaultKey))
        assertFalse(handle.client.closed)

        advanceTimeBy(2.minutes)
        runCurrent()
        assertFalse(engine.hasEntry(defaultKey))
        assertTrue(handle.share.closed)
        assertTrue(handle.client.closed)
    }

    @Test
    fun closeIdleConnectionsClosesIdleEntriesOnly() = runTest {
        val ops = FakeResourceOps()
        val engine = SmbConnectionPoolEngine(backgroundScope, ops, idleTimeout = 2.minutes)

        val idleHandle = engine.acquireShare(defaultKey, "Idle") { ops.createClient("idleClient") }
        idleHandle.lease.release()
        runCurrent()

        val activeHandle = engine.acquireShare(otherKey, "Active") {
            ops.createClient("activeClient")
        }

        engine.closeIdleConnections()

        assertFalse(engine.hasEntry(defaultKey))
        assertTrue(idleHandle.share.closed)
        assertTrue(idleHandle.client.closed)

        assertTrue(engine.hasEntry(otherKey))
        assertFalse(activeHandle.share.closed)
        assertFalse(activeHandle.client.closed)

        activeHandle.lease.release()
        runCurrent()
    }

    @Test
    fun disconnectClosesAllSharesThenClientImmediately() = runTest {
        val ops = FakeResourceOps()
        val engine = SmbConnectionPoolEngine(backgroundScope, ops, idleTimeout = 2.minutes)

        val shareA = engine.acquireShare(defaultKey, "ShareA") { ops.createClient("c1") }
        val shareB = engine.acquireShare(defaultKey, "ShareB") { ops.createClient("c2") }
        shareA.lease.release()
        shareB.lease.release()
        runCurrent()

        engine.disconnect(defaultKey)

        assertFalse(engine.hasEntry(defaultKey))
        assertTrue(shareA.share.closed)
        assertTrue(shareB.share.closed)
        assertTrue(shareA.client.closed)
        assertEquals("closeClient:c1", ops.closeEvents.last())
        assertTrue(
            ops.closeEvents.indexOf("closeShare:ShareA") <
                ops.closeEvents.indexOf("closeClient:c1"),
        )
        assertTrue(
            ops.closeEvents.indexOf("closeShare:ShareB") <
                ops.closeEvents.indexOf("closeClient:c1"),
        )
    }

    @Test
    fun invalidateShareAndInvalidateClientEvictAndCloseHandles() = runTest {
        val ops = FakeResourceOps()
        val engine = SmbConnectionPoolEngine(backgroundScope, ops, idleTimeout = 2.minutes)

        val shareA = engine.acquireShare(defaultKey, "ShareA") { ops.createClient("c1") }
        val shareB = engine.acquireShare(defaultKey, "ShareB") { ops.createClient("c2") }
        shareA.lease.release()
        shareB.lease.release()
        runCurrent()

        val shareRemoved = engine.invalidateShare(defaultKey, "ShareA", shareA.share)
        assertTrue(shareRemoved)
        assertFalse(engine.hasShare(defaultKey, "ShareA"))
        assertTrue(engine.hasShare(defaultKey, "ShareB"))
        assertTrue(shareA.share.closed)
        assertFalse(shareA.client.closed)

        val clientRemoved = engine.invalidateClient(defaultKey, shareA.client)
        assertTrue(clientRemoved)
        assertFalse(engine.hasEntry(defaultKey))
        assertTrue(shareB.share.closed)
        assertTrue(shareA.client.closed)
    }

    @Test
    fun poolDisconnectIgnoresNonSmbBookshelf() = runTest {
        val pool = SmbConnectionPool(dispatcher = UnconfinedTestDispatcher(testScheduler))
        val handler = SmbStorageConnectionHandler(pool)
        val deviceStorage = DeviceStorage(displayName = "Local")
        pool.disconnect(deviceStorage)
        pool.closeIdleConnections()
        handler.disconnect(deviceStorage)
        handler.closeIdleConnections()
    }

    private class FakeClient(val id: String) {
        var closed: Boolean = false
    }

    private class FakeShare(val name: String) {
        var closed: Boolean = false
    }

    private class FakeResourceOps : SmbConnectionPoolEngine.ResourceOps<FakeClient, FakeShare> {
        val createdClients = mutableListOf<FakeClient>()
        val openedShares = mutableListOf<String>()
        val closeEvents = mutableListOf<String>()

        fun createClient(id: String): FakeClient = FakeClient(id).also { createdClients += it }

        override fun isClientClosed(client: FakeClient): Boolean = client.closed

        override fun closeClient(client: FakeClient) {
            if (!client.closed) {
                client.closed = true
                closeEvents += "closeClient:${client.id}"
            }
        }

        override fun isShareClosed(share: FakeShare): Boolean = share.closed

        override suspend fun closeShare(share: FakeShare) {
            if (!share.closed) {
                share.closed = true
                closeEvents += "closeShare:${share.name}"
            }
        }

        override suspend fun openShare(client: FakeClient, shareName: String): FakeShare {
            openedShares += shareName
            return FakeShare(shareName)
        }
    }
}
