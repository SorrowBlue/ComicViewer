/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.common.file

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sorrowblue.comicviewer.domain.model.download.DownloadStatus
import com.sorrowblue.comicviewer.domain.model.download.DownloadTask
import com.sorrowblue.comicviewer.framework.designsystem.icon.ComicIcons
import com.sorrowblue.comicviewer.framework.designsystem.theme.ComicTheme
import com.sorrowblue.comicviewer.framework.ui.FrameworkResString
import comicviewer.feature.common.generated.resources.Res
import comicviewer.feature.common.generated.resources.download_sheet_action_cancel
import comicviewer.feature.common.generated.resources.download_sheet_action_delete
import comicviewer.feature.common.generated.resources.download_sheet_action_retry
import comicviewer.feature.common.generated.resources.download_sheet_books_empty
import comicviewer.feature.common.generated.resources.download_sheet_books_title
import comicviewer.feature.common.generated.resources.download_sheet_cancel_all
import comicviewer.feature.common.generated.resources.download_sheet_clear_all
import comicviewer.feature.common.generated.resources.download_sheet_clear_dialog_message
import comicviewer.feature.common.generated.resources.download_sheet_clear_dialog_title
import comicviewer.feature.common.generated.resources.download_sheet_confirm_delete
import comicviewer.feature.common.generated.resources.download_sheet_delete_completed
import comicviewer.feature.common.generated.resources.download_sheet_label_unread
import comicviewer.feature.common.generated.resources.download_sheet_queue_empty
import comicviewer.feature.common.generated.resources.download_sheet_queue_title
import comicviewer.feature.common.generated.resources.download_sheet_status_cancelled
import comicviewer.feature.common.generated.resources.download_sheet_status_downloading
import comicviewer.feature.common.generated.resources.download_sheet_status_failed
import comicviewer.feature.common.generated.resources.download_sheet_status_queued
import comicviewer.feature.common.generated.resources.download_sheet_title
import comicviewer.feature.common.generated.resources.download_sheet_usage_summary
import comicviewer.feature.common.generated.resources.file_label_read_completed
import comicviewer.framework.ui.generated.resources.cancel
import kotlin.math.pow
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/**
 * Bottom sheet for managing offline downloads, transfer queue status, storage usage, and
 * bulk deletion of completed reads.
 *
 * @param tasks All tracked download tasks across non-deleted bookshelves.
 * @param usageBytes Total bytes currently used by downloaded files on disk.
 * @param isBusy Whether a bulk clear or deletion operation is currently running.
 * @param onDismissRequest Callback invoked when the sheet is dismissed.
 * @param onOpenBookClick Callback invoked when a completed downloaded book is tapped.
 * @param onCancelTaskClick Callback invoked to cancel a queued or downloading task.
 * @param onCancelAllClick Callback invoked to cancel all queued and active tasks.
 * @param onRetryTaskClick Callback invoked to retry a failed or canceled task.
 * @param onDeleteTaskClick Callback invoked to delete a single downloaded book's local copy.
 * @param onDeleteCompletedClick Callback invoked to delete all fully-read downloaded books.
 * @param onClearAllClick Callback invoked after confirmation to delete all offline downloads.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadManagerSheet(
    tasks: List<DownloadTask>,
    usageBytes: Long,
    isBusy: Boolean,
    onDismissRequest: () -> Unit,
    onOpenBookClick: (DownloadTask) -> Unit,
    onCancelTaskClick: (DownloadTask) -> Unit,
    onCancelAllClick: () -> Unit,
    onRetryTaskClick: (DownloadTask) -> Unit,
    onDeleteTaskClick: (DownloadTask) -> Unit,
    onDeleteCompletedClick: () -> Unit,
    onClearAllClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    val queueTasks = remember(tasks) {
        tasks.filter { it.status != DownloadStatus.COMPLETED }
    }
    val completedTasks = remember(tasks) {
        tasks.filter { it.status == DownloadStatus.COMPLETED }
    }
    val readCompletedCount = remember(completedTasks) {
        completedTasks.count { it.isReadCompleted }
    }
    val hasActiveTasks = remember(queueTasks) {
        queueTasks.any {
            it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        modifier = modifier.testTag("DownloadManagerSheet"),
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            item(key = "header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(Res.string.download_sheet_title),
                        style = ComicTheme.typography.titleLarge,
                    )
                    Text(
                        text = stringResource(
                            Res.string.download_sheet_usage_summary,
                            usageBytes.asFormattedByteSize(),
                            completedTasks.size,
                        ),
                        style = ComicTheme.typography.bodyMedium,
                        color = ComicTheme.colorScheme.onSurfaceVariant,
                    )
                    if (readCompletedCount > 0) {
                        FilledTonalButton(
                            onClick = onDeleteCompletedClick,
                            enabled = !isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = ButtonDefaults.MinHeight)
                                .testTag("DeleteCompletedDownloadsButton"),
                        ) {
                            Icon(
                                imageVector = ComicIcons.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text(
                                text = stringResource(
                                    Res.string.download_sheet_delete_completed,
                                    readCompletedCount,
                                ),
                            )
                        }
                    }
                }
            }

            item(key = "queue_header") {
                HorizontalDivider()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.download_sheet_queue_title),
                        style = ComicTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (hasActiveTasks) {
                        TextButton(
                            onClick = onCancelAllClick,
                            modifier = Modifier.testTag("CancelAllDownloadsButton"),
                        ) {
                            Text(stringResource(Res.string.download_sheet_cancel_all))
                        }
                    }
                }
            }

            if (queueTasks.isEmpty()) {
                item(key = "queue_empty") {
                    Text(
                        text = stringResource(Res.string.download_sheet_queue_empty),
                        style = ComicTheme.typography.bodyMedium,
                        color = ComicTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(
                    items = queueTasks,
                    key = { "q:${it.bookshelfId.value}:${it.filePath}" },
                ) { task ->
                    QueueTaskRow(
                        task = task,
                        onCancelClick = { onCancelTaskClick(task) },
                        onRetryClick = { onRetryTaskClick(task) },
                    )
                }
            }

            item(key = "books_header") {
                HorizontalDivider()
                Text(
                    text = stringResource(Res.string.download_sheet_books_title),
                    style = ComicTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            if (completedTasks.isEmpty()) {
                item(key = "books_empty") {
                    Text(
                        text = stringResource(Res.string.download_sheet_books_empty),
                        style = ComicTheme.typography.bodyMedium,
                        color = ComicTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(
                    items = completedTasks,
                    key = { "c:${it.bookshelfId.value}:${it.filePath}" },
                ) { task ->
                    CompletedBookRow(
                        task = task,
                        enabled = !isBusy,
                        onOpenClick = { onOpenBookClick(task) },
                        onDeleteClick = { onDeleteTaskClick(task) },
                    )
                }
            }

            item(key = "clear_all") {
                Spacer(Modifier.size(4.dp))
                OutlinedButton(
                    onClick = { showClearConfirmDialog = true },
                    enabled = !isBusy && (tasks.isNotEmpty() || usageBytes > 0L),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ClearAllDownloadsButton"),
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                    } else {
                        Icon(
                            imageVector = ComicIcons.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                    }
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text(stringResource(Res.string.download_sheet_clear_all))
                }
            }
        }
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            title = {
                Text(stringResource(Res.string.download_sheet_clear_dialog_title))
            },
            text = {
                Text(stringResource(Res.string.download_sheet_clear_dialog_message))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirmDialog = false
                        onClearAllClick()
                    },
                    modifier = Modifier.testTag("ConfirmButton"),
                ) {
                    Text(stringResource(Res.string.download_sheet_confirm_delete))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirmDialog = false },
                    modifier = Modifier.testTag("DismissButton"),
                ) {
                    Text(stringResource(FrameworkResString.cancel))
                }
            },
        )
    }
}

@Composable
private fun QueueTaskRow(task: DownloadTask, onCancelClick: () -> Unit, onRetryClick: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.fileName,
                    style = ComicTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val statusText = when (task.status) {
                    DownloadStatus.QUEUED ->
                        stringResource(Res.string.download_sheet_status_queued)

                    DownloadStatus.DOWNLOADING ->
                        stringResource(
                            Res.string.download_sheet_status_downloading,
                            task.progressPercent(),
                        )

                    DownloadStatus.FAILED ->
                        task.errorMessage?.takeIf { it.isNotBlank() }
                            ?: stringResource(Res.string.download_sheet_status_failed)

                    DownloadStatus.CANCELLED ->
                        stringResource(Res.string.download_sheet_status_cancelled)

                    DownloadStatus.COMPLETED -> ""
                }
                Text(
                    text = statusText,
                    style = ComicTheme.typography.bodySmall,
                    color = if (task.status == DownloadStatus.FAILED) {
                        ComicTheme.colorScheme.error
                    } else {
                        ComicTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            when (task.status) {
                DownloadStatus.QUEUED,
                DownloadStatus.DOWNLOADING,
                -> {
                    IconButton(onClick = onCancelClick) {
                        Icon(
                            imageVector = ComicIcons.Close,
                            contentDescription = stringResource(
                                Res.string.download_sheet_action_cancel,
                            ),
                        )
                    }
                }

                DownloadStatus.FAILED,
                DownloadStatus.CANCELLED,
                -> {
                    IconButton(onClick = onRetryClick) {
                        Icon(
                            imageVector = ComicIcons.Refresh,
                            contentDescription = stringResource(
                                Res.string.download_sheet_action_retry,
                            ),
                        )
                    }
                }

                DownloadStatus.COMPLETED -> Unit
            }
        }
        if (task.status == DownloadStatus.DOWNLOADING) {
            Spacer(modifier = Modifier.size(4.dp))
            val fraction = task.progressFraction()
            if (fraction != null) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun CompletedBookRow(
    task: DownloadTask,
    enabled: Boolean,
    onOpenClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onOpenClick)
            .padding(vertical = 4.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = task.fileName,
                style = ComicTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val statusLabel = when {
                task.isReadCompleted -> stringResource(Res.string.file_label_read_completed)

                task.totalPageCount > 0 && task.lastReadTime > 0L ->
                    "${((task.lastPageRead + 1).toFloat() / task.totalPageCount * PercentMultiplier).roundToInt().coerceIn(
                        0,
                        PercentMultiplier,
                    )}%"

                else -> stringResource(Res.string.download_sheet_label_unread)
            }
            val locationLabel = buildString {
                if (task.bookshelfName.isNotBlank()) {
                    append(task.bookshelfName)
                }
                if (task.parentPath.isNotBlank()) {
                    if (isNotEmpty()) append(' ')
                    append(task.parentPath)
                }
            }
            val sizeLabel = task.totalBytes.asFormattedByteSize()
            Text(
                text = listOfNotNull(
                    locationLabel.takeIf { it.isNotBlank() },
                    sizeLabel,
                    statusLabel,
                ).joinToString(" • "),
                style = ComicTheme.typography.bodySmall,
                color = ComicTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onDeleteClick, enabled = enabled) {
            Icon(
                imageVector = ComicIcons.Delete,
                contentDescription = stringResource(Res.string.download_sheet_action_delete),
                tint = ComicTheme.colorScheme.error,
            )
        }
    }
}

private fun DownloadTask.progressFraction(): Float? = when {
    totalBytes > 0L -> (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
    totalFiles > 0 -> (filesDownloaded.toFloat() / totalFiles.toFloat()).coerceIn(0f, 1f)
    else -> null
}

private fun DownloadTask.progressPercent(): Int =
    ((progressFraction() ?: 0f) * PercentMultiplier).roundToInt().coerceIn(0, PercentMultiplier)

private fun Long.asFormattedByteSize(): String {
    val safeBytes = coerceAtLeast(0L)
    if (safeBytes < ByteUnit) {
        return "$safeBytes B"
    }
    var value = safeBytes / ByteUnit
    return if (value < ByteUnit) {
        "${value.formatDecimal()} KB"
    } else {
        value /= ByteUnit
        if (value < ByteUnit) {
            "${value.formatDecimal()} MB"
        } else {
            value /= ByteUnit
            "${value.formatDecimal()} GB"
        }
    }
}

private fun Float.formatDecimal(decimalPlaces: Int = 1): String {
    val multiplier = 10.0.pow(decimalPlaces.toDouble())
    return ((this * multiplier).roundToInt() / multiplier).toString()
}

private const val ByteUnit = 1024f
private const val PercentMultiplier = 100
