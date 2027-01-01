/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.download

import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.repository.download.DownloadFileStorage
import com.sorrowblue.comicviewer.domain.usecase.OneShotUseCase
import com.sorrowblue.comicviewer.domain.usecase.runCatchingCancellable
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import logcat.LogPriority
import logcat.asLog
import logcat.logcat

/**
 * Computes the total storage usage in bytes for all downloaded files.
 */
abstract class GetDownloadUsageUseCase : OneShotUseCase<Unit, Long, Unit>()

@Inject
@ContributesBinding(AppScope::class)
internal class GetDownloadUsageUseCaseImpl(private val downloadFileStorage: DownloadFileStorage) :
    GetDownloadUsageUseCase() {

    override suspend fun run(request: Unit): Resource<Long, Unit> = runCatchingCancellable {
        downloadFileStorage.totalUsedBytes()
    }.fold(
        onSuccess = { Resource.Success(it) },
        onFailure = {
            logcat(LogPriority.ERROR) { it.asLog() }
            Resource.Error(Unit)
        },
    )
}
