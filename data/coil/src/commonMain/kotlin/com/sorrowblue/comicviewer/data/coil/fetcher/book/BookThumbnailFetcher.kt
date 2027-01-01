/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.coil.fetcher.book

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.disk.DiskCache
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import com.sorrowblue.comicviewer.data.coil.cache.CoilDiskCache
import com.sorrowblue.comicviewer.data.coil.cache.thumbnailDiskCache
import com.sorrowblue.comicviewer.data.coil.closeQuietly
import com.sorrowblue.comicviewer.data.coil.fetcher.BaseFetcher
import com.sorrowblue.comicviewer.data.coil.fetcher.CoilMetadata
import com.sorrowblue.comicviewer.data.coil.resizeImage
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.BookFolder
import com.sorrowblue.comicviewer.domain.model.file.BookThumbnail
import com.sorrowblue.comicviewer.domain.repository.BookshelfRepository
import com.sorrowblue.comicviewer.domain.repository.DownloadRepository
import com.sorrowblue.comicviewer.domain.repository.FileRepository
import com.sorrowblue.comicviewer.domain.repository.SettingsRepository
import com.sorrowblue.comicviewer.domain.repository.download.LocalDownloadReader
import com.sorrowblue.comicviewer.domain.repository.file.BookFileReader
import com.sorrowblue.comicviewer.domain.repository.storage.RemoteStorageClient
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ClassKey
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.binding
import kotlinx.coroutines.flow.first
import kotlinx.io.Source

internal class BookThumbnailFetcher(
    private val data: BookThumbnail,
    options: Options,
    diskCache: Lazy<DiskCache>,
    private val remoteStorageClientFactory: RemoteStorageClient.Factory,
    private val bookshelfRepository: BookshelfRepository,
    private val fileRepository: FileRepository,
    private val settingsRepository: SettingsRepository,
    private val downloadRepository: DownloadRepository,
    private val localDownloadReader: LocalDownloadReader,
) : BaseFetcher<BookThumbnailMetadata>(options, diskCache) {

    override suspend fun doFetch(): FetchResult {
        ensureImageFolderEnabled()
        var snapshot = readFromDiskCache()
        runCatching {
            // Fast path: fetch the image from the disk cache without performing a network request.
            val cachedResult = fastPath(snapshot)
            if (cachedResult != null && data.totalPageCount > 0) {
                return cachedResult
            }

            val book = resolveBook()
            if (cachedResult != null && book.totalPageCount > 0) {
                if (book.cacheKey != diskCacheKey) {
                    fileRepository.updateAdditionalInfo(
                        data.path,
                        data.bookshelfId,
                        diskCacheKey,
                        book.totalPageCount,
                    )
                }
                return cachedResult
            }

            // Slow path: prefer local downloaded copy before hitting remote storage.
            var pageCount = 0
            var cacheKeyToUpdate: String? = null
            val fileReader = openReader(book)
            val fetchResult =
                fileReader.use { reader ->
                    pageCount = reader.pageCount()
                    if (pageCount == 0 && book is BookFolder) {
                        fileRepository.updateFileType(book.toFolder())
                    }
                    check(pageCount != 0) {
                        "Only 0 pages"
                    }
                    if (cachedResult != null) {
                        cacheKeyToUpdate = diskCacheKey
                        return@use cachedResult
                    }
                    val displaySettings = settingsRepository.folderDisplaySettings.first()
                    if (displaySettings.isSavedThumbnail) {
                        val quality = displaySettings.thumbnailQuality
                        val compressFormat = displaySettings.imageFormat
                        // 応答をディスク キャッシュに書き込み、新しいスナップショットを開きます。
                        snapshot =
                            writeToDiskCache(snapshot = snapshot, metaData = metadata()) { sink ->
                                reader.source(0).use { inputSource ->
                                    resizeImage(inputSource, sink, compressFormat, quality)
                                }
                            }

                        snapshot?.let {
                            cacheKeyToUpdate = diskCacheKey
                            return@use SourceFetchResult(
                                source = it.toImageSource(),
                                mimeType = "image/*",
                                dataSource = DataSource.DISK,
                            )
                        }
                    } else {
                        snapshot?.closeQuietly()
                    }

                    // 新しいスナップショットの読み取りに失敗した場合、またはサムネイル保存が無効な場合は応答本文を読み取ります。
                    val source = reader.source(0)
                    cacheKeyToUpdate = book.cacheKey
                    return@use SourceFetchResult(
                        source = source.toImageSource(),
                        mimeType = null,
                        dataSource = DataSource.NETWORK,
                    )
                }
            val targetCacheKey = cacheKeyToUpdate
            if (targetCacheKey != null &&
                (book.cacheKey != targetCacheKey || book.totalPageCount != pageCount)
            ) {
                fileRepository.updateAdditionalInfo(
                    data.path,
                    data.bookshelfId,
                    targetCacheKey,
                    pageCount,
                )
            }
            return fetchResult
        }.onFailure {
            snapshot?.closeQuietly()
        }.getOrThrow()
    }

    private suspend fun openReader(book: Book): BookFileReader {
        val completed = downloadRepository.findCompletedBySource(data.bookshelfId, data.path)
        if (completed != null && localDownloadReader.exists(data.bookshelfId, data.path)) {
            return localDownloadReader.fileReader(
                data.bookshelfId,
                data.path,
                completed.isFolder,
            )
        }
        val bookshelf = checkNotNull(bookshelfRepository.flow(data.bookshelfId).first()) {
            "Bookshelf not found. id: ${data.bookshelfId}"
        }
        val storageClient = remoteStorageClientFactory.create(bookshelf)
        check(storageClient.exists(data.path)) {
            "File not found. id: ${data.bookshelfId}, path: ${data.path}"
        }
        return storageClient.fileReader(book)
    }

    private suspend fun ensureImageFolderEnabled() {
        if (data.isFolder && !settingsRepository.folderSettings.first().resolveImageFolder) {
            (fileRepository.findBy(data.bookshelfId, data.path) as? BookFolder)?.let {
                fileRepository.updateFileType(it.toFolder())
            }
            error(
                "Image folder resolution is disabled. id: ${data.bookshelfId}, path: ${data.path}",
            )
        }
    }

    private suspend fun resolveBook(): Book {
        val file = fileRepository.findBy(data.bookshelfId, data.path)
        if (file is BookFolder && !settingsRepository.folderSettings.first().resolveImageFolder) {
            fileRepository.updateFileType(file.toFolder())
            error(
                "Image folder resolution is disabled. id: ${data.bookshelfId}, path: ${data.path}",
            )
        }
        return checkNotNull(file as? Book) {
            "Book not found. id: ${data.bookshelfId}, path: ${data.path}"
        }
    }

    override val diskCacheKey
        get() = options.diskCacheKey ?: "book:${data.bookshelfId.value}:${data.path}"

    override suspend fun metadata() = BookThumbnailMetadata(data)

    override fun readFrom(source: Source): BookThumbnailMetadata = CoilMetadata.from(source)

    @ClassKey(BookThumbnail::class)
    @ContributesIntoMap(AppScope::class, binding = binding<coil3.key.Keyer<*>>())
    class Keyer : coil3.key.Keyer<BookThumbnail> {
        override fun key(data: BookThumbnail, options: Options) =
            "book:${data.bookshelfId.value}:${data.path}"
    }

    @ClassKey(BookThumbnail::class)
    @ContributesIntoMap(AppScope::class, binding = binding<Fetcher.Factory<*>>())
    class Factory(
        private val coilDiskCacheLazy: Lazy<CoilDiskCache>,
        private val remoteStorageClientFactory: RemoteStorageClient.Factory,
        private val bookshelfRepository: BookshelfRepository,
        private val fileRepository: FileRepository,
        private val settingsRepository: SettingsRepository,
        private val downloadRepository: DownloadRepository,
        private val localDownloadReader: LocalDownloadReader,
    ) : Fetcher.Factory<BookThumbnail> {
        override fun create(
            data: BookThumbnail,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = BookThumbnailFetcher(
            data = data,
            options = options,
            diskCache = lazy {
                coilDiskCacheLazy.value.thumbnailDiskCache(data.bookshelfId)
            },
            remoteStorageClientFactory = remoteStorageClientFactory,
            bookshelfRepository = bookshelfRepository,
            fileRepository = fileRepository,
            settingsRepository = settingsRepository,
            downloadRepository = downloadRepository,
            localDownloadReader = localDownloadReader,
        )
    }
}
