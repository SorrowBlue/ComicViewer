/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book.menu

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.settings.BookSettings
import com.sorrowblue.comicviewer.domain.usecase.ClearImageCacheUseCase
import com.sorrowblue.comicviewer.domain.usecase.settings.ManageBookSettingsUseCase
import com.sorrowblue.comicviewer.framework.ui.EventFlow
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch

internal sealed interface BookMenuEvent {
    data class ClearImageCacheResult(val isSuccess: Boolean) : BookMenuEvent
}

@ViewModelKey
@ContributesIntoMap(AppScope::class)
internal class BookMenuViewModel(
    private val manageBookSettingsUseCase: ManageBookSettingsUseCase,
    private val clearImageCacheUseCase: ClearImageCacheUseCase,
) : ViewModel() {

    val events: SharedFlow<BookMenuEvent>
        field = EventFlow()

    val isClearingImageCacheFlow: StateFlow<Boolean>
        field = MutableStateFlow(false)

    val bookSettingsFlow =
        manageBookSettingsUseCase.settings.shareIn(viewModelScope, SharingStarted.Eagerly, 1)

    fun updateBookSettings(settings: BookSettings) {
        viewModelScope.launch {
            manageBookSettingsUseCase.edit { settings }
        }
    }

    fun clearImageCache(bookshelfId: BookshelfId, path: String, totalPageCount: Int) {
        if (isClearingImageCacheFlow.value) return
        isClearingImageCacheFlow.value = true
        viewModelScope.launch {
            val result = try {
                clearImageCacheUseCase(
                    ClearImageCacheUseCase.BookRequest(
                        bookshelfId = bookshelfId,
                        path = path,
                        totalPageCount = totalPageCount,
                    ),
                )
            } finally {
                isClearingImageCacheFlow.value = false
            }
            events.tryEmit(BookMenuEvent.ClearImageCacheResult(result is Resource.Success))
        }
    }
}
