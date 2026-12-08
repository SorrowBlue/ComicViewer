/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.smb.impl

import com.sorrowblue.comicviewer.data.storage.client.FileClient
import com.sorrowblue.comicviewer.data.storage.client.FileClientException
import com.sorrowblue.comicviewer.data.storage.client.FileClientKey
import com.sorrowblue.comicviewer.data.storage.client.FileReaderFactory
import com.sorrowblue.comicviewer.data.storage.client.SeekableInputStream
import com.sorrowblue.comicviewer.domain.model.bookshelf.SmbServer
import com.sorrowblue.comicviewer.domain.model.common.IoDispatcher
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.BookFolder
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.file.FileAttribute
import com.sorrowblue.comicviewer.domain.model.file.Folder
import com.sorrowblue.comicviewer.domain.model.file.SUPPORTED_IMAGE
import com.sorrowblue.kmcifs.client.SmbClient
import com.sorrowblue.kmcifs.client.SmbShare
import com.sorrowblue.kmcifs.client.auth.SmbCredentials
import com.sorrowblue.kmcifs.client.protocol.NtStatus
import com.sorrowblue.kmcifs.client.protocol.SmbException
import com.sorrowblue.kmcifs.client.protocol.SmbFileAttributes
import com.sorrowblue.kmcifs.client.protocol.SmbShareType
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.io.RawSource
import kotlinx.io.Source
import kotlinx.io.buffered
import logcat.LogPriority
import logcat.asLog
import logcat.logcat

@AssistedInject
internal class SmbFileClient(
    @Assisted bookshelf: SmbServer,
    private val connectionPool: SmbConnectionPool,
    fileReaderFactoryMap: FileReaderFactory.FactoryMap,
    @IoDispatcher dispatcher: CoroutineDispatcher,
) : FileClient<SmbServer>(bookshelf, fileReaderFactoryMap, dispatcher.limitedParallelism(16)) {

    @ContributesIntoMap(AppScope::class)
    @FileClientKey(SmbServer::class)
    @AssistedFactory
    interface Factory : FileClient.Factory<SmbServer> {
        override fun create(bookshelf: SmbServer): SmbFileClient
    }

    private val connectionKey = SmbConnectionKey.from(bookshelf)

    override suspend fun exists(path: String): Boolean = runCommand {
        when (val smbPath = SmbPath.parse(path)) {
            SmbPath.ServerRoot -> {
                client().listShares()
                true
            }

            is SmbPath.Share -> {
                try {
                    share(smbPath.shareName).exists(smbPath.relativePath)
                } catch (e: SmbException) {
                    when (e.ntStatus) {
                        NtStatus.STATUS_BAD_NETWORK_NAME,
                        NtStatus.STATUS_NOT_A_DIRECTORY,
                        -> false

                        else -> throw e
                    }
                }
            }
        }
    }

    override suspend fun current(path: String, resolveImageFolder: Boolean): File = runCommand {
        when (val smbPath = SmbPath.parse(path)) {
            SmbPath.ServerRoot -> {
                val _ = client().listShares()
                Folder(
                    name = "",
                    parent = "",
                    bookshelfId = bookshelf.id,
                    path = "/",
                    size = 0L,
                    lastModifier = 0L,
                    isHidden = false,
                )
            }

            is SmbPath.Share -> {
                val meta = share(smbPath.shareName).stat(smbPath.relativePath)
                val fullPath = smbPath.toNormalizedPath(meta.isDirectory)
                toFile(
                    smbPath = smbPath,
                    fullPath = fullPath,
                    name = smbPath.name,
                    isDirectory = meta.isDirectory,
                    size = meta.size,
                    lastModifier = meta.lastWriteTimeMillis,
                    isHidden = meta.isHidden,
                    resolveImageFolder = resolveImageFolder,
                )
            }
        }
    }

    override suspend fun listFiles(file: File, resolveImageFolder: Boolean): List<File> =
        runCommand {
            when (val smbPath = SmbPath.parse(file.path)) {
                SmbPath.ServerRoot -> {
                    client().listShares()
                        .filter { it.type == SmbShareType.DISKTREE && !it.isSpecialOrHidden }
                        .map { shareInfo ->
                            val fullPath = "/${shareInfo.name}/"
                            toFile(
                                smbPath = SmbPath.Share(
                                    shareName = shareInfo.name,
                                    relativePath = "",
                                ),
                                fullPath = fullPath,
                                name = shareInfo.name,
                                isDirectory = true,
                                size = 0L,
                                lastModifier = 0L,
                                isHidden = shareInfo.isSpecialOrHidden,
                                resolveImageFolder = resolveImageFolder,
                            )
                        }
                }

                is SmbPath.Share -> {
                    val connectedShare = share(smbPath.shareName)
                    connectedShare.listDirectory(smbPath.relativePath).map { entry ->
                        val childFullPath = smbPath.childPath(entry.name, entry.isDirectory)
                        val childRelativePath = if (smbPath.isShareRoot) {
                            entry.name
                        } else {
                            "${smbPath.relativePath}/${entry.name}"
                        }
                        toFile(
                            smbPath = SmbPath.Share(smbPath.shareName, childRelativePath),
                            fullPath = childFullPath,
                            name = entry.name,
                            isDirectory = entry.isDirectory,
                            size = entry.size,
                            lastModifier = entry.lastWriteTimeMillis,
                            isHidden = entry.isHidden,
                            resolveImageFolder = resolveImageFolder,
                        )
                    }
                }
            }
        }

    override suspend fun attribute(path: String): FileAttribute = runCommand {
        when (val smbPath = SmbPath.parse(path)) {
            SmbPath.ServerRoot -> {
                FileAttribute(directory = true)
            }

            is SmbPath.Share -> {
                val meta = share(smbPath.shareName).stat(smbPath.relativePath)
                FileAttribute(
                    archive = (meta.fileAttributes and SmbFileAttributes.ARCHIVE) != 0u,
                    compressed = false,
                    directory = meta.isDirectory,
                    hidden = meta.isHidden,
                    normal = (meta.fileAttributes and SmbFileAttributes.NORMAL) != 0u,
                    readonly = meta.isReadOnly,
                    system = (meta.fileAttributes and SmbFileAttributes.SYSTEM) != 0u,
                    temporary = (meta.fileAttributes and SmbFileAttributes.TEMPORARY) != 0u,
                    sharedRead = true,
                )
            }
        }
    }

    override suspend fun fileSize(path: String): Long = runCommand {
        when (val smbPath = SmbPath.parse(path)) {
            SmbPath.ServerRoot -> 0L

            is SmbPath.Share -> {
                if (smbPath.isShareRoot) {
                    0L
                } else {
                    share(smbPath.shareName).stat(smbPath.relativePath).size
                }
            }
        }
    }

    override suspend fun source(file: File): Source = runCommand {
        val smbPath = SmbPath.parse(file.path)
        if (smbPath !is SmbPath.Share || smbPath.isShareRoot) {
            throw FileClientException.InvalidPath()
        }
        val handle = shareHandle(smbPath.shareName)
        val upstream = handle.share.openSource(smbPath.relativePath)
        val streamLease = runCatching {
            handle.acquireStreamLease()
        }.getOrElse { error ->
            val _ = runCatching { upstream.close() }
            throw error
        }
        LeasedRawSource(delegate = upstream, onClose = streamLease::release).buffered()
    }

    override suspend fun seekableInputStream(file: File): SeekableInputStream = runCommand {
        val smbPath = SmbPath.parse(file.path)
        if (smbPath !is SmbPath.Share || smbPath.isShareRoot) {
            throw FileClientException.InvalidPath()
        }
        val handle = shareHandle(smbPath.shareName)
        val raf = handle.share.openRandomAccessFile(
            path = smbPath.relativePath,
            mode = "r",
        )
        val streamLease = runCatching {
            handle.acquireStreamLease()
        }.getOrElse { error ->
            val _ = runCatching { raf.close() }
            throw error
        }
        SmbSeekableInputStream(raf = raf, onClose = streamLease::release)
    }

    private suspend fun CommandScope.toFile(
        smbPath: SmbPath.Share,
        fullPath: String,
        name: String,
        isDirectory: Boolean,
        size: Long,
        lastModifier: Long,
        isHidden: Boolean,
        resolveImageFolder: Boolean,
    ): File {
        val parent = parentPathOf(fullPath)
        if (!isDirectory) {
            return BookFile(
                name = name,
                parent = parent,
                bookshelfId = bookshelf.id,
                path = fullPath,
                size = size,
                lastModifier = lastModifier,
                isHidden = isHidden,
            )
        }
        val isImageFolder = if (resolveImageFolder) {
            try {
                share(smbPath.shareName)
                    .listDirectory(smbPath.relativePath)
                    .any { !it.isDirectory && isImageFile(it.name) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SmbException) {
                when (e.ntStatus) {
                    NtStatus.STATUS_USER_SESSION_DELETED,
                    NtStatus.STATUS_NETWORK_SESSION_EXPIRED,
                    NtStatus.STATUS_NETWORK_NAME_DELETED,
                    NtStatus.STATUS_IO_TIMEOUT,
                    -> throw e

                    else -> false
                }
            }
        } else {
            false
        }
        return if (isImageFolder) {
            BookFolder(
                name = name,
                parent = parent,
                bookshelfId = bookshelf.id,
                path = fullPath,
                size = 0L,
                lastModifier = lastModifier,
                isHidden = isHidden,
            )
        } else {
            Folder(
                name = name,
                parent = parent,
                bookshelfId = bookshelf.id,
                path = fullPath,
                size = 0L,
                lastModifier = lastModifier,
                isHidden = isHidden,
            )
        }
    }

    private fun isImageFile(fileName: String): Boolean {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        return extension in SUPPORTED_IMAGE
    }

    private suspend fun createNewClient(): SmbClient {
        val credentials = when (val auth = bookshelf.auth) {
            is SmbServer.Auth.Guest -> SmbCredentials.Anonymous

            is SmbServer.Auth.UsernamePassword -> SmbCredentials(
                username = auth.username,
                password = auth.password,
                domain = auth.domain,
            )
        }
        return SmbClient.connect(
            host = bookshelf.host,
            port = bookshelf.port,
            credentials = credentials,
        )
    }

    private inner class CommandScope {
        var usedClient: SmbClient? = null
            private set
        var usedShare: SmbShare? = null
            private set
        var usedShareName: String? = null
            private set
        var reusedCachedConnection: Boolean = false
            private set

        private var clientHandle: SmbConnectionPoolEngine.ClientHandle<SmbClient>? = null
        private val shareHandles =
            mutableMapOf<String, SmbConnectionPoolEngine.ShareHandle<SmbClient, SmbShare>>()

        suspend fun client(): SmbClient {
            clientHandle?.let { return it.client }
            val handle = connectionPool.acquireClient(connectionKey, ::createNewClient)
            clientHandle = handle
            if (usedClient == null && handle.reused) {
                reusedCachedConnection = true
            }
            usedClient = handle.client
            return handle.client
        }

        suspend fun shareHandle(
            shareName: String,
        ): SmbConnectionPoolEngine.ShareHandle<SmbClient, SmbShare> {
            val shareKey = shareName.lowercase()
            shareHandles[shareKey]?.let { return it }
            val handle = connectionPool.acquireShare(connectionKey, shareName, ::createNewClient)
            shareHandles[shareKey] = handle
            if (usedClient == null && handle.reused) {
                reusedCachedConnection = true
            }
            usedClient = handle.client
            usedShare = handle.share
            usedShareName = shareName
            return handle
        }

        suspend fun share(shareName: String): SmbShare = shareHandle(shareName).share

        fun releaseLeases() {
            clientHandle?.lease?.release()
            clientHandle = null
            shareHandles.values.forEach { it.lease.release() }
            shareHandles.clear()
        }
    }

    private suspend fun <R> runCommand(block: suspend CommandScope.() -> R): R = withContext(
        dispatcher,
    ) {
        executeCommandAttempt(allowStaleRetry = true, block = block)
    }

    private suspend fun <R> executeCommandAttempt(
        allowStaleRetry: Boolean,
        block: suspend CommandScope.() -> R,
    ): R {
        currentCoroutineContext().ensureActive()
        val scope = CommandScope()
        val outcome = try {
            kotlin.runCatching { scope.block() }
        } finally {
            scope.releaseLeases()
        }
        val error = outcome.exceptionOrNull()
        return if (error == null) {
            outcome.getOrThrow()
        } else {
            val mappedError = resolveCommandFailure(error, scope, allowStaleRetry)
            if (mappedError == null) {
                executeCommandAttempt(allowStaleRetry = false, block = block)
            } else {
                throw mappedError
            }
        }
    }

    private suspend fun resolveCommandFailure(
        error: Throwable,
        scope: CommandScope,
        allowStaleRetry: Boolean,
    ): Throwable? = when (error) {
        is CancellationException,
        is FileClientException,
        -> error

        is SmbException -> {
            logcat(
                LogPriority.INFO,
            ) { "ntStatus=${NtStatus.nameOf(error.ntStatus)} ${error.asLog()}" }
            if (shouldRetryOnSmbException(error, scope, allowStaleRetry)) {
                null
            } else {
                mapSmbException(error)
            }
        }

        is IOException -> {
            logcat(LogPriority.INFO) { error.asLog() }
            withContext(NonCancellable) {
                val _ = connectionPool.invalidateClient(connectionKey, scope.usedClient)
            }
            val canRetry = allowStaleRetry &&
                scope.reusedCachedConnection &&
                currentCoroutineContext().isActive
            if (canRetry) null else FileClientException.InvalidServer()
        }

        is IllegalArgumentException -> {
            logcat(LogPriority.INFO) { error.asLog() }
            if (scope.usedClient == null) FileClientException.InvalidServer() else error
        }

        else -> {
            logcat(LogPriority.INFO) { error.asLog() }
            withContext(NonCancellable) {
                val _ = connectionPool.invalidateClient(connectionKey, scope.usedClient)
            }
            error
        }
    }

    private suspend fun shouldRetryOnSmbException(
        e: SmbException,
        scope: CommandScope,
        allowStaleRetry: Boolean,
    ): Boolean {
        val evictedStale = when (e.ntStatus) {
            NtStatus.STATUS_NETWORK_NAME_DELETED -> {
                withContext(NonCancellable) {
                    val _ = connectionPool.invalidateShare(
                        key = connectionKey,
                        shareName = scope.usedShareName,
                        failedShare = scope.usedShare,
                    )
                }
                true
            }

            NtStatus.STATUS_USER_SESSION_DELETED,
            NtStatus.STATUS_NETWORK_SESSION_EXPIRED,
            NtStatus.STATUS_IO_TIMEOUT,
            -> {
                withContext(NonCancellable) {
                    val _ = connectionPool.invalidateClient(
                        key = connectionKey,
                        failedClient = scope.usedClient,
                    )
                }
                true
            }

            else -> false
        }
        return allowStaleRetry &&
            evictedStale &&
            scope.reusedCachedConnection &&
            currentCoroutineContext().isActive
    }

    private fun mapSmbException(e: SmbException): Throwable = when (e.ntStatus) {
        NtStatus.STATUS_LOGON_FAILURE,
        NtStatus.STATUS_ACCOUNT_RESTRICTION,
        NtStatus.STATUS_ACCOUNT_DISABLED,
        NtStatus.STATUS_PASSWORD_EXPIRED,
        -> FileClientException.InvalidAuth()

        NtStatus.STATUS_BAD_NETWORK_NAME,
        NtStatus.STATUS_OBJECT_NAME_NOT_FOUND,
        NtStatus.STATUS_OBJECT_PATH_NOT_FOUND,
        NtStatus.STATUS_NO_SUCH_FILE,
        NtStatus.STATUS_OBJECT_NAME_INVALID,
        NtStatus.STATUS_NOT_A_DIRECTORY,
        NtStatus.STATUS_FILE_IS_A_DIRECTORY,
        NtStatus.STATUS_INVALID_PARAMETER,
        -> FileClientException.InvalidPath()

        NtStatus.STATUS_IO_TIMEOUT,
        NtStatus.STATUS_USER_SESSION_DELETED,
        NtStatus.STATUS_NETWORK_SESSION_EXPIRED,
        NtStatus.STATUS_NETWORK_NAME_DELETED,
        -> FileClientException.InvalidServer()

        else -> e
    }
}

private fun parentPathOf(fullPath: String): String {
    val trimmed = fullPath.trimEnd('/')
    if (trimmed.isEmpty()) return ""
    val lastSlash = trimmed.lastIndexOf('/')
    return if (lastSlash <= 0) "/" else trimmed.substring(0, lastSlash + 1)
}

private sealed interface SmbPath {
    val normalizedPath: String
    val name: String

    data object ServerRoot : SmbPath {
        override val normalizedPath: String = "/"
        override val name: String = ""
    }

    data class Share(val shareName: String, val relativePath: String) : SmbPath {
        val isShareRoot: Boolean get() = relativePath.isEmpty()
        override val name: String
            get() = if (isShareRoot) shareName else relativePath.substringAfterLast('/')
        override val normalizedPath: String
            get() = if (isShareRoot) "/$shareName/" else "/$shareName/$relativePath"

        fun toNormalizedPath(isDirectory: Boolean): String = when {
            isShareRoot -> "/$shareName/"
            isDirectory -> "/$shareName/$relativePath/"
            else -> "/$shareName/$relativePath"
        }

        fun childPath(childName: String, isDirectory: Boolean): String {
            val childRel = if (isShareRoot) childName else "$relativePath/$childName"
            return if (isDirectory) "/$shareName/$childRel/" else "/$shareName/$childRel"
        }
    }

    companion object {
        fun parse(rawPath: String): SmbPath {
            val trimmed = rawPath.replace('\\', '/').trim('/')
            if (trimmed.isEmpty()) return ServerRoot
            val slashIndex = trimmed.indexOf('/')
            return if (slashIndex == -1) {
                Share(shareName = trimmed, relativePath = "")
            } else {
                Share(
                    shareName = trimmed.substring(0, slashIndex),
                    relativePath = trimmed.substring(slashIndex + 1).trim('/'),
                )
            }
        }
    }
}

@OptIn(ExperimentalAtomicApi::class)
private class LeasedRawSource(private val delegate: RawSource, private val onClose: () -> Unit) :
    RawSource by delegate {
    private val closed = AtomicBoolean(false)

    override fun close() {
        if (!closed.compareAndSet(expectedValue = false, newValue = true)) return
        try {
            delegate.close()
        } finally {
            onClose()
        }
    }
}
