/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.bookshelf

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingConfig
import androidx.paging.cachedIn
import com.sorrowblue.comicviewer.domain.model.common.dataOrNull
import com.sorrowblue.comicviewer.domain.model.download.DownloadStatus
import com.sorrowblue.comicviewer.domain.model.download.DownloadTask
import com.sorrowblue.comicviewer.domain.usecase.bookshelf.PagingBookshelfFolderUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.CancelDownloadUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.ClearAllDownloadsUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.DeleteCompletedDownloadsUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.DeleteDownloadedBookUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.GetDownloadUsageUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.ObserveDownloadTasksUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.RetryDownloadUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@ViewModelKey
@ContributesIntoMap(AppScope::class)
internal class BookshelfViewModel(
    pagingBookshelfFolderUseCase: PagingBookshelfFolderUseCase,
    observeDownloadTasksUseCase: ObserveDownloadTasksUseCase,
    private val getDownloadUsageUseCase: GetDownloadUsageUseCase,
    private val cancelDownloadUseCase: CancelDownloadUseCase,
    private val retryDownloadUseCase: RetryDownloadUseCase,
    private val deleteDownloadedBookUseCase: DeleteDownloadedBookUseCase,
    private val deleteCompletedDownloadsUseCase: DeleteCompletedDownloadsUseCase,
    private val clearAllDownloadsUseCase: ClearAllDownloadsUseCase,
) : ViewModel() {

    private val _downloadUsageBytesFlow = MutableStateFlow(0L)
    val downloadUsageBytesFlow: StateFlow<Long> = _downloadUsageBytesFlow.asStateFlow()

    private val _isDownloadSheetBusyFlow = MutableStateFlow(false)
    val isDownloadSheetBusyFlow: StateFlow<Boolean> = _isDownloadSheetBusyFlow.asStateFlow()

    val bookshelfPagingFlow =
        pagingBookshelfFolderUseCase(PagingBookshelfFolderUseCase.Request(PagingConfig(PageSize)))
            .cachedIn(viewModelScope)

    val downloadTasksFlow: StateFlow<List<DownloadTask>> = observeDownloadTasksUseCase()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList(),
        )

    val activeDownloadCountFlow: StateFlow<Int> = downloadTasksFlow
        .map { tasks ->
            tasks.count {
                it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0,
        )

    init {
        downloadTasksFlow
            .map { tasks ->
                tasks.count { it.status == DownloadStatus.COMPLETED } to tasks.size
            }
            .distinctUntilChanged()
            .onEach { refreshDownloadUsage() }
            .launchIn(viewModelScope)
    }

    fun onCancelDownloadClick(task: DownloadTask) {
        viewModelScope.launch {
            val _ = cancelDownloadUseCase(
                CancelDownloadUseCase.TaskRequest(task.bookshelfId, task.filePath),
            )
        }
    }

    fun onCancelAllDownloadsClick() {
        viewModelScope.launch {
            val _ = cancelDownloadUseCase(CancelDownloadUseCase.AllRequest)
        }
    }

    fun onRetryDownloadClick(task: DownloadTask) {
        viewModelScope.launch {
            val _ = retryDownloadUseCase(
                RetryDownloadUseCase.Request(task.bookshelfId, task.filePath),
            )
        }
    }

    fun onDeleteDownloadClick(task: DownloadTask) {
        if (_isDownloadSheetBusyFlow.value) return
        _isDownloadSheetBusyFlow.value = true
        viewModelScope.launch {
            try {
                val _ = deleteDownloadedBookUseCase(
                    DeleteDownloadedBookUseCase.Request(task.bookshelfId, task.filePath),
                )
                refreshDownloadUsage()
            } finally {
                _isDownloadSheetBusyFlow.value = false
            }
        }
    }

    fun onDeleteCompletedDownloadsClick() {
        if (_isDownloadSheetBusyFlow.value) return
        _isDownloadSheetBusyFlow.value = true
        viewModelScope.launch {
            try {
                val _ = deleteCompletedDownloadsUseCase(Unit)
                refreshDownloadUsage()
            } finally {
                _isDownloadSheetBusyFlow.value = false
            }
        }
    }

    fun onClearAllDownloadsClick() {
        if (_isDownloadSheetBusyFlow.value) return
        _isDownloadSheetBusyFlow.value = true
        viewModelScope.launch {
            try {
                val _ = clearAllDownloadsUseCase(Unit)
                refreshDownloadUsage()
            } finally {
                _isDownloadSheetBusyFlow.value = false
            }
        }
    }

    private suspend fun refreshDownloadUsage() {
        _downloadUsageBytesFlow.value = getDownloadUsageUseCase(Unit).dataOrNull() ?: 0L
    }
}

private const val PageSize = 20
