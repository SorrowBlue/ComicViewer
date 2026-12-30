/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.app.sync

import com.sorrowblue.comicviewer.domain.repository.download.DownloadManager
import com.sorrowblue.comicviewer.domain.usecase.download.ExecuteDownloadQueueUseCase
import com.sorrowblue.comicviewer.framework.notification.DesktopNotification
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
@Inject
internal class JvmDownloadManager(
    executeDownloadQueueUseCase: ExecuteDownloadQueueUseCase,
    private val desktopNotification: DesktopNotification,
) : DownloadManager {

    private var completedCount = 0

    private val delegate = CoroutineDownloadManager(
        executeQueue = {
            completedCount = 0
            val _ = executeDownloadQueueUseCase(
                ExecuteDownloadQueueUseCase.Request(
                    onTaskCompleted = { completedCount++ },
                ),
            )
        },
        onQueueFinished = {
            if (completedCount > 0) {
                desktopNotification.notify(
                    TITLE_DOWNLOAD_COMPLETED,
                    completedCount.toString(),
                )
            }
        },
    )

    override fun enqueue() = delegate.enqueue()

    override fun cancelAll() = delegate.cancelAll()

    override fun isRunning(): Flow<Boolean> = delegate.isRunning()

    private companion object {
        const val TITLE_DOWNLOAD_COMPLETED = "Download completed"
    }
}
