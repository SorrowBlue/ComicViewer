/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.coil.fetcher.page

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.disk.DiskCache
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import com.sorrowblue.comicviewer.data.coil.cache.CoilDiskCache
import com.sorrowblue.comicviewer.data.coil.cache.pageDiskCache
import com.sorrowblue.comicviewer.data.coil.closeQuietly
import com.sorrowblue.comicviewer.data.coil.fetcher.BaseFetcher
import com.sorrowblue.comicviewer.data.coil.fetcher.CoilMetadata
import com.sorrowblue.comicviewer.data.coil.impl.BookPageReaderPool
import com.sorrowblue.comicviewer.data.coil.impl.BookPageReaderScope
import com.sorrowblue.comicviewer.domain.model.book.BookPageImage
import com.sorrowblue.comicviewer.domain.model.settings.folder.ImageFormat
import com.sorrowblue.comicviewer.domain.repository.SettingsRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ClassKey
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.io.Source
import logcat.asLog
import logcat.logcat

internal class BookPageImageFetcher(
    private val data: BookPageImage,
    options: Options,
    diskCacheLazy: Lazy<DiskCache>,
    private val bookPageReaderPool: BookPageReaderPool,
    private val settingsRepository: SettingsRepository,
    private val semaphore: Semaphore,
) : BaseFetcher<BookPageImageMetadata>(options, diskCacheLazy) {

    override val diskCacheKey: String
        get() = options.diskCacheKey
            ?: "id:${data.bookshelfId.value},path:${data.path},index:${data.pageIndex}"

    override suspend fun doFetch(): FetchResult {
        var snapshot = readFromDiskCache()
        return runCatching {
            val cached = fastPath(snapshot)
            if (cached != null) {
                cached
            } else {
                snapshot?.closeQuietly()
                snapshot = null
                semaphore.withPermit {
                    bookPageReaderPool.withPageReader(data) { readerScope ->
                        var innerSnapshot = readFromDiskCache()
                        runCatching {
                            val secondCheck = fastPath(innerSnapshot)
                            if (secondCheck != null) {
                                secondCheck
                            } else {
                                val viewerSettings = settingsRepository.viewerSettings.first()
                                val currentSnapshot = innerSnapshot
                                innerSnapshot = null
                                fetchAndCachePage(
                                    existingSnapshot = currentSnapshot,
                                    readerScope = readerScope,
                                    compressFormat = viewerSettings.imageFormat,
                                    quality = viewerSettings.imageQuality,
                                )
                            }
                        }.onFailure {
                            innerSnapshot?.closeQuietly()
                        }.getOrThrow()
                    }
                }
            }
        }.onFailure { throwable ->
            snapshot?.closeQuietly()
            if (throwable !is CancellationException) {
                logcat { throwable.asLog() }
            }
        }.getOrThrow()
    }

    private suspend fun fetchAndCachePage(
        existingSnapshot: DiskCache.Snapshot?,
        readerScope: BookPageReaderScope,
        compressFormat: ImageFormat,
        quality: Int,
    ): FetchResult {
        val writtenSnapshot = writeToDiskCache(
            snapshot = existingSnapshot,
            metaData = metadata(),
        ) { sink ->
            readerScope.writePage(
                pageIndex = data.pageIndex,
                compressFormat = compressFormat,
                quality = quality,
                sink = sink,
            )
        }
        return if (writtenSnapshot != null) {
            SourceFetchResult(
                source = writtenSnapshot.toImageSource(),
                mimeType = null,
                dataSource = DataSource.NETWORK,
            )
        } else {
            val fallbackSource = readerScope.readBufferedPage(
                pageIndex = data.pageIndex,
                compressFormat = compressFormat,
                quality = quality,
            )
            SourceFetchResult(
                source = fallbackSource.toImageSource(),
                mimeType = null,
                dataSource = DataSource.NETWORK,
            )
        }
    }

    override suspend fun metadata(): BookPageImageMetadata = BookPageImageMetadata(data)

    override fun readFrom(source: Source): BookPageImageMetadata =
        CoilMetadata.from<BookPageImageMetadata>(source)

    @ClassKey(BookPageImage::class)
    @ContributesIntoMap(AppScope::class, binding = binding<coil3.key.Keyer<*>>())
    class Keyer : coil3.key.Keyer<BookPageImage> {
        override fun key(data: BookPageImage, options: Options): String = data.cacheKey
    }

    @ClassKey(BookPageImage::class)
    @ContributesIntoMap(AppScope::class, binding = binding<Fetcher.Factory<*>>())
    class Factory(
        private val coilDiskCacheLazy: Lazy<CoilDiskCache>,
        private val bookPageReaderPool: BookPageReaderPool,
        private val settingsRepository: SettingsRepository,
    ) : Fetcher.Factory<BookPageImage> {
        private val semaphore = Semaphore(MAX_CONCURRENT_EXTRACTIONS)

        override fun create(
            data: BookPageImage,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = BookPageImageFetcher(
            data = data,
            options = options,
            diskCacheLazy = lazy {
                coilDiskCacheLazy.value.pageDiskCache(data.bookshelfId)
            },
            bookPageReaderPool = bookPageReaderPool,
            settingsRepository = settingsRepository,
            semaphore = semaphore,
        )
    }
}

private const val MAX_CONCURRENT_EXTRACTIONS = 6
