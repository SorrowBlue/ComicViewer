/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.bookshelf

import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfFolder
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.bookshelf.DeviceStorage
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.repository.bookshelf.BookshelfScanManager
import com.sorrowblue.comicviewer.domain.usecase.StubBookPageRepository
import com.sorrowblue.comicviewer.domain.usecase.StubBookshelfRepository
import com.sorrowblue.comicviewer.domain.usecase.StubDownloadFileStorage
import com.sorrowblue.comicviewer.domain.usecase.StubDownloadRepository
import com.sorrowblue.comicviewer.domain.usecase.StubStorageConnectionManager
import com.sorrowblue.comicviewer.domain.usecase.invoke
import com.sorrowblue.comicviewer.domain.usecase.storage.CloseIdleStorageConnectionsUseCaseImpl
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

@OptIn(InternalDataApi::class)
class BookshelfUseCasesTest {

    private val bookshelfId = BookshelfId(1)
    private val bookshelf = DeviceStorage(bookshelfId, "Shelf 1", 5, false)

    @Test
    fun flowBookshelfList_isCold_doesNotInvokeRepositoryBeforeCollection() = runTest {
        var repositoryCallCount = 0
        val useCase = FlowBookshelfListUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun allBookshelf(): Resource<Flow<List<Bookshelf>>, Resource.SystemError> {
                    repositoryCallCount++
                    return Resource.Success(flowOf(listOf(bookshelf)))
                }
            },
        )

        val flow = useCase()
        assertEquals(0, repositoryCallCount)

        assertEquals(Resource.Success(listOf<Bookshelf>(bookshelf)), flow.first())
        assertEquals(1, repositoryCallCount)
    }

    @Test
    fun flowBookshelfList_whenSuccess_emitsBookshelfList() = runTest {
        val useCase = FlowBookshelfListUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun allBookshelf(): Resource<Flow<List<Bookshelf>>, Resource.SystemError> =
                    Resource.Success(flowOf(listOf(bookshelf)))
            },
        )

        val result = useCase().first()

        assertEquals(Resource.Success(listOf<Bookshelf>(bookshelf)), result)
    }

    @Test
    fun flowBookshelfList_whenRepositoryReturnsError_emitsSystemError() = runTest {
        val useCase = FlowBookshelfListUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun allBookshelf(): Resource<Flow<List<Bookshelf>>, Resource.SystemError> =
                    Resource.Error(Resource.SystemError(RuntimeException("DB error")))
            },
        )

        val result = useCase().first()

        assertEquals(Resource.Error(FlowBookshelfListUseCase.Error.System), result)
    }

    @Test
    fun flowBookshelfList_whenRepositoryReturnsCancellationError_rethrowsCancellationException() =
        runTest {
            val useCase = FlowBookshelfListUseCaseImpl(
                bookshelfRepository = object : StubBookshelfRepository() {
                    override fun allBookshelf(): Resource<Flow<List<Bookshelf>>, Resource.SystemError> =
                        Resource.Error(Resource.SystemError(CancellationException("Cancelled")))
                },
            )

            assertFailsWith<CancellationException> {
                useCase().first()
            }
        }

    @Test
    fun flowBookshelfList_whenFlowThrowsException_emitsSystemError() = runTest {
        val useCase = FlowBookshelfListUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun allBookshelf(): Resource<Flow<List<Bookshelf>>, Resource.SystemError> =
                    Resource.Success(
                        flow {
                            throw IllegalStateException("Stream failure")
                        },
                    )
            },
        )

        val result = useCase().first()

        assertEquals(Resource.Error(FlowBookshelfListUseCase.Error.System), result)
    }

    @Test
    fun flowBookshelfList_whenCancelled_rethrowsCancellationException() = runTest {
        val useCase = FlowBookshelfListUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun allBookshelf(): Resource<Flow<List<Bookshelf>>, Resource.SystemError> =
                    Resource.Success(
                        flow {
                            throw CancellationException("Cancelled")
                        },
                    )
            },
        )

        assertFailsWith<CancellationException> {
            useCase().first()
        }
    }

    @Test
    fun updateDeletionFlag_whenDeletedTrue_updatesFlagAndDisconnectsBookshelf() = runTest {
        var updatedId: BookshelfId? = null
        var updatedFlag: Boolean? = null
        val connectionManager = StubStorageConnectionManager()
        val downloadStorage = StubDownloadFileStorage()
        val bookPageRepository = StubBookPageRepository()
        val deletedDownloadShelves = mutableListOf<BookshelfId>()

        val useCase = UpdateDeletionFlagUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> = flowOf(bookshelf)

                override suspend fun updateDeleted(bookshelfId: BookshelfId, isDeleted: Boolean) {
                    updatedId = bookshelfId
                    updatedFlag = isDeleted
                }
            },
            storageConnectionManager = connectionManager,
            downloadRepository = object : StubDownloadRepository() {
                override suspend fun deleteByBookshelf(bookshelfId: BookshelfId) {
                    deletedDownloadShelves.add(bookshelfId)
                }
            },
            downloadFileStorage = downloadStorage,
            bookPageRepository = bookPageRepository,
        )

        val result = useCase(UpdateDeletionFlagUseCase.Request(bookshelfId, true))

        assertEquals(Resource.Success(Unit), result)
        assertEquals(bookshelfId, updatedId)
        assertEquals(true, updatedFlag)
        assertEquals(listOf<Bookshelf>(bookshelf), connectionManager.disconnectedBookshelves)
        assertEquals(
            listOf<Pair<BookshelfId, String?>>(bookshelfId to null),
            bookPageRepository.closeReadersForCalls,
        )
        assertEquals(listOf(bookshelfId), downloadStorage.deletedBookshelfDirs)
        assertEquals(listOf(bookshelfId), deletedDownloadShelves)
    }

    @Test
    fun updateDeletionFlag_whenDeletedFalse_updatesFlagWithoutDisconnecting() = runTest {
        var updatedId: BookshelfId? = null
        var updatedFlag: Boolean? = null
        val connectionManager = StubStorageConnectionManager()

        val useCase = UpdateDeletionFlagUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override suspend fun updateDeleted(bookshelfId: BookshelfId, isDeleted: Boolean) {
                    updatedId = bookshelfId
                    updatedFlag = isDeleted
                }
            },
            storageConnectionManager = connectionManager,
            downloadRepository = StubDownloadRepository(),
            downloadFileStorage = StubDownloadFileStorage(),
            bookPageRepository = StubBookPageRepository(),
        )

        val result = useCase(UpdateDeletionFlagUseCase.Request(bookshelfId, false))

        assertEquals(Resource.Success(Unit), result)
        assertEquals(bookshelfId, updatedId)
        assertEquals(false, updatedFlag)
        assertTrue(connectionManager.disconnectedBookshelves.isEmpty())
    }

    @Test
    fun updateDeletionFlag_whenRepositoryThrowsException_returnsError() = runTest {
        val connectionManager = StubStorageConnectionManager()
        val useCase = UpdateDeletionFlagUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun flow(bookshelfId: BookshelfId): Flow<Bookshelf?> = flowOf(bookshelf)

                override suspend fun updateDeleted(
                    bookshelfId: BookshelfId,
                    isDeleted: Boolean,
                ): Unit = error("Update failed")
            },
            storageConnectionManager = connectionManager,
            downloadRepository = StubDownloadRepository(),
            downloadFileStorage = StubDownloadFileStorage(),
            bookPageRepository = StubBookPageRepository(),
        )

        val result = useCase(UpdateDeletionFlagUseCase.Request(bookshelfId, true))

        assertEquals(Resource.Error(Unit), result)
        assertTrue(connectionManager.disconnectedBookshelves.isEmpty())
    }

    @Test
    fun updateDeletionFlag_whenCancelled_rethrowsCancellationException() = runTest {
        val useCase = UpdateDeletionFlagUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override suspend fun updateDeleted(
                    bookshelfId: BookshelfId,
                    isDeleted: Boolean,
                ): Unit = throw CancellationException("Cancelled")
            },
            storageConnectionManager = StubStorageConnectionManager(),
            downloadRepository = StubDownloadRepository(),
            downloadFileStorage = StubDownloadFileStorage(),
            bookPageRepository = StubBookPageRepository(),
        )

        assertFailsWith<CancellationException> {
            useCase(UpdateDeletionFlagUseCase.Request(bookshelfId, false))
        }
    }

    @Test
    fun closeIdleStorageConnections_closesIdleReadersBeforeStorageConnections() = runTest {
        val events = mutableListOf<String>()
        val bookPageRepository = object : StubBookPageRepository() {
            override suspend fun closeIdleReaders() {
                super.closeIdleReaders()
                events += "closeIdleReaders"
            }
        }
        val connectionManager = object : StubStorageConnectionManager() {
            override suspend fun closeIdleConnections() {
                super.closeIdleConnections()
                events += "closeIdleConnections"
            }
        }
        val useCase = CloseIdleStorageConnectionsUseCaseImpl(
            bookPageRepository = bookPageRepository,
            storageConnectionManager = connectionManager,
        )

        val result = useCase()

        assertEquals(Resource.Success(Unit), result)
        assertEquals(1, bookPageRepository.closeIdleReadersCallCount)
        assertEquals(1, connectionManager.closeIdleCallCount)
        assertEquals(listOf("closeIdleReaders", "closeIdleConnections"), events)
    }

    @Test
    fun closeIdleStorageConnections_whenBookPageRepositoryThrows_returnsError() = runTest {
        val bookPageRepository = object : StubBookPageRepository() {
            override suspend fun closeIdleReaders() {
                error("Close idle readers failed")
            }
        }
        val connectionManager = StubStorageConnectionManager()
        val useCase = CloseIdleStorageConnectionsUseCaseImpl(
            bookPageRepository = bookPageRepository,
            storageConnectionManager = connectionManager,
        )

        val result = useCase()

        assertEquals(Resource.Error(Unit), result)
        assertEquals(0, connectionManager.closeIdleCallCount)
    }

    @Test
    fun closeIdleStorageConnections_whenBookPageRepositoryCancelled_rethrowsCancellation() =
        runTest {
            val bookPageRepository = object : StubBookPageRepository() {
                override suspend fun closeIdleReaders(): Unit =
                    throw CancellationException("Cancelled")
            }
            val connectionManager = StubStorageConnectionManager()
            val useCase = CloseIdleStorageConnectionsUseCaseImpl(
                bookPageRepository = bookPageRepository,
                storageConnectionManager = connectionManager,
            )

            assertFailsWith<CancellationException> {
                useCase()
            }
            assertEquals(0, connectionManager.closeIdleCallCount)
        }

    @Test
    fun closeIdleStorageConnections_whenManagerThrows_returnsError() = runTest {
        val connectionManager = object : StubStorageConnectionManager() {
            override suspend fun closeIdleConnections() {
                error("Close idle failed")
            }
        }
        val useCase = CloseIdleStorageConnectionsUseCaseImpl(
            bookPageRepository = StubBookPageRepository(),
            storageConnectionManager = connectionManager,
        )

        val result = useCase()

        assertEquals(Resource.Error(Unit), result)
    }

    @Test
    fun closeIdleStorageConnections_whenCancelled_rethrowsCancellationException() = runTest {
        val connectionManager = object : StubStorageConnectionManager() {
            override suspend fun closeIdleConnections(): Unit =
                throw CancellationException("Cancelled")
        }
        val useCase = CloseIdleStorageConnectionsUseCaseImpl(
            bookPageRepository = StubBookPageRepository(),
            storageConnectionManager = connectionManager,
        )

        assertFailsWith<CancellationException> {
            useCase()
        }
    }

    @Test
    fun manageBookshelfScan_delegatesAllOperationsToScanManager() = runTest {
        val scannedFileIds = mutableListOf<BookshelfId>()
        val scannedThumbnailIds = mutableListOf<BookshelfId>()

        val scanManager = object : BookshelfScanManager {
            override fun isScanningFile(bookshelfId: BookshelfId): Flow<Boolean> = flowOf(true)
            override fun isScanningThumbnail(bookshelfId: BookshelfId): Flow<Boolean> =
                flowOf(false)

            override fun scanFile(bookshelfId: BookshelfId) {
                scannedFileIds.add(bookshelfId)
            }

            override fun scanThumbnail(bookshelfId: BookshelfId) {
                scannedThumbnailIds.add(bookshelfId)
            }
        }

        val useCase = ManageBookshelfScanUseCaseImpl(scanManager)

        assertEquals(true, useCase.isScanningFile(bookshelfId).first())
        assertEquals(false, useCase.isScanningThumbnail(bookshelfId).first())

        useCase.scanFile(bookshelfId)
        useCase.scanThumbnail(bookshelfId)

        assertEquals(listOf(bookshelfId), scannedFileIds)
        assertEquals(listOf(bookshelfId), scannedThumbnailIds)
    }

    @Test
    fun pagingBookshelfFolder_delegatesToBookshelfRepository() = runTest {
        val expectedPagingData = PagingData.empty<BookshelfFolder>()
        var requestedConfig: PagingConfig? = null

        val useCase = PagingBookshelfFolderUseCaseImpl(
            bookshelfRepository = object : StubBookshelfRepository() {
                override fun pagingSource(
                    pagingConfig: PagingConfig,
                ): Flow<PagingData<BookshelfFolder>> {
                    requestedConfig = pagingConfig
                    return flowOf(expectedPagingData)
                }
            },
        )

        val pagingConfig = PagingConfig(pageSize = 20)
        val items = useCase(PagingBookshelfFolderUseCase.Request(pagingConfig)).toList()

        assertEquals(pagingConfig, requestedConfig)
        assertEquals(listOf(expectedPagingData), items)
    }
}
