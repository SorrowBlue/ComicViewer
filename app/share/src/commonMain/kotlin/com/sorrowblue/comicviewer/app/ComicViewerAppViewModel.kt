/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.common.fold
import com.sorrowblue.comicviewer.domain.model.file.Folder
import com.sorrowblue.comicviewer.domain.usecase.GetNavigationHistoryUseCase
import com.sorrowblue.comicviewer.domain.usecase.invoke
import com.sorrowblue.comicviewer.domain.usecase.settings.ManageDisplaySettingsUseCase
import com.sorrowblue.comicviewer.domain.usecase.storage.CloseIdleStorageConnectionsUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import logcat.LogPriority
import logcat.logcat

@ViewModelKey
@ContributesIntoMap(AppScope::class)
internal class ComicViewerAppViewModel(
    private val manageDisplaySettingsUseCase: ManageDisplaySettingsUseCase,
    private val getNavigationHistoryUseCase: GetNavigationHistoryUseCase,
    private val closeIdleStorageConnectionsUseCase: CloseIdleStorageConnectionsUseCase,
) : ViewModel() {

    fun onAppStop() {
        val _ = viewModelScope.launch {
            closeIdleStorageConnectionsUseCase()
        }
    }

    private var isNavigationRestored = false
    private var restorationJob: Job? = null
    private var timeoutJob: Job? = null

    fun restore(allowNavigationRestored: Boolean) {
        if (isNavigationRestored) return
        isNavigationRestored = true
        if (allowNavigationRestored) {
            viewModelScope.launch {
                if (manageDisplaySettingsUseCase.settings.first().restoreOnLaunch) {
                    restoreNavigationWithTimeout()
                } else {
                    completeNavigationRestore()
                }
            }
        } else {
            completeNavigationRestore()
        }
    }

    val shouldKeepSplash: StateFlow<Boolean>
        field = MutableStateFlow(true)

    val isInitializedNavigation: StateFlow<Boolean>
        field = MutableStateFlow(false)

    val restoreNavigation: SharedFlow<RestoreNavigation>
        field = MutableSharedFlow<RestoreNavigation>()

    fun completeScreenInitialize() {
        shouldKeepSplash.value = false
    }

    fun completeNavigationRestore() {
        restorationJob?.cancel()
        restorationJob = null
        timeoutJob?.cancel()
        timeoutJob = null
        isInitializedNavigation.value = true
        completeScreenInitialize()
    }

    private fun restoreNavigationWithTimeout() {
        restorationJob = viewModelScope.launch {
            restoreNavigation()
        }
        timeoutJob = viewModelScope.launch {
            delay(RESTORE_TIMEOUT_MILLIS.milliseconds)
            completeNavigationRestore()
        }
    }

    private suspend fun restoreNavigation() {
        val history = getNavigationHistoryUseCase().first().fold({ it }, { null })
        if (history?.folderList.isNullOrEmpty()) {
            completeNavigationRestore()
            return
        }

        val (folderList, book) = history
        val bookshelfId = folderList.first().bookshelfId

        if (folderList.size == 1) {
            navigateToSingleFolder(bookshelfId, folderList.first().path, book.path)
        } else {
            navigateToNestedFolders(bookshelfId, folderList, book.path)
        }
    }

    private suspend fun navigateToSingleFolder(
        bookshelfId: BookshelfId,
        path: String,
        bookPath: String,
    ) {
        restoreNavigation.emit(
            RestoreNavigation(
                bookshelfId = bookshelfId,
                path = path,
                restorePath = bookPath,
                onRestoreComplete = ::completeNavigationRestore,
            ),
        )
        logcat("RESTORE_NAVIGATION", LogPriority.INFO) {
            "bookshelf(${bookshelfId.value}) -> folder($path)"
        }
    }

    private suspend fun navigateToNestedFolders(
        bookshelfId: BookshelfId,
        folderList: List<Folder>,
        bookPath: String,
    ) {
        // Navigate to first folder
        restoreNavigation.emit(
            RestoreNavigation(
                bookshelfId = bookshelfId,
                path = folderList.first().path,
                restorePath = null,
            ),
        )
        logcat("RESTORE_NAVIGATION", LogPriority.INFO) {
            "bookshelf(${bookshelfId.value}) -> folder(${folderList.first().path})"
        }

        // Navigate through intermediate folders
        folderList.drop(1).dropLast(1).forEach { folder ->

            restoreNavigation.emit(
                RestoreNavigation(
                    bookshelfId = bookshelfId,
                    path = folder.path,
                    restorePath = null,
                ),
            )
            logcat("RESTORE_NAVIGATION", LogPriority.INFO) {
                "-> folder(${folder.path})"
            }
        }

        // Navigate to last folder with book restoration

        restoreNavigation.emit(
            RestoreNavigation(
                bookshelfId = bookshelfId,
                path = folderList.last().path,
                restorePath = bookPath,
                onRestoreComplete = ::completeNavigationRestore,
            ),
        )
        logcat("RESTORE_NAVIGATION", LogPriority.INFO) {
            "-> folder(${folderList.last().path}), $bookPath"
        }
    }
}

private const val RESTORE_TIMEOUT_MILLIS = 3000L
