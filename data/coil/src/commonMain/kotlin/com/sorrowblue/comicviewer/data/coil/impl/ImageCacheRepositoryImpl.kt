/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.coil.impl

import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import com.sorrowblue.comicviewer.data.coil.cache.CoilDiskCache
import com.sorrowblue.comicviewer.data.coil.cache.pageDiskCache
import com.sorrowblue.comicviewer.data.coil.cache.thumbnailDiskCache
import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.cache.BookImageCacheTarget
import com.sorrowblue.comicviewer.domain.model.cache.BookPageImageCache
import com.sorrowblue.comicviewer.domain.model.cache.BookshelfImageCacheInfo
import com.sorrowblue.comicviewer.domain.model.cache.ImageCache
import com.sorrowblue.comicviewer.domain.model.cache.OtherImageCache
import com.sorrowblue.comicviewer.domain.model.cache.ThumbnailImageCache
import com.sorrowblue.comicviewer.domain.model.common.IoDispatcher
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.repository.ImageCacheRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

@Inject
@ContributesBinding(AppScope::class)
internal class ImageCacheRepositoryImpl(
    private val context: PlatformContext,
    private val lazyCoilDiskCache: Lazy<CoilDiskCache>,
    private val imageCacheDiskCache: Lazy<DiskCache>,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ImageCacheRepository {
    override suspend fun deleteThumbnails(list: List<String>) {
        withContext(ioDispatcher) {
            val diskCache = imageCacheDiskCache.value
            if (list.isEmpty()) {
                diskCache.clear()
            } else {
                list.forEach {
                    diskCache.remove(it)
                }
            }
        }
    }

    override fun getBookshelfImageCacheInfo(
        bookshelf: Bookshelf,
    ): Resource<BookshelfImageCacheInfo, Resource.SystemError> = kotlin
        .runCatching {
            val thumbnailImageCache = lazyCoilDiskCache.value.thumbnailDiskCache(bookshelf.id).let {
                ThumbnailImageCache(it.size, it.maxSize)
            }
            val bookPageImageCache = lazyCoilDiskCache.value.pageDiskCache(bookshelf.id).let {
                BookPageImageCache(it.size, it.maxSize)
            }
            BookshelfImageCacheInfo(bookshelf, thumbnailImageCache, bookPageImageCache)
        }.fold(
            onSuccess = {
                Resource.Success(it)
            },
            onFailure = {
                Resource.Error(Resource.SystemError(it))
            },
        )

    override fun getOtherImageCache(): Resource<OtherImageCache, Resource.SystemError> = kotlin
        .runCatching {
            val diskCache = imageCacheDiskCache.value
            OtherImageCache(diskCache.size, diskCache.maxSize)
        }.fold(
            onSuccess = { Resource.Success(it) },
            onFailure = { Resource.Error(Resource.SystemError(it)) },
        )

    override suspend fun clearImageCache(
        bookshelfId: BookshelfId,
        imageCache: ImageCache,
    ): Resource<Unit, Resource.SystemError> = withContext(ioDispatcher) {
        kotlin
            .runCatching {
                val memoryCache = SingletonImageLoader.get(context).memoryCache
                when (imageCache) {
                    is BookPageImageCache -> {
                        lazyCoilDiskCache.value.pageDiskCache(bookshelfId).clear()
                        removeBookshelfPageMemoryCaches(bookshelfId, memoryCache)
                    }

                    is OtherImageCache -> {
                        imageCacheDiskCache.value.clear()
                        removeOtherMemoryCaches(memoryCache)
                    }

                    is ThumbnailImageCache -> {
                        lazyCoilDiskCache.value
                            .thumbnailDiskCache(bookshelfId)
                            .clear()
                        removeBookshelfThumbnailMemoryCaches(bookshelfId, memoryCache)
                    }
                }
            }.fold(
                onSuccess = { Resource.Success(Unit) },
                onFailure = {
                    if (it is CancellationException) throw it
                    Resource.Error(Resource.SystemError(it))
                },
            )
    }

    override suspend fun clearBookImageCache(
        bookshelfId: BookshelfId,
        targets: List<BookImageCacheTarget>,
    ): Resource<Unit, Resource.SystemError> = withContext(ioDispatcher) {
        kotlin
            .runCatching {
                if (targets.isNotEmpty()) {
                    val diskCache = lazyCoilDiskCache.value
                    clearBookImageCaches(
                        bookshelfId = bookshelfId,
                        targets = targets,
                        thumbnailDiskCache = diskCache.thumbnailDiskCache(bookshelfId),
                        pageDiskCache = diskCache.pageDiskCache(bookshelfId),
                        memoryCache = SingletonImageLoader.get(context).memoryCache,
                    )
                }
            }.fold(
                onSuccess = { Resource.Success(Unit) },
                onFailure = {
                    if (it is CancellationException) throw it
                    Resource.Error(Resource.SystemError(it))
                },
            )
    }

    override suspend fun clearImageCache() {
        withContext(ioDispatcher) {
            imageCacheDiskCache.value.clear()
            removeOtherMemoryCaches(SingletonImageLoader.get(context).memoryCache)
        }
    }
}

internal fun clearBookImageCaches(
    bookshelfId: BookshelfId,
    targets: List<BookImageCacheTarget>,
    thumbnailDiskCache: DiskCache,
    pageDiskCache: DiskCache,
    memoryCache: MemoryCache?,
) {
    if (targets.isEmpty()) return

    val thumbnailKeys = HashSet<String>(targets.size * 2)
    val targetPaths = HashSet<String>(targets.size)

    targets.forEach { target ->
        val defaultThumbKey = "book:${bookshelfId.value}:${target.path}"
        thumbnailDiskCache.remove(defaultThumbKey)
        thumbnailKeys.add(defaultThumbKey)

        if (target.cacheKey.isNotEmpty() && target.cacheKey != defaultThumbKey) {
            thumbnailDiskCache.remove(target.cacheKey)
            thumbnailKeys.add(target.cacheKey)
        }

        for (pageIndex in 0 until target.totalPageCount) {
            pageDiskCache.remove("id:${bookshelfId.value},path:${target.path},index:$pageIndex")
        }
        targetPaths.add(target.path)
    }

    if (memoryCache != null) {
        val folderPrefix = "folder:${bookshelfId.value}:"
        val pagePrefix = "id:${bookshelfId.value},path:"
        memoryCache.keys.toList().forEach { memoryKey ->
            val key = memoryKey.key
            val shouldRemove = key in thumbnailKeys ||
                key.startsWith(folderPrefix) ||
                key.startsWith("collection:") ||
                (
                    key.startsWith(pagePrefix) && run {
                        val afterPrefix = key.removePrefix(pagePrefix)
                        val sizeIndex = afterPrefix.lastIndexOf(",size:")
                        sizeIndex >= 0 && afterPrefix.substring(0, sizeIndex) in targetPaths
                    }
                    )
            if (shouldRemove) {
                memoryCache.remove(memoryKey)
            }
        }
    }
}

private fun removeBookshelfPageMemoryCaches(bookshelfId: BookshelfId, memoryCache: MemoryCache?) {
    if (memoryCache == null) return
    val pagePrefix = "id:${bookshelfId.value},path:"
    memoryCache.keys.toList().forEach { memoryKey ->
        if (memoryKey.key.startsWith(pagePrefix)) {
            memoryCache.remove(memoryKey)
        }
    }
}

private fun removeBookshelfThumbnailMemoryCaches(
    bookshelfId: BookshelfId,
    memoryCache: MemoryCache?,
) {
    if (memoryCache == null) return
    val bookPrefix = "book:${bookshelfId.value}:"
    val folderPrefix = "folder:${bookshelfId.value}:"
    memoryCache.keys.toList().forEach { memoryKey ->
        val key = memoryKey.key
        if (key.startsWith(bookPrefix) ||
            key.startsWith(folderPrefix) ||
            key.startsWith("collection:")
        ) {
            memoryCache.remove(memoryKey)
        }
    }
}

private fun removeOtherMemoryCaches(memoryCache: MemoryCache?) {
    if (memoryCache == null) return
    memoryCache.keys.toList().forEach { memoryKey ->
        val key = memoryKey.key
        if (!key.startsWith("book:") &&
            !key.startsWith("folder:") &&
            !key.startsWith("id:")
        ) {
            memoryCache.remove(memoryKey)
        }
    }
}
