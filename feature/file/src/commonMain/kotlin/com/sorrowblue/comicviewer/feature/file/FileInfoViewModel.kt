/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.file

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingConfig
import androidx.paging.cachedIn
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.common.dataOrNull
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.BookFolder
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.file.Folder
import com.sorrowblue.comicviewer.domain.usecase.ClearImageCacheUseCase
import com.sorrowblue.comicviewer.domain.usecase.file.GetFileAttributeUseCase
import com.sorrowblue.comicviewer.domain.usecase.file.GetFileSizeUseCase
import com.sorrowblue.comicviewer.domain.usecase.file.PagingFolderBookThumbnailsUseCase
import com.sorrowblue.comicviewer.domain.usecase.readlater.AddReadLaterUseCase
import com.sorrowblue.comicviewer.domain.usecase.readlater.DeleteReadLaterUseCase
import com.sorrowblue.comicviewer.domain.usecase.readlater.ExistsReadLaterUseCase
import com.sorrowblue.comicviewer.feature.file.section.FileInfoButtonsUiState
import com.sorrowblue.comicviewer.framework.ui.EventFlow
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal sealed interface FileInfoEvent {
    data class ClearImageCacheResult(val isSuccess: Boolean) : FileInfoEvent
}

@AssistedInject
internal class FileInfoViewModel(
    @Assisted private val file: File,
    @Assisted private val isOpenFolderEnabled: Boolean,
    getFileAttributeUseCase: GetFileAttributeUseCase,
    existsReadLaterUseCase: ExistsReadLaterUseCase,
    getFileSizeUseCase: GetFileSizeUseCase,
    pagingFolderBookThumbnailsUseCase: PagingFolderBookThumbnailsUseCase,
    private val addReadLaterUseCase: AddReadLaterUseCase,
    private val deleteReadLaterUseCase: DeleteReadLaterUseCase,
    private val clearImageCacheUseCase: ClearImageCacheUseCase,
) : ViewModel() {

    val events: SharedFlow<FileInfoEvent>
        field = EventFlow()

    private val fileFlow = MutableStateFlow(file)
    private val readLaterLoadingFlow = MutableStateFlow(false)
    private val clearImageCacheLoadingFlow = MutableStateFlow(false)
    private val fileAttributeFlow =
        getFileAttributeUseCase(GetFileAttributeUseCase.Request(file.bookshelfId, file.path))
            .map { it.dataOrNull() }
            .shareIn(viewModelScope, SharingStarted.Eagerly, 1)

    private val isReadLaterFlow =
        existsReadLaterUseCase(ExistsReadLaterUseCase.Request(file.bookshelfId, file.path))
            .map { it.dataOrNull() ?: false }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val fileSizeFlow =
        getFileSizeUseCase(GetFileSizeUseCase.Request(file.bookshelfId, file.path))
            .map { it.dataOrNull() ?: -1L }
            .shareIn(viewModelScope, SharingStarted.Eagerly, 1)

    private val buttonsUiStateFlow = combine(
        isReadLaterFlow,
        readLaterLoadingFlow,
        clearImageCacheLoadingFlow,
    ) { isReadLater, readLaterLoading, clearImageCacheLoading ->
        FileInfoButtonsUiState(
            readLaterChecked = isReadLater,
            readLaterLoading = readLaterLoading,
            isOpenFolderEnabled = isOpenFolderEnabled,
            clearImageCacheLoading = clearImageCacheLoading,
        )
    }

    val uiState = combine(
        fileFlow,
        fileSizeFlow,
        fileAttributeFlow,
        buttonsUiStateFlow,
    ) { currentFile, fileSize, fileAttribute, buttonsUiState ->
        val resolvedSize = if (0 <= fileSize) fileSize else currentFile.size
        FileInfoScreenUiState(
            file = when (currentFile) {
                is BookFile -> currentFile.copy(size = resolvedSize)
                is BookFolder -> currentFile.copy(size = resolvedSize)
                is Folder -> currentFile.copy(size = resolvedSize)
            },
            attribute = fileAttribute,
            fileInfoButtonsUiState = buttonsUiState,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        FileInfoScreenUiState(
            file,
            fileInfoButtonsUiState = FileInfoButtonsUiState(
                isOpenFolderEnabled = isOpenFolderEnabled,
            ),
        ),
    )

    val pagingFlow = if (file is Book) {
        null
    } else {
        pagingFolderBookThumbnailsUseCase(
            PagingFolderBookThumbnailsUseCase.Request(
                file.bookshelfId,
                file.path,
                PagingConfig(PageSize),
            ),
        ).cachedIn(viewModelScope)
    }

    fun onFileChange(file: File) {
        fileFlow.value = file
    }

    fun updateReadLater() {
        readLaterLoadingFlow.value = true
        viewModelScope.launch {
            delay(300.milliseconds)
            if (isReadLaterFlow.value) {
                deleteReadLaterUseCase(DeleteReadLaterUseCase.Request(file.bookshelfId, file.path))
            } else {
                addReadLaterUseCase(AddReadLaterUseCase.Request(file.bookshelfId, file.path))
            }
            readLaterLoadingFlow.value = false
        }
    }

    fun clearBookImageCache() {
        if (clearImageCacheLoadingFlow.value) return
        clearImageCacheLoadingFlow.value = true
        viewModelScope.launch {
            val result = try {
                val currentFile = fileFlow.value
                clearImageCacheUseCase(
                    ClearImageCacheUseCase.BookRequest(
                        bookshelfId = currentFile.bookshelfId,
                        path = currentFile.path,
                        totalPageCount = (currentFile as? Book)?.totalPageCount ?: 0,
                    ),
                )
            } finally {
                clearImageCacheLoadingFlow.value = false
            }
            events.tryEmit(FileInfoEvent.ClearImageCacheResult(result is Resource.Success))
        }
    }

    fun clearFolderImageCache(includeSubfolders: Boolean) {
        if (clearImageCacheLoadingFlow.value) return
        clearImageCacheLoadingFlow.value = true
        viewModelScope.launch {
            val result = try {
                val currentFile = fileFlow.value
                clearImageCacheUseCase(
                    ClearImageCacheUseCase.FolderRequest(
                        bookshelfId = currentFile.bookshelfId,
                        path = currentFile.path,
                        includeSubfolders = includeSubfolders,
                    ),
                )
            } finally {
                clearImageCacheLoadingFlow.value = false
            }
            events.tryEmit(FileInfoEvent.ClearImageCacheResult(result is Resource.Success))
        }
    }

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(file: File, isOpenFolderEnabled: Boolean): FileInfoViewModel
    }
}

private const val PageSize = 10
