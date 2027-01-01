/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.app.sync.worker

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.Operation
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.sorrowblue.comicviewer.domain.model.download.DownloadTask
import com.sorrowblue.comicviewer.domain.usecase.download.ExecuteDownloadQueueUseCase
import com.sorrowblue.comicviewer.framework.background.MetroWorkerInstanceFactory
import com.sorrowblue.comicviewer.framework.background.WorkerKey
import com.sorrowblue.comicviewer.framework.notification.AndroidNotificationChannel
import com.sorrowblue.comicviewer.framework.notification.R as NotificationR
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random
import kotlinx.coroutines.flow.Flow

@AssistedInject
internal class DownloadWorker(
    context: Context,
    @Assisted params: WorkerParameters,
    private val executeDownloadQueueUseCase: ExecuteDownloadQueueUseCase,
    private val notificationManager: NotificationManagerCompat,
) : CoroutineWorker(context, params) {

    @ContributesIntoMap(AppScope::class)
    @WorkerKey(DownloadWorker::class)
    @AssistedFactory
    fun interface Factory : MetroWorkerInstanceFactory<DownloadWorker>

    private val notificationId = Random.nextInt()

    override suspend fun getForegroundInfo(): ForegroundInfo = createForegroundInfo(
        taskName = "",
        bytesDownloaded = 0L,
        totalBytes = 0L,
        initial = true,
    )

    override suspend fun doWork(): Result {
        setForeground(getForegroundInfo())
        var completedCount = 0
        var failedCount = 0
        return try {
            val request = ExecuteDownloadQueueUseCase.Request(
                onProgress = { task: DownloadTask ->
                    setForeground(
                        createForegroundInfo(
                            taskName = task.fileName,
                            bytesDownloaded = task.bytesDownloaded,
                            totalBytes = task.totalBytes,
                            initial = false,
                        ),
                    )
                },
                onTaskCompleted = {
                    completedCount++
                },
                onTaskFailed = { task, _ ->
                    failedCount++
                    notifySummary(
                        titleRes = NotificationR.string.framework_notification_download_failed,
                        contentText = task.fileName,
                        iconRes = NotificationR.drawable.ic_sync_cancel_24dp,
                    )
                },
            )
            val _ = executeDownloadQueueUseCase(request)
            if (completedCount > 0) {
                notifySummary(
                    titleRes = NotificationR.string.framework_notification_download_completed,
                    contentText = if (failedCount > 0) {
                        "$completedCount / ${completedCount + failedCount}"
                    } else {
                        completedCount.toString()
                    },
                    iconRes = NotificationR.drawable.ic_sync_done_24dp,
                )
            }
            Result.success()
        } catch (_: CancellationException) {
            notifySummary(
                titleRes = NotificationR.string.framework_notification_download_cancelled,
                contentText = "",
                iconRes = NotificationR.drawable.ic_sync_cancel_24dp,
            )
            Result.failure()
        }
    }

    private fun createForegroundInfo(
        taskName: String,
        bytesDownloaded: Long,
        totalBytes: Long,
        initial: Boolean,
    ): ForegroundInfo {
        val cancelIntent = WorkManager
            .getInstance(applicationContext)
            .createCancelPendingIntent(id)
        val indeterminate = totalBytes <= 0L
        val maxProgress = if (indeterminate) 0 else 100
        val currentProgress = if (indeterminate) {
            0
        } else {
            ((bytesDownloaded.toDouble() / totalBytes.toDouble()) * 100.0)
                .toInt()
                .coerceIn(0, 100)
        }
        val notification = NotificationCompat
            .Builder(applicationContext, AndroidNotificationChannel.DOWNLOAD.id)
            .setContentTitle(
                applicationContext.getString(
                    NotificationR.string.framework_notification_download_title,
                ),
            )
            .setContentText(taskName)
            .setSmallIcon(NotificationR.drawable.ic_sync_book_24dp)
            .setProgress(maxProgress, currentProgress, indeterminate)
            .addAction(
                NotificationR.drawable.ic_sync_cancel_24dp,
                applicationContext.getString(android.R.string.cancel),
                cancelIntent,
            )
            .setOngoing(true)
            .setSilent(!initial)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
        return ForegroundInfo(
            notificationId,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
    }

    private fun notifySummary(titleRes: Int, contentText: String, iconRes: Int) {
        if (ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val notification = NotificationCompat
            .Builder(applicationContext, AndroidNotificationChannel.DOWNLOAD.id)
            .setContentTitle(applicationContext.getString(titleRes))
            .setContentText(contentText)
            .setSmallIcon(iconRes)
            .setOngoing(false)
            .build()
        notificationManager.notify(Random.nextInt(), notification)
    }

    companion object {
        private const val UNIQUE_WORK_NAME =
            "com.sorrowblue.comicviewer.app.sync.worker.DownloadWorker"

        fun getWorkInfosFlow(workManager: WorkManager): Flow<List<WorkInfo>> =
            workManager.getWorkInfosForUniqueWorkFlow(UNIQUE_WORK_NAME)

        @IgnorableReturnValue
        fun enqueueUniqueWork(workManager: WorkManager): Operation {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresStorageNotLow(true)
                .build()
            val workRequest = OneTimeWorkRequest.Builder(DownloadWorker::class.java)
                .setConstraints(constraints)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            return workManager.enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                workRequest,
            )
        }

        @IgnorableReturnValue
        fun cancelAll(workManager: WorkManager): Operation =
            workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}
