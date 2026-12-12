/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.storage

import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.repository.BookPageRepository
import com.sorrowblue.comicviewer.domain.repository.storage.StorageConnectionManager
import com.sorrowblue.comicviewer.domain.usecase.OneShotUseCase
import com.sorrowblue.comicviewer.domain.usecase.runCatchingCancellable
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import logcat.LogPriority
import logcat.asLog
import logcat.logcat

/**
 * Closes currently idle page readers and cached storage connections that have no active consumers.
 */
abstract class CloseIdleStorageConnectionsUseCase : OneShotUseCase<Unit, Unit, Unit>()

@Inject
@ContributesBinding(AppScope::class)
internal class CloseIdleStorageConnectionsUseCaseImpl(
    private val bookPageRepository: BookPageRepository,
    private val storageConnectionManager: StorageConnectionManager,
) : CloseIdleStorageConnectionsUseCase() {
    override suspend fun run(request: Unit): Resource<Unit, Unit> = runCatchingCancellable {
        bookPageRepository.closeIdleReaders()
        storageConnectionManager.closeIdleConnections()
    }.fold(
        onSuccess = { Resource.Success(Unit) },
        onFailure = {
            logcat(LogPriority.ERROR) { it.asLog() }
            Resource.Error(Unit)
        },
    )
}
