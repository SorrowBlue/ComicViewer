/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.file

import androidx.paging.PagingConfig
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.file.IFolder
import com.sorrowblue.comicviewer.domain.model.search.SearchCondition
import com.sorrowblue.comicviewer.domain.repository.BookshelfRepository
import com.sorrowblue.comicviewer.domain.repository.FileRepository
import com.sorrowblue.comicviewer.domain.repository.SettingsRepository
import com.sorrowblue.comicviewer.domain.usecase.PagingUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take

/**
 * Observes paginated [File] items inside a folder on a bookshelf.
 */
fun interface PagingFileUseCase : PagingUseCase<PagingFileUseCase.Request, File> {

    /**
     * Request parameters for [PagingFileUseCase].
     *
     * @property pagingConfig Configuration for pagination.
     * @property bookshelfId The ID of the bookshelf.
     * @property path The path of the folder.
     * @property downloadedOnly Whether to restrict results to downloaded books and ancestor folders.
     */
    data class Request(
        val pagingConfig: PagingConfig,
        val bookshelfId: BookshelfId,
        val path: String,
        val downloadedOnly: Boolean = false,
    )
}

@Inject
@ContributesBinding(AppScope::class)
internal class PagingFileUseCaseImpl(
    private val bookshelfRepository: BookshelfRepository,
    private val fileRepository: FileRepository,
    private val settingsRepository: SettingsRepository,
) : PagingFileUseCase {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun invoke(request: PagingFileUseCase.Request) = bookshelfRepository
        .flow(request.bookshelfId)
        .distinctUntilChanged()
        .flatMapLatest { bookshelf ->
            if (bookshelf == null) {
                return@flatMapLatest emptyFlow()
            }
            fileRepository.flow(request.bookshelfId, request.path)
                .catch { e ->
                    if (e is CancellationException) throw e
                    emit(null)
                }
                .filterIsInstance<IFolder>()
                .take(1)
                .flatMapLatest { folder ->
                    settingsRepository.folderDisplaySettings
                        .map { settings ->
                            SearchCondition(
                                "",
                                SearchCondition.Range.InFolder(folder.path),
                                SearchCondition.Period.None,
                                settings.currentSortType(
                                    folder.bookshelfId,
                                    folder.path,
                                ),
                                settings.showHiddenFiles,
                                request.downloadedOnly,
                            )
                        }
                        .distinctUntilChanged()
                        .flatMapLatest { searchCondition ->
                            fileRepository.pagingDataFlow(
                                request.pagingConfig,
                                bookshelf,
                                folder,
                            ) {
                                searchCondition
                            }
                        }
                }
        }
}
