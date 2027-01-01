/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.folder

import androidx.paging.PagingData
import com.sorrowblue.comicviewer.domain.model.bookshelf.Bookshelf
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.bookshelf.SmbServer
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.common.Resource
import com.sorrowblue.comicviewer.domain.model.download.DownloadStatus
import com.sorrowblue.comicviewer.domain.model.download.DownloadTask
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.file.Folder
import com.sorrowblue.comicviewer.domain.model.settings.folder.FolderDisplaySettings
import com.sorrowblue.comicviewer.domain.model.settings.folder.FolderScopeOnly
import com.sorrowblue.comicviewer.domain.model.settings.folder.FolderSortScope
import com.sorrowblue.comicviewer.domain.model.settings.folder.SortType
import com.sorrowblue.comicviewer.domain.model.settings.folder.isSameFolderPath
import com.sorrowblue.comicviewer.domain.model.settings.folder.isSubfolderPath
import com.sorrowblue.comicviewer.domain.usecase.ClearImageCacheUseCase
import com.sorrowblue.comicviewer.domain.usecase.bookshelf.FlowBookshelfUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.CancelDownloadUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.ClearAllDownloadsUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.DeleteCompletedDownloadsUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.DeleteDownloadedBookUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.EnqueueDownloadUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.GetDownloadUsageUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.ObserveDownloadTasksUseCase
import com.sorrowblue.comicviewer.domain.usecase.download.RetryDownloadUseCase
import com.sorrowblue.comicviewer.domain.usecase.file.GetFileUseCase
import com.sorrowblue.comicviewer.domain.usecase.file.PagingFileUseCase
import com.sorrowblue.comicviewer.domain.usecase.settings.ManageFolderDisplaySettingsUseCase
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class, InternalDataApi::class)
class FolderViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val bookshelfId = BookshelfId(1)
    private val folderPath = "/manga"
    private val subfolderPath = "/manga/sub"

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun uiStateReflectsCurrentSortScopeAndSortTypeAcrossAllScopes() = runTest(testDispatcher) {
        val fakeSettingsUseCase = FakeManageFolderDisplaySettingsUseCase(
            FolderDisplaySettings(sortType = SortType.Name(true)),
        )
        val viewModel = createViewModel(
            path = folderPath,
            settingsUseCase = fakeSettingsUseCase,
        )

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        advanceUntilIdle()

        assertEquals(
            FolderSortScope.Global,
            viewModel.uiState.value.folderAppBarUiState.sortScope,
        )
        assertEquals(SortType.Name(true), viewModel.uiState.value.folderAppBarUiState.sortType)

        viewModel.onSortScopeClick(FolderSortScope.FolderOnly)
        viewModel.onSortClick(SortType.Date(false))
        advanceUntilIdle()

        assertEquals(
            FolderSortScope.FolderOnly,
            viewModel.uiState.value.folderAppBarUiState.sortScope,
        )
        assertEquals(SortType.Date(false), viewModel.uiState.value.folderAppBarUiState.sortType)

        viewModel.onSortScopeClick(FolderSortScope.Subfolders)
        advanceUntilIdle()

        assertEquals(
            FolderSortScope.Subfolders,
            viewModel.uiState.value.folderAppBarUiState.sortScope,
        )
        assertEquals(SortType.Date(false), viewModel.uiState.value.folderAppBarUiState.sortType)
    }

    @Test
    fun onSortClickEmitsReloadOnlyWhenEffectiveSortTypeChanges() = runTest(testDispatcher) {
        val fakeSettingsUseCase = FakeManageFolderDisplaySettingsUseCase(
            FolderDisplaySettings(sortType = SortType.Name(true)),
        )
        val viewModel = createViewModel(
            path = folderPath,
            settingsUseCase = fakeSettingsUseCase,
        )
        val emittedEvents = mutableListOf<FolderScreenUiEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { emittedEvents.add(it) }
        }
        advanceUntilIdle()

        viewModel.onSortClick(SortType.Name(true))
        advanceUntilIdle()
        assertTrue(emittedEvents.isEmpty())

        viewModel.onSortClick(SortType.Size(false))
        advanceUntilIdle()
        assertEquals(listOf<FolderScreenUiEvent>(FolderScreenUiEvent.Reload), emittedEvents)
    }

    @Test
    fun onSortScopeClickEmitsReloadWhenScopeSwitchChangesEffectiveSortType() =
        runTest(testDispatcher) {
            val fakeSettingsUseCase = FakeManageFolderDisplaySettingsUseCase(
                FolderDisplaySettings(
                    sortType = SortType.Name(true),
                    folderScopeOnlyList = listOf(
                        FolderScopeOnly(
                            bookshelfId = bookshelfId,
                            path = folderPath,
                            sortType = SortType.Date(false),
                            includeSubfolders = false,
                        ),
                    ),
                ),
            )
            val viewModel = createViewModel(
                path = folderPath,
                settingsUseCase = fakeSettingsUseCase,
            )
            val emittedEvents = mutableListOf<FolderScreenUiEvent>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.events.collect { emittedEvents.add(it) }
            }
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.uiState.collect {}
            }
            advanceUntilIdle()

            assertEquals(SortType.Date(false), viewModel.uiState.value.folderAppBarUiState.sortType)

            viewModel.onSortScopeClick(FolderSortScope.Global)
            advanceUntilIdle()

            assertEquals(listOf<FolderScreenUiEvent>(FolderScreenUiEvent.Reload), emittedEvents)
            assertEquals(
                FolderSortScope.Global,
                viewModel.uiState.value.folderAppBarUiState.sortScope,
            )
            assertEquals(
                SortType.Name(true),
                viewModel.uiState.value.folderAppBarUiState.sortType,
            )
        }

    @Test
    fun subfolderViewModelInheritsSubfoldersAndCanOptIntoGlobalOrOverride() =
        runTest(testDispatcher) {
            val fakeSettingsUseCase = FakeManageFolderDisplaySettingsUseCase(
                FolderDisplaySettings(
                    sortType = SortType.Name(true),
                    folderScopeOnlyList = listOf(
                        FolderScopeOnly(
                            bookshelfId = bookshelfId,
                            path = folderPath,
                            sortType = SortType.Date(false),
                            includeSubfolders = true,
                        ),
                    ),
                ),
            )
            val subViewModel = createViewModel(
                path = subfolderPath,
                settingsUseCase = fakeSettingsUseCase,
            )
            val emittedEvents = mutableListOf<FolderScreenUiEvent>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                subViewModel.events.collect { emittedEvents.add(it) }
            }
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                subViewModel.uiState.collect {}
            }
            advanceUntilIdle()

            assertEquals(
                FolderSortScope.Subfolders,
                subViewModel.uiState.value.folderAppBarUiState.sortScope,
            )
            assertEquals(
                SortType.Date(false),
                subViewModel.uiState.value.folderAppBarUiState.sortType,
            )

            subViewModel.onSortScopeClick(FolderSortScope.Global)
            advanceUntilIdle()

            assertEquals(
                FolderSortScope.Global,
                subViewModel.uiState.value.folderAppBarUiState.sortScope,
            )
            assertEquals(
                SortType.Name(true),
                subViewModel.uiState.value.folderAppBarUiState.sortType,
            )
            assertEquals(1, emittedEvents.size)
        }

    @Test
    fun onHiddenFilesChangeEmitsReloadOnlyWhenChanged() = runTest(testDispatcher) {
        val fakeSettingsUseCase = FakeManageFolderDisplaySettingsUseCase(
            FolderDisplaySettings(showHiddenFiles = false),
        )
        val viewModel = createViewModel(
            path = folderPath,
            settingsUseCase = fakeSettingsUseCase,
        )
        val emittedEvents = mutableListOf<FolderScreenUiEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { emittedEvents.add(it) }
        }
        advanceUntilIdle()

        viewModel.onHiddenFilesChange(false)
        advanceUntilIdle()
        assertTrue(emittedEvents.isEmpty())

        viewModel.onHiddenFilesChange(true)
        advanceUntilIdle()
        assertEquals(listOf<FolderScreenUiEvent>(FolderScreenUiEvent.Reload), emittedEvents)
    }

    @Test
    fun onClearImageCacheConfirmEmitsResultWithExpectedRequest() = runTest(testDispatcher) {
        val capturedRequests = mutableListOf<ClearImageCacheUseCase.Request>()
        var nextResult: Resource<Unit, Unit> = Resource.Success(Unit)
        val fakeClearUseCase = object : ClearImageCacheUseCase() {
            override suspend fun run(request: Request): Resource<Unit, Unit> {
                capturedRequests.add(request)
                return nextResult
            }
        }
        val viewModel = createViewModel(
            path = folderPath,
            settingsUseCase = FakeManageFolderDisplaySettingsUseCase(),
            clearImageCacheUseCase = fakeClearUseCase,
        )
        val emittedEvents = mutableListOf<FolderScreenUiEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { emittedEvents.add(it) }
        }
        advanceUntilIdle()

        viewModel.onClearImageCacheConfirm(includeSubfolders = false)
        advanceUntilIdle()

        nextResult = Resource.Error(Unit)
        viewModel.onClearImageCacheConfirm(includeSubfolders = true)
        advanceUntilIdle()

        assertEquals(
            listOf<ClearImageCacheUseCase.Request>(
                ClearImageCacheUseCase.FolderRequest(bookshelfId, folderPath, false),
                ClearImageCacheUseCase.FolderRequest(bookshelfId, folderPath, true),
            ),
            capturedRequests,
        )
        assertEquals(
            listOf<FolderScreenUiEvent>(
                FolderScreenUiEvent.ClearImageCacheResult(true),
                FolderScreenUiEvent.ClearImageCacheResult(false),
            ),
            emittedEvents,
        )
    }

    @Test
    fun uiStateTracksDownloadedPathsActiveCountAndFilterToggle() = runTest(testDispatcher) {
        val completedTask = DownloadTask(
            bookshelfId = bookshelfId,
            filePath = "/manga/sub/vol1.cbz",
            fileName = "vol1.cbz",
            parentPath = "/manga/sub/",
            isFolder = false,
            status = DownloadStatus.COMPLETED,
        )
        val activeTask = DownloadTask(
            bookshelfId = bookshelfId,
            filePath = "/manga/sub/vol2.cbz",
            fileName = "vol2.cbz",
            parentPath = "/manga/sub",
            isFolder = false,
            status = DownloadStatus.DOWNLOADING,
        )
        val smbViewModel = createViewModel(
            path = folderPath,
            settingsUseCase = FakeManageFolderDisplaySettingsUseCase(),
            bookshelf = SmbServer(
                id = bookshelfId,
                displayName = "NAS",
                host = "192.168.1.10",
                port = 445,
                auth = SmbServer.Auth.Guest,
                fileCount = 0,
                isDeleted = false,
            ),
            tasks = listOf(completedTask, activeTask),
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            smbViewModel.uiState.collect {}
        }
        advanceUntilIdle()

        assertTrue(smbViewModel.uiState.value.folderAppBarUiState.canDownloadFolder)
        assertFalse(smbViewModel.uiState.value.folderAppBarUiState.downloadedOnly)
        assertEquals(1, smbViewModel.uiState.value.folderAppBarUiState.activeDownloadCount)
        assertEquals(
            setOf("/manga/sub/vol1.cbz", "/manga/sub", "/manga/sub/", "/manga", "/manga/"),
            smbViewModel.uiState.value.folderListUiState.downloadedPaths,
        )

        smbViewModel.onDownloadedOnlyToggle()
        advanceUntilIdle()
        assertTrue(smbViewModel.uiState.value.folderAppBarUiState.downloadedOnly)
    }

    @Test
    fun onDownloadFolderConfirmEmitsEnqueuedAndFailedEvents() = runTest(testDispatcher) {
        val capturedRequests = mutableListOf<EnqueueDownloadUseCase.Request>()
        var nextResult: Resource<Int, EnqueueDownloadUseCase.Error> = Resource.Success(3)
        val fakeEnqueueUseCase = object : EnqueueDownloadUseCase() {
            override suspend fun run(request: Request): Resource<Int, Error> {
                capturedRequests.add(request)
                return nextResult
            }
        }
        val viewModel = createViewModel(
            path = folderPath,
            settingsUseCase = FakeManageFolderDisplaySettingsUseCase(),
            enqueueDownloadUseCase = fakeEnqueueUseCase,
        )
        val emittedEvents = mutableListOf<FolderScreenUiEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { emittedEvents.add(it) }
        }
        advanceUntilIdle()

        viewModel.onDownloadFolderConfirm(includeSubfolders = false)
        advanceUntilIdle()

        nextResult = Resource.Error(EnqueueDownloadUseCase.Error.System)
        viewModel.onDownloadFolderConfirm(includeSubfolders = true)
        advanceUntilIdle()

        assertEquals(
            listOf<EnqueueDownloadUseCase.Request>(
                EnqueueDownloadUseCase.FolderRequest(bookshelfId, folderPath, false),
                EnqueueDownloadUseCase.FolderRequest(bookshelfId, folderPath, true),
            ),
            capturedRequests,
        )
        assertEquals(
            listOf<FolderScreenUiEvent>(
                FolderScreenUiEvent.DownloadEnqueued(3),
                FolderScreenUiEvent.DownloadFailed,
            ),
            emittedEvents,
        )
    }

    private fun TestScope.createViewModel(
        path: String,
        settingsUseCase: ManageFolderDisplaySettingsUseCase,
        bookshelf: Bookshelf? = null,
        tasks: List<DownloadTask> = emptyList(),
        clearImageCacheUseCase: ClearImageCacheUseCase = object : ClearImageCacheUseCase() {
            override suspend fun run(request: Request): Resource<Unit, Unit> =
                Resource.Success(Unit)
        },
        enqueueDownloadUseCase: EnqueueDownloadUseCase = object : EnqueueDownloadUseCase() {
            override suspend fun run(request: Request): Resource<Int, Error> = Resource.Success(0)
        },
    ): FolderViewModel {
        val fakePagingFileUseCase = PagingFileUseCase { flowOf(PagingData.empty()) }
        val fakeGetFileUseCase = object : GetFileUseCase() {
            override fun run(request: Request): Flow<Resource<File, Error>> = flowOf(
                Resource.Success(
                    Folder(
                        bookshelfId = request.bookshelfId,
                        name = request.path.substringAfterLast('/'),
                        parent = request.path.substringBeforeLast('/'),
                        path = request.path,
                        size = 0,
                        lastModifier = 0,
                        isHidden = false,
                    ),
                ),
            )
        }
        val fakeFlowBookshelfUseCase = object : FlowBookshelfUseCase() {
            override fun run(request: BookshelfId): Flow<Resource<Bookshelf?, Error>> =
                flowOf(Resource.Success(bookshelf))
        }
        val fakeObserveTasks = object : ObserveDownloadTasksUseCase {
            override fun invoke(): Flow<List<DownloadTask>> = flowOf(tasks)
        }
        return FolderViewModel(
            bookshelfId = bookshelfId,
            path = path,
            restorePath = null,
            showSearch = false,
            pagingFileUseCase = fakePagingFileUseCase,
            getFileUseCase = fakeGetFileUseCase,
            flowBookshelfUseCase = fakeFlowBookshelfUseCase,
            observeDownloadTasksUseCase = fakeObserveTasks,
            folderDisplaySettingsUseCase = settingsUseCase,
            clearImageCacheUseCase = clearImageCacheUseCase,
            enqueueDownloadUseCase = enqueueDownloadUseCase,
            getDownloadUsageUseCase = object : GetDownloadUsageUseCase() {
                override suspend fun run(request: Unit): Resource<Long, Unit> = Resource.Success(0L)
            },
            cancelDownloadUseCase = object : CancelDownloadUseCase() {
                override suspend fun run(request: Request): Resource<Unit, Unit> =
                    Resource.Success(Unit)
            },
            retryDownloadUseCase = object : RetryDownloadUseCase() {
                override suspend fun run(request: Request): Resource<Unit, Unit> =
                    Resource.Success(Unit)
            },
            deleteDownloadedBookUseCase = object : DeleteDownloadedBookUseCase() {
                override suspend fun run(request: Request): Resource<Unit, Unit> =
                    Resource.Success(Unit)
            },
            deleteCompletedDownloadsUseCase = object : DeleteCompletedDownloadsUseCase() {
                override suspend fun run(request: Unit): Resource<Int, Unit> = Resource.Success(0)
            },
            clearAllDownloadsUseCase = object : ClearAllDownloadsUseCase() {
                override suspend fun run(request: Unit): Resource<Unit, Unit> =
                    Resource.Success(Unit)
            },
        )
    }
}

private class FakeManageFolderDisplaySettingsUseCase(
    initial: FolderDisplaySettings = FolderDisplaySettings(),
) : ManageFolderDisplaySettingsUseCase {

    private val state = MutableStateFlow(initial)
    override val settings: Flow<FolderDisplaySettings> = state

    override suspend fun edit(action: (FolderDisplaySettings) -> FolderDisplaySettings) {
        state.value = action(state.value)
    }

    override suspend fun updateSortType(
        bookshelfId: BookshelfId,
        path: String,
        sortType: SortType,
    ): Boolean {
        val current = state.value
        val previousSortType = current.currentSortType(bookshelfId, path)
        val scope = current.currentSortScope(bookshelfId, path)
        val newSettings = when (scope) {
            FolderSortScope.Global -> current.copy(sortType = sortType)

            FolderSortScope.FolderOnly -> {
                val filtered = current.folderScopeOnlyList.filterNot {
                    it.bookshelfId == bookshelfId && isSameFolderPath(it.path, path)
                }
                current.copy(
                    folderScopeOnlyList = filtered + FolderScopeOnly(
                        bookshelfId = bookshelfId,
                        path = path,
                        sortType = sortType,
                        includeSubfolders = false,
                    ),
                )
            }

            FolderSortScope.Subfolders -> {
                val filtered = current.folderScopeOnlyList.filterNot {
                    it.bookshelfId == bookshelfId &&
                        (isSameFolderPath(it.path, path) || isSubfolderPath(path, it.path))
                }
                current.copy(
                    folderScopeOnlyList = filtered + FolderScopeOnly(
                        bookshelfId = bookshelfId,
                        path = path,
                        sortType = sortType,
                        includeSubfolders = true,
                    ),
                )
            }
        }
        state.value = newSettings
        return newSettings.currentSortType(bookshelfId, path) != previousSortType
    }

    override suspend fun updateSortScope(
        bookshelfId: BookshelfId,
        path: String,
        scope: FolderSortScope,
    ): Boolean {
        val current = state.value
        val previousSortType = current.currentSortType(bookshelfId, path)
        val filtered = current.folderScopeOnlyList.filterNot {
            it.bookshelfId == bookshelfId && isSameFolderPath(it.path, path)
        }
        val newList = when (scope) {
            FolderSortScope.Global -> {
                val hasSubfolderAncestor = filtered.any {
                    it.bookshelfId == bookshelfId &&
                        !it.useGlobal &&
                        it.includeSubfolders &&
                        isSubfolderPath(it.path, path)
                }
                if (hasSubfolderAncestor) {
                    filtered + FolderScopeOnly(
                        bookshelfId = bookshelfId,
                        path = path,
                        sortType = current.sortType,
                        includeSubfolders = false,
                        useGlobal = true,
                    )
                } else {
                    filtered
                }
            }

            FolderSortScope.FolderOnly -> filtered + FolderScopeOnly(
                bookshelfId = bookshelfId,
                path = path,
                sortType = previousSortType,
                includeSubfolders = false,
            )

            FolderSortScope.Subfolders -> {
                val withoutDescendants = filtered.filterNot {
                    it.bookshelfId == bookshelfId && isSubfolderPath(path, it.path)
                }
                withoutDescendants + FolderScopeOnly(
                    bookshelfId = bookshelfId,
                    path = path,
                    sortType = previousSortType,
                    includeSubfolders = true,
                )
            }
        }
        val newSettings = current.copy(folderScopeOnlyList = newList)
        state.value = newSettings
        return newSettings.currentSortType(bookshelfId, path) != previousSortType
    }
}
