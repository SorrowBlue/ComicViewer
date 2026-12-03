/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.database.impl

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import com.sorrowblue.comicviewer.data.database.dao.BookshelfDao
import com.sorrowblue.comicviewer.data.database.dao.FileDao
import com.sorrowblue.comicviewer.data.database.entity.bookshelf.BookshelfEntity
import com.sorrowblue.comicviewer.data.database.entity.file.FileEntity
import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfFolder
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.bookshelf.ShareContents
import com.sorrowblue.comicviewer.domain.model.common.IoDispatcher
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.file.BookFolder
import com.sorrowblue.comicviewer.domain.model.file.Folder
import com.sorrowblue.comicviewer.domain.model.file.IFolder
import com.sorrowblue.comicviewer.domain.repository.BookshelfRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@ContributesBinding(AppScope::class)
internal class BookshelfRepositoryImpl(
    private val dao: BookshelfDao,
    private val fileDao: FileDao,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : BookshelfRepository {
    override suspend fun updateDeleted(bookshelfId: BookshelfId, isDeleted: Boolean) {
        withContext(dispatcher) {
            dao.updateDeleted(bookshelfId.value, if (isDeleted) 1 else 0)
        }
    }

    override suspend fun upsertBookshelf(
        bookshelf: Bookshelf,
        rootFolder: IFolder,
    ): BookshelfRepository.UpsertResult? = withContext(dispatcher) {
        val entity = BookshelfEntity.fromModel(bookshelf)
        dao.database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val currentRoot = if (bookshelf.id.value != 0) {
                    fileDao.findRootFile(bookshelf.id.value)
                } else {
                    null
                }
                val isRootPathChanged = currentRoot != null && currentRoot.path != rootFolder.path
                val removedCacheKeys = if (isRootPathChanged) {
                    fileDao.cacheKeyList(bookshelf.id.value).filter(String::isNotEmpty)
                } else {
                    emptyList()
                }
                val savedBookshelf = persistBookshelfEntity(entity, bookshelf.id)
                    ?: return@immediateTransaction null
                if (isRootPathChanged) {
                    fileDao.deleteAll(savedBookshelf.id.value)
                }
                val rootModel = rootFolder.withRootContext(savedBookshelf.id)
                val _ = fileDao.upsert(FileEntity.fromModel(rootModel))
                BookshelfRepository.UpsertResult(
                    bookshelf = savedBookshelf,
                    removedCacheKeys = removedCacheKeys,
                )
            }
        }
    }

    private suspend fun persistBookshelfEntity(
        entity: BookshelfEntity,
        fallbackId: BookshelfId,
    ): Bookshelf? {
        val rowId = dao.upsert(entity)
        val persistedId = if (rowId == -1L) fallbackId.value else rowId.toInt()
        return dao.flow(persistedId).first()?.toModel(0)
    }

    private fun IFolder.withRootContext(bookshelfId: BookshelfId): IFolder = when (this) {
        is BookFolder -> copy(bookshelfId = bookshelfId, parent = "")
        is Folder -> copy(bookshelfId = bookshelfId, parent = "")
    }

    override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> = if (bookshelfId ==
        ShareContents.id
    ) {
        flowOf(ShareContents)
    } else {
        dao.flow(bookshelfId.value).map { it?.toModel(0) }.flowOn(dispatcher)
    }

    override fun pagingSource(pagingConfig: PagingConfig): Flow<PagingData<BookshelfFolder>> =
        Pager(
            pagingConfig,
        ) {
            dao.pagingSourceNoDeleted()
        }.flow
            .map { pagingData ->
                pagingData.map {
                    BookshelfFolder(
                        it.entity.toModel(it.fileCount),
                        it.fileEntity.toModel() as Folder,
                    )
                }
            }

    override fun allBookshelf(): Resource<Flow<List<Bookshelf>>, Resource.SystemError> = kotlin
        .runCatching {
            dao.allBookshelf().map { list -> list.map { it.toModel(0) } }.flowOn(dispatcher)
        }.fold(
            onSuccess = {
                Resource.Success(it)
            },
            onFailure = {
                if (it is CancellationException) throw it
                Resource.Error(Resource.SystemError(it))
            },
        )
}
