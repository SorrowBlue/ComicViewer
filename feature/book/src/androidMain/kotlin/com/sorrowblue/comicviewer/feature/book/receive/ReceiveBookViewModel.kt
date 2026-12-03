/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book.receive

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sorrowblue.comicviewer.domain.model.collection.CollectionId
import com.sorrowblue.comicviewer.domain.model.common.dataOrNull
import com.sorrowblue.comicviewer.domain.usecase.file.GetIntentBookUseCase
import com.sorrowblue.comicviewer.domain.usecase.settings.ManageViewerSettingsUseCase
import com.sorrowblue.comicviewer.feature.book.BookScreenUiState
import com.sorrowblue.comicviewer.feature.book.section.BookSheetUiState
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

@AssistedInject
internal class ReceiveBookViewModel(
    @Assisted uri: String?,
    getIntentBookUseCase: GetIntentBookUseCase,
    manageViewerSettingsUseCase: ManageViewerSettingsUseCase,
) : ViewModel() {

    private val fallbackName: String = uri.orEmpty()

    val uiStateFlow: StateFlow<BookScreenUiState> = flow {
        val book = if (uri == null) {
            null
        } else {
            getIntentBookUseCase(uri).dataOrNull()
        }
        if (book != null) {
            emit(
                BookScreenUiState.Loaded(
                    book = book,
                    collectionId = CollectionId(),
                    bookSheetUiState = BookSheetUiState(book = book),
                    alwaysOpenFromFirstPage =
                        manageViewerSettingsUseCase.settings.first().alwaysOpenFromFirstPage,
                ),
            )
        } else {
            emit(BookScreenUiState.Error(fallbackName))
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BookScreenUiState.Loading(fallbackName),
    )

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(uri: String?): ReceiveBookViewModel
    }
}
