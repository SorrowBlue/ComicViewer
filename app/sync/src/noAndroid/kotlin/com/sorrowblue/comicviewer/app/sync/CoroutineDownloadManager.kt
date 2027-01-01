/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.app.sync

import com.sorrowblue.comicviewer.domain.repository.download.DownloadManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import logcat.LogPriority
import logcat.asLog
import logcat.logcat

internal class CoroutineDownloadManager(
    private val executeQueue: suspend () -> Unit,
    private val onQueueFinished: suspend () -> Unit = {},
    private val coroutineScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default,
    ),
) : DownloadManager {

    private val runningState = MutableStateFlow(false)
    private var activeJob: Job? = null
    private var pendingReRun: Boolean = false

    override fun enqueue() {
        val current = activeJob
        if (current != null && current.isActive) {
            pendingReRun = true
            return
        }
        startWorker()
    }

    override fun cancelAll() {
        pendingReRun = false
        activeJob?.cancel()
        activeJob = null
        runningState.value = false
    }

    override fun isRunning(): Flow<Boolean> = runningState.asStateFlow()

    @Suppress("TooGenericExceptionCaught")
    private fun startWorker() {
        runningState.value = true
        pendingReRun = false
        activeJob = coroutineScope.launch {
            try {
                do {
                    pendingReRun = false
                    executeQueue()
                } while (pendingReRun)
                onQueueFinished()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                logcat(LogPriority.ERROR) { "Error running download queue: ${e.asLog()}" }
            } finally {
                if (activeJob == coroutineContext[Job]) {
                    activeJob = null
                    runningState.value = false
                }
            }
        }
    }
}
