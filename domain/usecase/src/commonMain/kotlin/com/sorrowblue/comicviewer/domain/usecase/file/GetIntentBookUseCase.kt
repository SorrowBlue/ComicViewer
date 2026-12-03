/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.file

import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.common.fold
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.repository.FileRepository
import com.sorrowblue.comicviewer.domain.repository.FileRepositoryQueryError
import com.sorrowblue.comicviewer.domain.usecase.OneShotUseCase
import com.sorrowblue.comicviewer.domain.usecase.runCatchingCancellable
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlin.coroutines.cancellation.CancellationException

/**
 * Resolves a [BookFile] and its total page count from an external intent URI or path.
 */
abstract class GetIntentBookUseCase : OneShotUseCase<String, BookFile, Unit>()

@Inject
@ContributesBinding(AppScope::class)
internal class GetIntentBookUseCaseImpl(private val fileRepository: FileRepository) :
    GetIntentBookUseCase() {

    override suspend fun run(request: String): Resource<BookFile, Unit> = runCatchingCancellable {
        fileRepository.resolveShareBook(request).fold(
            onSuccess = { bookFile -> Resource.Success(bookFile) },
            onError = { error ->
                if (error is FileRepositoryQueryError.SystemError &&
                    error.throwable is CancellationException
                ) {
                    throw error.throwable
                }
                Resource.Error(Unit)
            },
        )
    }.getOrElse {
        Resource.Error(Unit)
    }
}
