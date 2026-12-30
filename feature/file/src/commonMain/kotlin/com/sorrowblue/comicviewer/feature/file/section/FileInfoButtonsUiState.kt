/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.file.section

internal sealed interface FileDownloadButtonState {
    data object Hidden : FileDownloadButtonState

    data object DownloadBook : FileDownloadButtonState

    data object Queued : FileDownloadButtonState

    data class Downloading(val progressPercent: Int) : FileDownloadButtonState

    data object DeleteSourceDownload : FileDownloadButtonState

    data object DownloadFolder : FileDownloadButtonState
}

internal data class FileInfoButtonsUiState(
    val readLaterChecked: Boolean = false,
    val readLaterLoading: Boolean = false,
    val isOpenFolderEnabled: Boolean = false,
    val clearImageCacheLoading: Boolean = false,
    val downloadState: FileDownloadButtonState = FileDownloadButtonState.Hidden,
    val downloadActionLoading: Boolean = false,
)
