/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.database.impl

import androidx.paging.ExperimentalPagingApi
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import androidx.room3.RoomRawQuery
import com.sorrowblue.comicviewer.data.database.FileModelRemoteMediator
import com.sorrowblue.comicviewer.data.database.dao.FileDao
import com.sorrowblue.comicviewer.data.database.dao.flowPrevNextFile
import com.sorrowblue.comicviewer.data.database.dao.pagingSourceFileSearch
import com.sorrowblue.comicviewer.data.database.entity.file.FileEntity
import com.sorrowblue.comicviewer.data.database.entity.file.QueryFileWithCountEntity
import com.sorrowblue.comicviewer.data.database.entity.file.UpdateFileEntityMinimum
import com.sorrowblue.comicviewer.data.database.entity.file.UpdateFileHistoryEntity
import com.sorrowblue.comicviewer.data.database.entity.file.UpdateFileInfoEntity
import com.sorrowblue.comicviewer.data.database.entity.file.UpdateFileTypeInfoEntity
import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.bookshelf.ShareContents
import com.sorrowblue.comicviewer.domain.model.common.IoDispatcher
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.common.fold
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.BookFolder
import com.sorrowblue.comicviewer.domain.model.file.BookThumbnail
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.file.FileAttribute
import com.sorrowblue.comicviewer.domain.model.file.Folder
import com.sorrowblue.comicviewer.domain.model.search.SearchCondition
import com.sorrowblue.comicviewer.domain.model.settings.folder.FolderThumbnailOrder
import com.sorrowblue.comicviewer.domain.model.settings.folder.SortType
import com.sorrowblue.comicviewer.domain.model.storage.RemoteException
import com.sorrowblue.comicviewer.domain.repository.DownloadRepository
import com.sorrowblue.comicviewer.domain.repository.FileRepository
import com.sorrowblue.comicviewer.domain.repository.FileRepositoryQueryError
import com.sorrowblue.comicviewer.domain.repository.SettingsRepository
import com.sorrowblue.comicviewer.domain.repository.download.LocalDownloadReader
import com.sorrowblue.comicviewer.domain.repository.storage.RemoteStorageClient
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import logcat.logcat

@ContributesBinding(AppScope::class)
internal class FileRepositoryImpl(
    private val dao: FileDao,
    private val factory: FileModelRemoteMediator.Factory,
    private val remoteStorageClientFactory: RemoteStorageClient.Factory,
    private val settingsRepository: SettingsRepository,
    private val downloadRepository: DownloadRepository,
    private val localDownloadReader: LocalDownloadReader,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : FileRepository {

    @OptIn(ExperimentalPagingApi::class)
    override fun pagingDataFlow(
        pagingConfig: PagingConfig,
        bookshelf: Bookshelf,
        file: File,
        searchCondition: () -> SearchCondition,
    ): Flow<PagingData<File>> {
        val condition = searchCondition()
        val remoteMediator = if (condition.downloadedOnly) {
            null
        } else {
            factory.create(bookshelf, file)
        }
        return Pager(pagingConfig, remoteMediator = remoteMediator) {
            dao.pagingSourceFileSearch(bookshelf.id, condition)
        }.flow.map { it.map(QueryFileWithCountEntity::toModel) }
    }

    @OptIn(ExperimentalPagingApi::class)
    override fun pagingSourceBookThumbnail(
        pagingConfig: PagingConfig,
        bookshelf: Bookshelf,
        file: File,
        searchCondition: () -> SearchCondition,
    ): Flow<PagingData<BookThumbnail>> {
        val remoteMediator = factory.create(bookshelf, file)
        return Pager(pagingConfig, remoteMediator = remoteMediator) {
            dao.pagingSourceFileSearch(bookshelf.id, searchCondition(), excludeFolder = true)
        }.flow.map { pagingData ->
            pagingData.map {
                BookThumbnail.from(it.toModel() as Book)
            }
        }
    }

    override suspend fun fileList(bookshelfId: BookshelfId, limit: Int, offset: Long): List<File> =
        withContext(dispatcher) {
            dao.fileList(bookshelfId.value, limit, offset).first().map {
                it.toModel()
            }
        }

    override suspend fun count(bookshelfId: BookshelfId): Long = withContext(dispatcher) {
        dao.count(bookshelfId.value).first()
    }

    override fun pagingDataFlow(
        pagingConfig: PagingConfig,
        bookshelfId: BookshelfId?,
        searchCondition: () -> SearchCondition,
    ): Flow<PagingData<File>> = Pager(pagingConfig) {
        dao.pagingSourceFileSearch(bookshelfId, searchCondition())
    }.flow.map { it.map(QueryFileWithCountEntity::toModel) }

    override suspend fun addUpdate(file: File) {
        withContext(dispatcher) {
            dao.upsert(FileEntity.fromModel(file))
        }
    }

    override suspend fun updateHistory(
        path: String,
        bookshelfId: BookshelfId,
        lastReadPage: Int,
        lastReading: Long,
    ) {
        withContext(dispatcher) {
            dao.updateHistory(UpdateFileHistoryEntity(path, bookshelfId, lastReadPage, lastReading))
        }
    }

    override suspend fun updateAdditionalInfo(
        path: String,
        bookshelfId: BookshelfId,
        cacheKey: String,
        totalPage: Int,
    ) {
        withContext(dispatcher) {
            dao.updateInfo(UpdateFileInfoEntity(path, bookshelfId, cacheKey, totalPage))
        }
    }

    override suspend fun updateFileType(file: File) {
        withContext(dispatcher) {
            val fileType = when (file) {
                is BookFile -> FileEntity.Type.FILE
                is BookFolder -> FileEntity.Type.IMAGE_FOLDER
                is Folder -> FileEntity.Type.FOLDER
            }
            val book = file as? Book
            dao.updateFileType(
                UpdateFileTypeInfoEntity(
                    path = file.path,
                    bookshelfId = file.bookshelfId,
                    fileType = fileType,
                    cacheKey = book?.cacheKey.orEmpty(),
                    totalPageCount = book?.totalPageCount ?: 0,
                ),
            )
        }
    }

    override suspend fun resetImageFolders() {
        withContext(dispatcher) {
            dao.resetImageFolders()
        }
    }

    override suspend fun syncBook(
        bookshelf: Bookshelf,
        path: String,
    ): Resource<Book, FileRepositoryQueryError> = withContext(dispatcher) {
        val completed = downloadRepository.findCompletedBySource(bookshelf.id, path)
        if (completed != null && localDownloadReader.exists(bookshelf.id, path)) {
            val localBook = dao.find(bookshelf.id.value, path)?.toModel() as? Book
            if (localBook != null) {
                val pageCount = runCatching {
                    localDownloadReader.pageCount(bookshelf.id, path, completed.isFolder)
                }.getOrDefault(localBook.totalPageCount)
                val updated = when (localBook) {
                    is BookFile -> localBook.copy(totalPageCount = pageCount)
                    is BookFolder -> localBook.copy(totalPageCount = pageCount)
                }
                return@withContext if (pageCount != localBook.totalPageCount) {
                    persistSyncedBook(updated)
                } else {
                    Resource.Success(updated)
                }
            }
        }
        val remoteStorageClient = remoteStorageClientFactory.create(bookshelf)
        val resolveImageFolder = settingsRepository.folderSettings.first().resolveImageFolder
        val remoteBook = when (
            val fetched = fetchRemoteBook(remoteStorageClient, path, resolveImageFolder)
        ) {
            is Resource.Success -> fetched.data
            is Resource.Error -> return@withContext fetched
        }
        val updatedBook = when (
            val resolved = resolveUpdatedBook(
                remoteStorageClient,
                remoteBook,
            )
        ) {
            is Resource.Success -> resolved.data
            is Resource.Error -> return@withContext resolved
        }
        persistSyncedBook(updatedBook)
    }

    override suspend fun resolveShareBook(
        uri: String,
    ): Resource<BookFile, FileRepositoryQueryError> = withContext(dispatcher) {
        runRemoteQuery {
            val remoteStorageClient = remoteStorageClientFactory.create(ShareContents)
            when (val file = remoteStorageClient.file(uri)) {
                is BookFile -> {
                    val totalPageCount = remoteStorageClient.pageCount(file)
                    Resource.Success(file.copy(totalPageCount = totalPageCount))
                }

                else -> Resource.Error(FileRepositoryQueryError.NotFound)
            }
        }
    }

    override suspend fun getAttribute(
        bookshelf: Bookshelf,
        path: String,
    ): Resource<FileAttribute, FileRepositoryQueryError> = withContext(dispatcher) {
        runRemoteQuery {
            val attribute = remoteStorageClientFactory.create(bookshelf).getAttribute(path)
            if (attribute != null) {
                Resource.Success(attribute)
            } else {
                Resource.Error(FileRepositoryQueryError.NotFound)
            }
        }
    }

    override suspend fun getFileSize(
        bookshelf: Bookshelf,
        path: String,
    ): Resource<Long, FileRepositoryQueryError> = withContext(dispatcher) {
        runRemoteQuery {
            Resource.Success(remoteStorageClientFactory.create(bookshelf).getFileSize(path))
        }
    }

    private suspend fun fetchRemoteBook(
        remoteStorageClient: RemoteStorageClient,
        path: String,
        resolveImageFolder: Boolean,
    ): Resource<Book, FileRepositoryQueryError> = runRemoteQuery {
        when (val remoteFile = remoteStorageClient.file(path, resolveImageFolder)) {
            is Book -> Resource.Success(remoteFile)

            is Folder -> {
                val _ = updateSimple(remoteFile)
                Resource.Error(FileRepositoryQueryError.NotFound)
            }
        }
    }

    private suspend fun resolveUpdatedBook(
        remoteStorageClient: RemoteStorageClient,
        remoteBook: Book,
    ): Resource<Book, FileRepositoryQueryError> = runRemoteQuery {
        val totalPageCount = remoteStorageClient.pageCount(remoteBook)
        if (remoteBook is BookFolder && totalPageCount == 0) {
            val _ = updateSimple(remoteBook.toFolder())
            Resource.Error(FileRepositoryQueryError.NotFound)
        } else {
            val updatedBook = when (remoteBook) {
                is BookFile -> remoteBook.copy(totalPageCount = totalPageCount)
                is BookFolder -> remoteBook.copy(totalPageCount = totalPageCount)
            }
            Resource.Success(updatedBook)
        }
    }

    private suspend fun persistSyncedBook(
        updatedBook: Book,
    ): Resource<Book, FileRepositoryQueryError> = updateSimple(updatedBook).fold(
        onSuccess = { persisted ->
            when (persisted) {
                is Book -> Resource.Success(persisted)
                is Folder -> Resource.Error(FileRepositoryQueryError.NotFound)
            }
        },
        onError = { error ->
            Resource.Error(error)
        },
    )

    private suspend fun <T> runRemoteQuery(
        block: suspend () -> Resource<T, FileRepositoryQueryError>,
    ): Resource<T, FileRepositoryQueryError> = runCatching {
        block()
    }.getOrElse { error ->
        if (error is CancellationException) throw error
        Resource.Error(
            when (error) {
                is RemoteException.NotFound -> FileRepositoryQueryError.NotFound
                else -> FileRepositoryQueryError.SystemError(error)
            },
        )
    }

    override suspend fun updateSimple(file: File): Resource<File, FileRepositoryQueryError> =
        withContext(
            dispatcher,
        ) {
            runCatching {
                dao.updateSimpleGet(UpdateFileEntityMinimum.fromModel(file))?.toModel()
            }.fold(
                onSuccess = {
                    if (it != null) {
                        Resource.Success(it)
                    } else {
                        Resource.Error(FileRepositoryQueryError.NotFound)
                    }
                },
                onFailure = {
                    if (it is CancellationException) throw it
                    Resource.Error(FileRepositoryQueryError.SystemError(it))
                },
            )
        }

    override fun pagingSource(
        bookshelfId: BookshelfId,
        pagingConfig: PagingConfig,
    ): Flow<PagingData<BookThumbnail>> = Pager(pagingConfig) {
        dao.pagingSourceFileOnBookshelf(bookshelfId.value)
    }.flow.map { pagingData ->
        pagingData.map { BookThumbnail.from(it.toModel() as Book) }
    }

    override suspend fun root(id: BookshelfId): Folder? = withContext(dispatcher) {
        dao.findRootFile(id.value)?.toModel() as? Folder
    }

    override suspend fun findBy(bookshelfId: BookshelfId, path: String): File? = withContext(
        dispatcher,
    ) {
        dao.find(bookshelfId.value, path)?.toModel()
    }

    override fun flow(bookshelfId: BookshelfId, path: String): Flow<File?> = dao
        .flow(
            bookshelfId.value,
            path,
        ).map {
            it?.toModel()
        }

    override fun nextFile(
        bookshelfId: BookshelfId,
        path: String,
        sortType: SortType,
    ): Flow<File?> = flowPrevNextFile(bookshelfId, path, true, sortType)
        .map { it.firstOrNull()?.toModel() }

    override fun nextFile(
        bookshelfId: BookshelfId,
        path: String,
        searchCondition: SearchCondition,
        sortType: SortType,
    ): Flow<File?> = dao.flowPrevNextFile(bookshelfId, path, searchCondition, true, sortType)
        .map { it.firstOrNull()?.toModel() }

    override fun prevFile(
        bookshelfId: BookshelfId,
        path: String,
        sortType: SortType,
    ): Flow<File?> = flowPrevNextFile(bookshelfId, path, false, sortType)
        .map { it.firstOrNull()?.toModel() }

    override fun prevFile(
        bookshelfId: BookshelfId,
        path: String,
        searchCondition: SearchCondition,
        sortType: SortType,
    ): Flow<File?> = dao.flowPrevNextFile(bookshelfId, path, searchCondition, false, sortType)
        .map { it.firstOrNull()?.toModel() }

    override suspend fun getCacheKeys(
        bookshelfId: BookshelfId,
        parent: String,
        limit: Int,
        folderThumbnailOrder: FolderThumbnailOrder,
    ): List<String> = withContext(dispatcher) {
        when (folderThumbnailOrder) {
            NAME -> dao.findCacheKeyOrderSortIndex(
                bookshelfId.value,
                "$parent%",
                limit,
            )

            MODIFIED -> dao.findCacheKeyOrderLastModified(
                bookshelfId.value,
                "$parent%",
                limit,
            )

            LAST_READ -> dao.findCacheKeysOrderLastRead(
                bookshelfId.value,
                "$parent%",
                limit,
            )
        }
    }

    override suspend fun removeCacheKey(diskCacheKey: String) = withContext(dispatcher) {
        dao.deleteCacheKeyBy(diskCacheKey)
    }

    override fun pagingHistoryBookSource(pagingConfig: PagingConfig): Flow<PagingData<Book>> =
        Pager(
            pagingConfig,
        ) {
            dao.pagingSourceHistory()
        }.flow
            .map { pagingData -> pagingData.map { it.toModel() as Book } }

    override fun lastHistory(): Flow<File?> = dao.lastHistory().map { it?.toModel() }

    override suspend fun clearCacheKey(bookshelfId: BookshelfId) {
        withContext(dispatcher) {
            dao.updateCacheKeyToEmpty(bookshelfId = bookshelfId.value)
        }
    }

    override suspend fun findBooksInFolder(
        bookshelfId: BookshelfId,
        parent: String,
        includeSubfolders: Boolean,
    ): List<Book> = withContext(dispatcher) {
        val entities = if (includeSubfolders) {
            dao.findBooksRecursively(bookshelfId = bookshelfId.value, parent = parent)
        } else {
            dao.findBooksByParent(bookshelfId = bookshelfId.value, parent = parent)
        }
        entities.mapNotNull { it.toModel() as? Book }
    }

    override suspend fun clearCacheKey(bookshelfId: BookshelfId, path: String) {
        withContext(dispatcher) {
            dao.updateCacheKeyToEmpty(bookshelfId = bookshelfId.value, path = path)
        }
    }

    override suspend fun clearCacheKeysInFolder(
        bookshelfId: BookshelfId,
        parent: String,
        includeSubfolders: Boolean,
    ) {
        withContext(dispatcher) {
            if (includeSubfolders) {
                dao.updateCacheKeysToEmptyRecursively(
                    bookshelfId = bookshelfId.value,
                    parent = parent,
                )
            } else {
                dao.updateCacheKeysToEmptyByParent(
                    bookshelfId = bookshelfId.value,
                    parent = parent,
                )
            }
        }
    }

    override suspend fun deleteAllHistory() {
        withContext(dispatcher) {
            dao.deleteAllHistory()
        }
    }

    override suspend fun syncFolderFiles(file: File, files: List<File>) {
        withContext(dispatcher) {
            dao.updateSame(
                entity = FileEntity.fromModel(file),
                entityList = files.map(FileEntity.Companion::fromModel),
                preserveImageFolder = false,
            )
        }
    }

    override suspend fun deleteAll(bookshelfId: BookshelfId) {
        withContext(dispatcher) {
            dao.deleteAll(bookshelfId.value)
        }
    }

    override suspend fun getCacheKeyList(bookshelfId: BookshelfId): List<String> = withContext(
        dispatcher,
    ) {
        dao.cacheKeyList(bookshelfId.value)
    }

    private fun flowPrevNextFile(
        bookshelfId: BookshelfId,
        path: String,
        isNext: Boolean,
        sortType: SortType,
    ): Flow<List<FileEntity>> {
        val column = when (sortType) {
            is Name -> "sort_index"
            is Date -> "last_modified"
            is Size -> "size"
        }

        val op =
            if ((isNext && sortType.isAsc) || (!isNext && !sortType.isAsc)) ">" else "<"
        val order =
            if ((isNext && sortType.isAsc) || (!isNext && !sortType.isAsc)) "ASC" else "DESC"
        logcat { "$path, isNext: $isNext, sortType.isAsc: ${sortType.isAsc}" }
        return dao.flowPrevNextFile(
            RoomRawQuery(
                """
                  SELECT
                  *
                  FROM
                  file
                  , (
                    SELECT
                      bookshelf_id c_bookshelf_id, parent c_parent, path c_path, sort_index c_sort_index, $column c_$column
                    FROM
                      file
                    WHERE
                      bookshelf_id = :bookshelfId AND path = :path
                  )
                WHERE
                  bookshelf_id = c_bookshelf_id
                  AND parent = c_parent
                  AND file_type != 'FOLDER'
                  AND path != c_path
                  AND (
                    $column $op c_$column
                    OR ($column = c_$column AND sort_index $op c_sort_index)
                    OR ($column = c_$column AND sort_index = c_sort_index AND path $op c_path)
                  )
                ORDER BY
                  $column $order, sort_index $order, path $order
                LIMIT 1
                ;
                """.trimIndent(),
                onBindStatement = {
                    it.bindLong(1, bookshelfId.value.toLong())
                    it.bindText(2, path)
                },
            ),
        )
    }
}
