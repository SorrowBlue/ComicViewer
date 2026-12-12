/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.cache.BookImageCacheTarget
import com.sorrowblue.comicviewer.domain.model.cache.ImageCache
import com.sorrowblue.comicviewer.domain.model.cache.ThumbnailImageCache
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.common.fold
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.repository.FileRepository
import com.sorrowblue.comicviewer.domain.repository.ImageCacheRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlin.coroutines.cancellation.CancellationException
import logcat.LogPriority
import logcat.asLog
import logcat.logcat

/**
 * Clears cached images for a specific bookshelf or other non-bookshelf caches.
 */
abstract class ClearImageCacheUseCase :
    OneShotUseCase<ClearImageCacheUseCase.Request, Unit, Unit>() {

    /**
     * Request parameters for [ClearImageCacheUseCase].
     */
    sealed interface Request

    /**
     * Request to clear a specific [imageCache] associated with a [bookshelfId].
     *
     * @property bookshelfId The ID of the bookshelf whose cache should be cleared.
     * @property imageCache The image cache metadata to clear.
     */
    data class BookshelfRequest(val bookshelfId: BookshelfId, val imageCache: ImageCache) : Request

    /**
     * Request to clear other image caches not tied to a specific bookshelf.
     */
    data object OtherRequest : Request

    /**
     * Request to clear cached thumbnail and page images for a single book.
     *
     * @property bookshelfId The ID of the bookshelf containing the book.
     * @property path The path of the book within the bookshelf.
     * @property totalPageCount Fallback total page count when the book is not stored in the database.
     */
    data class BookRequest(
        val bookshelfId: BookshelfId,
        val path: String,
        val totalPageCount: Int = 0,
    ) : Request

    /**
     * Request to clear cached thumbnail and page images for all books inside a folder.
     *
     * @property bookshelfId The ID of the bookshelf containing the folder.
     * @property path The path of the target folder within the bookshelf.
     * @property includeSubfolders Whether to recursively clear caches in nested subfolders.
     */
    data class FolderRequest(
        val bookshelfId: BookshelfId,
        val path: String,
        val includeSubfolders: Boolean,
    ) : Request
}

@Inject
@ContributesBinding(AppScope::class)
internal class ClearImageCacheUseCaseImpl(
    private val imageCacheRepository: ImageCacheRepository,
    private val fileRepository: FileRepository,
) : ClearImageCacheUseCase() {

    override suspend fun run(request: Request): Resource<Unit, Unit> = when (request) {
        is BookshelfRequest -> runCatchingCancellable {
            imageCacheRepository.clearImageCache(request.bookshelfId, request.imageCache).fold(
                onSuccess = {
                    if (request.imageCache is ThumbnailImageCache) {
                        fileRepository.clearCacheKey(request.bookshelfId)
                    }
                    Resource.Success(Unit)
                },
                onError = {
                    if (it.throwable is CancellationException) throw it.throwable
                    logcat(LogPriority.ERROR) { it.throwable.asLog() }
                    Resource.Error(Unit)
                },
            )
        }.getOrElse {
            logcat(LogPriority.ERROR) { it.asLog() }
            Resource.Error(Unit)
        }

        OtherRequest -> runCatchingCancellable {
            imageCacheRepository.clearImageCache()
        }.fold(
            onSuccess = { Resource.Success(Unit) },
            onFailure = {
                logcat(LogPriority.ERROR) { it.asLog() }
                Resource.Error(Unit)
            },
        )

        is BookRequest -> runCatchingCancellable {
            val book = fileRepository.findBy(request.bookshelfId, request.path) as? Book
            val target = BookImageCacheTarget(
                bookshelfId = request.bookshelfId,
                path = request.path,
                cacheKey = book?.cacheKey.orEmpty(),
                totalPageCount = maxOf(book?.totalPageCount ?: 0, request.totalPageCount),
            )
            imageCacheRepository.clearBookImageCache(request.bookshelfId, listOf(target)).fold(
                onSuccess = {
                    if (book != null) {
                        fileRepository.clearCacheKey(request.bookshelfId, request.path)
                    }
                    Resource.Success(Unit)
                },
                onError = {
                    if (it.throwable is CancellationException) throw it.throwable
                    logcat(LogPriority.ERROR) { it.throwable.asLog() }
                    Resource.Error(Unit)
                },
            )
        }.getOrElse {
            logcat(LogPriority.ERROR) { it.asLog() }
            Resource.Error(Unit)
        }

        is FolderRequest -> runCatchingCancellable {
            val books = fileRepository.findBooksInFolder(
                bookshelfId = request.bookshelfId,
                parent = request.path,
                includeSubfolders = request.includeSubfolders,
            )
            val targets = books.map { book ->
                BookImageCacheTarget(
                    bookshelfId = request.bookshelfId,
                    path = book.path,
                    cacheKey = book.cacheKey,
                    totalPageCount = book.totalPageCount,
                )
            }
            imageCacheRepository.clearBookImageCache(request.bookshelfId, targets).fold(
                onSuccess = {
                    fileRepository.clearCacheKeysInFolder(
                        bookshelfId = request.bookshelfId,
                        parent = request.path,
                        includeSubfolders = request.includeSubfolders,
                    )
                    Resource.Success(Unit)
                },
                onError = {
                    if (it.throwable is CancellationException) throw it.throwable
                    logcat(LogPriority.ERROR) { it.throwable.asLog() }
                    Resource.Error(Unit)
                },
            )
        }.getOrElse {
            logcat(LogPriority.ERROR) { it.asLog() }
            Resource.Error(Unit)
        }
    }
}
