/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.file

import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.common.fold
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.repository.BookshelfRepository
import com.sorrowblue.comicviewer.domain.repository.FileRepository
import com.sorrowblue.comicviewer.domain.repository.FileRepositoryQueryError
import com.sorrowblue.comicviewer.domain.usecase.UseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import logcat.LogPriority
import logcat.asLog
import logcat.logcat

/**
 * Retrieves a [Book] from remote storage, resolves its page count, and updates the local database.
 */
abstract class GetBookUseCase : UseCase<GetBookUseCase.Request, Book, GetBookUseCase.Error>() {

    /**
     * Request parameters for [GetBookUseCase].
     *
     * @property bookshelfId The ID of the bookshelf containing the book.
     * @property path The path of the book.
     */
    data class Request(val bookshelfId: BookshelfId, val path: String)

    /**
     * Errors that can occur when retrieving a book.
     */
    sealed interface Error : Resource.AppError {
        /**
         * Indicates that the bookshelf or book was not found.
         */
        data object NotFound : Error

        /**
         * Indicates that a system or remote error occurred and was logged.
         */
        data object ReportedSystemError : Error
    }
}

@Inject
@ContributesBinding(AppScope::class)
internal class GetBookUseCaseImpl(
    private val bookshelfRepository: BookshelfRepository,
    private val fileRepository: FileRepository,
) : GetBookUseCase() {

    override fun run(request: Request): Flow<Resource<Book, Error>> =
        bookshelfRepository.flow(request.bookshelfId)
            .distinctUntilChanged()
            .map<Bookshelf?, Resource<Book, Error>> { bookshelf ->
                if (bookshelf != null) {
                    fileRepository.syncBook(bookshelf, request.path).fold(
                        onSuccess = { book -> Resource.Success(book) },
                        onError = { error ->
                            when (error) {
                                FileRepositoryQueryError.NotFound -> Resource.Error(Error.NotFound)

                                is FileRepositoryQueryError.SystemError -> {
                                    if (error.throwable is CancellationException) {
                                        throw error.throwable
                                    }
                                    logcat(LogPriority.ERROR) { error.throwable.asLog() }
                                    // TODO(SorrowBlue): Report Error
                                    Resource.Error(Error.ReportedSystemError)
                                }
                            }
                        },
                    )
                } else {
                    Resource.Error(Error.NotFound)
                }
            }.catch { e ->
                if (e is CancellationException) throw e
                logcat(LogPriority.ERROR) { e.asLog() }
                emit(Resource.Error(Error.ReportedSystemError))
            }
}
