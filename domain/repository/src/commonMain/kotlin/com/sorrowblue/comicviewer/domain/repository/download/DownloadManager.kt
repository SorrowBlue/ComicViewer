/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.repository.download

import kotlinx.coroutines.flow.Flow

/**
 * Schedules and observes background execution of the download queue.
 */
interface DownloadManager {

    /**
     * Ensures background processing of queued download tasks is scheduled or running.
     */
    fun enqueue()

    /**
     * Cancels active and pending background execution of the download queue.
     */
    fun cancelAll()

    /**
     * Observes whether the background download runner is currently active.
     */
    fun isRunning(): Flow<Boolean>
}
