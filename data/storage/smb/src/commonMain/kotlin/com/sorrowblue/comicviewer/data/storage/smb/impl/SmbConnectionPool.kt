/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.smb.impl

import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.model.bookshelf.SmbServer
import com.sorrowblue.comicviewer.domain.model.common.IoDispatcher
import com.sorrowblue.kmcifs.client.SmbClient
import com.sorrowblue.kmcifs.client.SmbShare
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext

@SingleIn(AppScope::class)
@Inject
internal class SmbConnectionPool(@IoDispatcher private val dispatcher: CoroutineDispatcher) {
    private val poolScope = CoroutineScope(SupervisorJob() + dispatcher)
    private val engine = SmbConnectionPoolEngine(
        scope = poolScope,
        ops = SmbResourceOps,
    )

    suspend fun acquireClient(
        key: SmbConnectionKey,
        createClient: suspend () -> SmbClient,
    ): SmbConnectionPoolEngine.ClientHandle<SmbClient> = engine.acquireClient(key, createClient)

    suspend fun acquireShare(
        key: SmbConnectionKey,
        shareName: String,
        createClient: suspend () -> SmbClient,
    ): SmbConnectionPoolEngine.ShareHandle<SmbClient, SmbShare> =
        engine.acquireShare(key, shareName, createClient)

    suspend fun invalidateShare(
        key: SmbConnectionKey,
        shareName: String?,
        failedShare: SmbShare?,
    ): Boolean = engine.invalidateShare(key, shareName, failedShare)

    suspend fun invalidateClient(key: SmbConnectionKey, failedClient: SmbClient?): Boolean =
        engine.invalidateClient(key, failedClient)

    suspend fun disconnect(bookshelf: Bookshelf) {
        if (bookshelf is SmbServer) {
            withContext(dispatcher) {
                engine.disconnect(SmbConnectionKey.from(bookshelf))
            }
        }
    }

    suspend fun closeIdleConnections() {
        withContext(dispatcher) {
            engine.closeIdleConnections()
        }
    }

    private object SmbResourceOps : SmbConnectionPoolEngine.ResourceOps<SmbClient, SmbShare> {
        override fun isClientClosed(client: SmbClient): Boolean = client.isClosed

        override fun closeClient(client: SmbClient) {
            client.close()
        }

        override fun isShareClosed(share: SmbShare): Boolean = share.isClosed

        override suspend fun closeShare(share: SmbShare) {
            share.closeSuspend()
        }

        override suspend fun openShare(client: SmbClient, shareName: String): SmbShare =
            client.connectShare(shareName)
    }
}
