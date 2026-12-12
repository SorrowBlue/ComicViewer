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
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.common.dataOrNull
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.settings.folder.FileListDisplay
import com.sorrowblue.comicviewer.domain.model.settings.folder.FolderSortScope
import com.sorrowblue.comicviewer.domain.model.settings.folder.SortType
import com.sorrowblue.comicviewer.domain.usecase.ClearImageCacheUseCase
import com.sorrowblue.comicviewer.domain.usecase.bookshelf.GetBookshelfInfoUseCase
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
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal sealed interface FolderScreenUiEvent {
    data object Reload : FolderScreenUiEvent

    data class ClearImageCacheResult(val isSuccess: Boolean) : FolderScreenUiEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@AssistedInject
internal class FolderViewModel(
    @Assisted private val bookshelfId: BookshelfId,
    @Assisted private val path: String,
    @Assisted private val restorePath: String?,
    @Assisted private val showSearch: Boolean,
    getBookshelfInfoUseCase: GetBookshelfInfoUseCase,
    private val pagingFileUseCase: PagingFileUseCase,
    getFileUseCase: GetFileUseCase,
    private val folderDisplaySettingsUseCase: ManageFolderDisplaySettingsUseCase,
    private val clearImageCacheUseCase: ClearImageCacheUseCase,
) : ViewModel() {

    private var isClearingImageCache = false

    val events: SharedFlow<FolderScreenUiEvent>
        field = EventFlow()

    val pagingFlow: Flow<PagingData<File>> =
        getBookshelfInfoUseCase(bookshelfId).map { resource ->
            if (resource is Resource.Success) resource.data.bookshelf else null
        }.distinctUntilChanged().flatMapLatest { bookshelf ->
            if (bookshelf == null) {
                emptyFlow()
            } else {
                pagingFileUseCase(
                    PagingFileUseCase.Request(
                        PagingConfig(
                            pageSize = PageSize,
                            prefetchDistance = PrefetchDistance,
                            initialLoadSize = InitialLoadSize,
                            jumpThreshold = JumpThreshold,
                        ),
                        bookshelfId,
                        path,
                    ),
                )
            }
        }.cachedIn(viewModelScope)

    val uiState: StateFlow<FolderScreenUiState> = combine(
        folderDisplaySettingsUseCase.settings.distinctUntilChanged(),
        getFileUseCase(GetFileUseCase.Request(bookshelfId, path))
            .map { it.dataOrNull()?.name.orEmpty() }.distinctUntilChanged(),
    ) { folderDisplaySettings, title ->
        FolderScreenUiState(
            folderAppBarUiState = FolderAppBarUiState(
                title = title,
                showSearch = showSearch,
                sortScope = folderDisplaySettings.currentSortScope(bookshelfId, path),
                sortType = folderDisplaySettings.currentSortType(bookshelfId, path),
                fileListDisplay = folderDisplaySettings.fileListDisplay,
                showHiddenFiles = folderDisplaySettings.showHiddenFiles,
            ),
            folderListUiState = FolderListUiState(
                emphasisPath = restorePath.orEmpty(),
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

private const val PageSize = 60
private const val PrefetchDistance = 30
private const val InitialLoadSize = 60
private const val JumpThreshold = PageSize * 3
