/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.folder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.bookshelf.SmbServer
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.common.dataOrNull
import com.sorrowblue.comicviewer.domain.model.download.DownloadStatus
import com.sorrowblue.comicviewer.domain.model.download.DownloadTask
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.settings.folder.FileListDisplay
import com.sorrowblue.comicviewer.domain.model.settings.folder.FolderSortScope
import com.sorrowblue.comicviewer.domain.model.settings.folder.SortType
import com.sorrowblue.comicviewer.domain.usecase.ClearImageCacheUseCase
import com.sorrowblue.comicviewer.domain.usecase.bookshelf.FlowBookshelfUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.CancelDownloadUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.ClearAllDownloadsUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.DeleteCompletedDownloadsUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.DeleteDownloadedBookUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.EnqueueDownloadUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.GetDownloadUsageUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.ObserveDownloadTasksUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.RetryDownloadUseCase
import com.sorrowblue.comicviewer.domain.usecase.file.GetFileUseCase
import com.sorrowblue.comicviewer.domain.usecase.file.PagingFileUseCase
import com.sorrowblue.comicviewer.domain.usecase.settings.ManageFolderDisplaySettingsUseCase
import com.sorrowblue.comicviewer.feature.folder.section.FolderAppBarUiState
import com.sorrowblue.comicviewer.feature.folder.section.FolderListUiState
import com.sorrowblue.comicviewer.framework.ui.EventFlow
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal sealed interface FolderScreenUiEvent {
    data object Reload : FolderScreenUiEvent

    data class ClearImageCacheResult(val isSuccess: Boolean) : FolderScreenUiEvent

    data class DownloadEnqueued(val count: Int) : FolderScreenUiEvent

    data object DownloadFailed : FolderScreenUiEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@AssistedInject
internal class FolderViewModel(
    @Assisted private val bookshelfId: BookshelfId,
    @Assisted private val path: String,
    @Assisted private val restorePath: String?,
    @Assisted private val showSearch: Boolean,
    pagingFileUseCase: PagingFileUseCase,
    getFileUseCase: GetFileUseCase,
    flowBookshelfUseCase: FlowBookshelfUseCase,
    observeDownloadTasksUseCase: ObserveDownloadTasksUseCase,
    private val folderDisplaySettingsUseCase: ManageFolderDisplaySettingsUseCase,
    private val clearImageCacheUseCase: ClearImageCacheUseCase,
    private val enqueueDownloadUseCase: EnqueueDownloadUseCase,
    private val getDownloadUsageUseCase: GetDownloadUsageUseCase,
    private val cancelDownloadUseCase: CancelDownloadUseCase,
    private val retryDownloadUseCase: RetryDownloadUseCase,
    private val deleteDownloadedBookUseCase: DeleteDownloadedBookUseCase,
    private val deleteCompletedDownloadsUseCase: DeleteCompletedDownloadsUseCase,
    private val clearAllDownloadsUseCase: ClearAllDownloadsUseCase,
) : ViewModel() {

    private var isClearingImageCache = false
    private var isEnqueueingDownload = false

    private val downloadedOnlyFlow = MutableStateFlow(false)
    private val _downloadUsageBytesFlow = MutableStateFlow(0L)
    val downloadUsageBytesFlow: StateFlow<Long> = _downloadUsageBytesFlow.asStateFlow()

    private val _isDownloadSheetBusyFlow = MutableStateFlow(false)
    val isDownloadSheetBusyFlow: StateFlow<Boolean> = _isDownloadSheetBusyFlow.asStateFlow()

    val events: SharedFlow<FolderScreenUiEvent>
        field = EventFlow()

    val downloadTasksFlow: StateFlow<List<DownloadTask>> = observeDownloadTasksUseCase()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList(),
        )

    val pagingFlow: Flow<PagingData<File>> = downloadedOnlyFlow
        .flatMapLatest { downloadedOnly ->
            pagingFileUseCase(
                PagingFileUseCase.Request(
                    PagingConfig(
                        pageSize = PageSize,
                        prefetchDistance = PrefetchDistance,
                        initialLoadSize = InitialLoadSize,
                        jumpThreshold = JumpThreshold,
                    ),
                    bookshelfId = bookshelfId,
                    path = path,
                    downloadedOnly = downloadedOnly,
                ),
            )
        }
        .cachedIn(viewModelScope)

    private val downloadSummaryFlow = combine(
        downloadedOnlyFlow,
        downloadTasksFlow,
    ) { downloadedOnly, tasks ->
        val activeCount = tasks.count {
            it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING
        }
        val downloadedPaths = tasks.collectDownloadedPathsWithAncestors(bookshelfId)
        Triple(downloadedOnly, activeCount, downloadedPaths)
    }

    val uiState: StateFlow<FolderScreenUiState> = combine(
        folderDisplaySettingsUseCase.settings.distinctUntilChanged(),
        getFileUseCase(GetFileUseCase.Request(bookshelfId, path))
            .map { it.dataOrNull()?.name.orEmpty() }.distinctUntilChanged(),
        flowBookshelfUseCase(bookshelfId)
            .map { it.dataOrNull() }.distinctUntilChanged(),
        downloadSummaryFlow,
    ) { folderDisplaySettings, title, bookshelf, (downloadedOnly, activeCount, downloadedPaths) ->
        FolderScreenUiState(
            folderAppBarUiState = FolderAppBarUiState(
                title = title,
                showSearch = showSearch,
                sortScope = folderDisplaySettings.currentSortScope(bookshelfId, path),
                sortType = folderDisplaySettings.currentSortType(bookshelfId, path),
                fileListDisplay = folderDisplaySettings.fileListDisplay,
                showHiddenFiles = folderDisplaySettings.showHiddenFiles,
                canDownloadFolder = bookshelf is SmbServer,
                downloadedOnly = downloadedOnly,
                activeDownloadCount = activeCount,
            ),
            folderListUiState = FolderListUiState(
                title = title,
                emphasisPath = restorePath.orEmpty(),
                downloadedPaths = downloadedPaths,
                fileLazyVerticalGridUiState = FolderListUiState().fileLazyVerticalGridUiState.copy(
                    fileListDisplay = folderDisplaySettings.fileListDisplay,
                    columnSize = folderDisplaySettings.gridColumnSize,
                    imageScale = folderDisplaySettings.imageScale,
                    imageFilterQuality = folderDisplaySettings.imageFilterQuality,
                    fontSize = folderDisplaySettings.fontSize,
                    showThumbnails = folderDisplaySettings.showThumbnails,
                ),
            ),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = FolderScreenUiState(
            folderAppBarUiState = FolderAppBarUiState(showSearch = showSearch),
            folderListUiState = FolderListUiState(emphasisPath = restorePath.orEmpty()),
        ),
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

    fun onSortClick(sortType: SortType) {
        viewModelScope.launch {
            if (folderDisplaySettingsUseCase.updateSortType(bookshelfId, path, sortType)) {
                events.tryEmit(FolderScreenUiEvent.Reload)
            }
        }
    }

    fun onSortScopeClick(scope: FolderSortScope) {
        viewModelScope.launch {
            if (folderDisplaySettingsUseCase.updateSortScope(bookshelfId, path, scope)) {
                events.tryEmit(FolderScreenUiEvent.Reload)
            }
        }
    }

    fun onFileListDisplayChange(fileListDisplay: FileListDisplay) {
        viewModelScope.launch {
            folderDisplaySettingsUseCase.edit {
                it.copy(fileListDisplay = fileListDisplay)
            }
        }
    }

    fun onGridSizeClick() {
        viewModelScope.launch {
            folderDisplaySettingsUseCase.edit {
                it.copy(
                    gridColumnSize = when (it.gridColumnSize) {
                        Medium -> Large
                        Large -> Medium
                    },
                )
            }
        }
    }

    fun onHiddenFilesChange(checked: Boolean) {
        viewModelScope.launch {
            var isChanged = false
            folderDisplaySettingsUseCase.edit {
                isChanged = it.showHiddenFiles != checked
                it.copy(showHiddenFiles = checked)
            }
            if (isChanged) {
                events.tryEmit(FolderScreenUiEvent.Reload)
            }
        }
    }

    fun onDownloadedOnlyToggle() {
        downloadedOnlyFlow.value = !downloadedOnlyFlow.value
    }

    fun onDownloadFolderConfirm(includeSubfolders: Boolean) {
        if (isEnqueueingDownload) return
        isEnqueueingDownload = true
        viewModelScope.launch {
            val result = try {
                enqueueDownloadUseCase(
                    EnqueueDownloadUseCase.FolderRequest(
                        bookshelfId = bookshelfId,
                        path = path,
                        includeSubfolders = includeSubfolders,
                    ),
                )
            } finally {
                isEnqueueingDownload = false
            }
            when (result) {
                is Resource.Success -> events.tryEmit(
                    FolderScreenUiEvent.DownloadEnqueued(result.data),
                )

                is Resource.Error -> events.tryEmit(FolderScreenUiEvent.DownloadFailed)
            }
        }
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

    fun onClearImageCacheConfirm(includeSubfolders: Boolean) {
        if (isClearingImageCache) return
        isClearingImageCache = true
        viewModelScope.launch {
            val result = try {
                clearImageCacheUseCase(
                    ClearImageCacheUseCase.FolderRequest(
                        bookshelfId = bookshelfId,
                        path = path,
                        includeSubfolders = includeSubfolders,
                    ),
                )
            } finally {
                isClearingImageCache = false
            }
            events.tryEmit(FolderScreenUiEvent.ClearImageCacheResult(result is Resource.Success))
        }
    }

    private suspend fun refreshDownloadUsage() {
        _downloadUsageBytesFlow.value = getDownloadUsageUseCase(Unit).dataOrNull() ?: 0L
    }

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(
            bookshelfId: BookshelfId,
            path: String,
            restorePath: String?,
            showSearch: Boolean,
        ): FolderViewModel
    }
}

private fun List<DownloadTask>.collectDownloadedPathsWithAncestors(
    targetBookshelfId: BookshelfId,
): Set<String> {
    val result = mutableSetOf<String>()
    forEach { task ->
        if (task.bookshelfId == targetBookshelfId && task.status == DownloadStatus.COMPLETED) {
            result.add(task.filePath)
            var current = task.parentPath.trimEnd('/', '\\')
            if (current.isEmpty()) {
                if (task.parentPath.isNotEmpty()) {
                    result.add(task.parentPath)
                }
            } else {
                while (current.isNotEmpty()) {
                    val addedPlain = result.add(current)
                    val addedSlash = result.add("$current/")
                    if (!addedPlain && !addedSlash) break
                    val lastSlash = maxOf(current.lastIndexOf('/'), current.lastIndexOf('\\'))
                    current = if (lastSlash <= 0) "" else current.substring(0, lastSlash)
                }
            }
        }
    }
    return result
}

private const val PageSize = 60
private const val PrefetchDistance = 30
private const val InitialLoadSize = 60
private const val JumpThreshold = PageSize * 3
