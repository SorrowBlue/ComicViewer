/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.database

import androidx.paging.LoadType
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import com.sorrowblue.comicviewer.data.database.dao.FileDao
import com.sorrowblue.comicviewer.data.database.entity.file.FileEntity
import com.sorrowblue.comicviewer.data.database.entity.file.QueryFileWithCountEntity
import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.model.common.IoDispatcher
import com.sorrowblue.comicviewer.domain.model.common.PagingException
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.file.SupportExtension
import com.sorrowblue.comicviewer.domain.model.storage.RemoteException
import com.sorrowblue.comicviewer.domain.repository.SettingsRepository
import com.sorrowblue.comicviewer.domain.repository.storage.RemoteStorageClient
import com.sorrowblue.comicviewer.domain.service.file.FileSortService
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import logcat.LogPriority
import logcat.logcat

@AssistedInject
internal class FileModelRemoteMediator(
    remoteStorageClientFactory: RemoteStorageClient.Factory,
    settingsRepository: SettingsRepository,
    @Assisted private val bookshelf: Bookshelf,
    @Assisted private val file: File,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
    private val dao: FileDao,
    private val fileSortService: FileSortService,
) : RemoteMediator<Int, QueryFileWithCountEntity>() {
    @AssistedFactory
    fun interface Factory {
        fun create(bookshelf: Bookshelf, file: File): FileModelRemoteMediator
    }

    private val folderSettings = settingsRepository.folderSettings
    private val remoteStorageClient = remoteStorageClientFactory.create(bookshelf)

    override suspend fun initialize() = InitializeAction.LAUNCH_INITIAL_REFRESH

    override suspend fun load(
        loadType: LoadType,
        state: PagingState<Int, QueryFileWithCountEntity>,
    ): MediatorResult {
        if (loadType != LoadType.REFRESH) {
            return MediatorResult.Success(endOfPaginationReached = true)
        }
        logcat { "load $loadType" }
        kotlin
            .runCatching {
                withContext(dispatcher) {
                    val settings = folderSettings.first()
                    val supportExtensions = settings.supportExtension.map(
                        SupportExtension::extension,
                    )
                    val files = fileSortService.sortedIndex(
                        remoteStorageClient.listFiles(file, false) {
                            fileSortService.filter(it, supportExtensions)
                        },
                    )
                    dao.updateSame(
                        entity = FileEntity.fromModel(file),
                        entityList = files.map(FileEntity.Companion::fromModel),
                        preserveImageFolder = settings.resolveImageFolder,
                    )
                }
            }.fold({
                return MediatorResult.Success(endOfPaginationReached = true)
            }, {
                if (it is CancellationException) throw it
                logcat(LogPriority.ERROR) { it.message.orEmpty() }
                val error = if (it is RemoteException) {
                    when (it) {
                        is RemoteException.InvalidAuth -> PagingException.InvalidAuth()
                        is RemoteException.InvalidServer -> PagingException.InvalidServer()
                        is RemoteException.NoNetwork -> PagingException.NoNetwork()
                        is RemoteException.NotFound -> PagingException.NotFound()
                        is RemoteException.Unknown -> PagingException.NotFound()
                    }
                } else {
                    it
                }
                return MediatorResult.Error(error)
            })
    }
}
