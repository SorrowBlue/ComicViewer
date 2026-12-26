/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.coil.fetcher.page

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import com.sorrowblue.comicviewer.data.coil.fetcher.ImageSource
import com.sorrowblue.comicviewer.data.coil.impl.BookPageReaderPool
import com.sorrowblue.comicviewer.domain.model.book.BookPageImage
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ClassKey
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import logcat.asLog
import logcat.logcat

internal class BookPageImageFetcher(
    private val data: BookPageImage,
    private val bookPageReaderPool: BookPageReaderPool,
    private val semaphore: Semaphore,
) : Fetcher {

    override suspend fun fetch(): FetchResult = runCatching {
        semaphore.withPermit {
            bookPageReaderPool.withPageReader(data) { readerScope ->
                val page = readerScope.readPage(data.pageIndex)
                SourceFetchResult(
                    source = ImageSource(source = page.source),
                    mimeType = null,
                    dataSource = if (page.fromMemoryCache) {
                        DataSource.MEMORY
                    } else {
                        DataSource.NETWORK
                    },
                )
            }
        }
    }.onFailure { throwable ->
        if (throwable !is CancellationException) {
            logcat { throwable.asLog() }
        }
    }.getOrThrow()

    @ClassKey(BookPageImage::class)
    @ContributesIntoMap(AppScope::class, binding = binding<coil3.key.Keyer<*>>())
    class Keyer : coil3.key.Keyer<BookPageImage> {
        override fun key(data: BookPageImage, options: Options): String = data.cacheKey
    }

    @ClassKey(BookPageImage::class)
    @ContributesIntoMap(AppScope::class, binding = binding<Fetcher.Factory<*>>())
    class Factory(private val bookPageReaderPool: BookPageReaderPool) :
        Fetcher.Factory<BookPageImage> {
        private val semaphore = Semaphore(MAX_CONCURRENT_EXTRACTIONS)

        override fun create(
            data: BookPageImage,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = BookPageImageFetcher(
            data = data,
            bookPageReaderPool = bookPageReaderPool,
            semaphore = semaphore,
        )
    }
}

private const val MAX_CONCURRENT_EXTRACTIONS = 6
