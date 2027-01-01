/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.app.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class CoroutineDownloadManagerTest {

    @Test
    fun enqueueRunsSingleWorkerAndRerunsWhenEnqueuedWhileActive() = runTest {
        val firstGate = CompletableDeferred<Unit>()
        var runCount = 0
        var finishCount = 0
        val manager = CoroutineDownloadManager(
            executeQueue = {
                runCount++
                if (runCount == 1) {
                    firstGate.await()
                }
            },
            onQueueFinished = { finishCount++ },
            coroutineScope = backgroundScope,
        )

        assertFalse(manager.isRunning().first())
        manager.enqueue()
        assertTrue(manager.isRunning().first())
        runCurrent()
        assertEquals(1, runCount)

        // Second enqueue while active marks pending re-run without spawning parallel execution
        manager.enqueue()
        runCurrent()
        assertEquals(1, runCount)

        firstGate.complete(Unit)
        runCurrent()

        assertEquals(2, runCount)
        assertEquals(1, finishCount)
        assertFalse(manager.isRunning().first())
    }

    @Test
    fun cancelAllStopsRunningWorkerAndSkipsFinishedCallback() = runTest {
        val gate = CompletableDeferred<Unit>()
        var finishCalled = false
        val manager = CoroutineDownloadManager(
            executeQueue = { gate.await() },
            onQueueFinished = { finishCalled = true },
            coroutineScope = backgroundScope,
        )

        manager.enqueue()
        runCurrent()
        assertTrue(manager.isRunning().first())

        manager.cancelAll()
        runCurrent()

        assertFalse(manager.isRunning().first())
        assertFalse(finishCalled)
    }
}
