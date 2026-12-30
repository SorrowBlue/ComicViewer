/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.app.sync

import com.sorrowblue.comicviewer.domain.repository.download.DownloadManager
import com.sorrowblue.comicviewer.domain.usecase.download.ExecuteDownloadQueueUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
@Inject
internal class IosDownloadManager(executeDownloadQueueUseCase: ExecuteDownloadQueueUseCase) :
    DownloadManager by CoroutineDownloadManager(
        executeQueue = {
            val _ = executeDownloadQueueUseCase(ExecuteDownloadQueueUseCase.Request())
        },
    )
