/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.book

import com.sorrowblue.comicviewer.domain.model.book.BookPageSession
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.repository.BookPageRepository
import com.sorrowblue.comicviewer.domain.usecase.OneShotUseCase
import com.sorrowblue.comicviewer.domain.usecase.runCatchingCancellable
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject

/**
 * Use case that opens a [BookPageSession] for reading pages of a [Book].
 */
abstract class OpenBookPageSessionUseCase : OneShotUseCase<Book, BookPageSession, Unit>()

@Inject
@ContributesBinding(AppScope::class)
internal class OpenBookPageSessionUseCaseImpl(private val bookPageRepository: BookPageRepository) :
    OpenBookPageSessionUseCase() {

    override suspend fun run(request: Book): Resource<BookPageSession, Unit> =
        runCatchingCancellable {
            bookPageRepository.openSession(request)
        }.fold(
            onSuccess = { Resource.Success(it) },
            onFailure = { Resource.Error(Unit) },
        )
}
