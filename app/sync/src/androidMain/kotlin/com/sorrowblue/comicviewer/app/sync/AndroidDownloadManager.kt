/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.app.sync

import androidx.work.WorkManager
import com.sorrowblue.comicviewer.app.sync.worker.DownloadWorker
import com.sorrowblue.comicviewer.domain.repository.download.DownloadManager
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
@Inject
internal class AndroidDownloadManager(private val workManager: WorkManager) : DownloadManager {

    override fun enqueue() {
        DownloadWorker.enqueueUniqueWork(workManager)
    }

    override fun cancelAll() {
        DownloadWorker.cancelAll(workManager)
    }

    override fun isRunning(): Flow<Boolean> = DownloadWorker.getWorkInfosFlow(workManager)
        .map { workInfos -> workInfos.any { !it.state.isFinished } }
}
