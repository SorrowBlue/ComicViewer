/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sorrowblue.comicviewer.domain.model.book.NextBook
import com.sorrowblue.comicviewer.domain.model.book.NextPage
import com.sorrowblue.comicviewer.domain.model.book.PageAspectRatio
import com.sorrowblue.comicviewer.domain.model.book.PageItem
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.collection.CollectionId
import com.sorrowblue.comicviewer.domain.model.common.IoDispatcher
import com.sorrowblue.comicviewer.domain.model.common.dataOrNull
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.settings.BookSettings
import com.sorrowblue.comicviewer.domain.usecase.book.BuildBookPagesUseCase
import com.sorrowblue.comicviewer.domain.usecase.book.OpenBookPageSessionUseCase
import com.sorrowblue.comicviewer.domain.usecase.file.GetNextBookUseCase
import com.sorrowblue.comicviewer.domain.usecase.file.UpdateLastReadPageUseCase
import com.sorrowblue.comicviewer.domain.usecase.settings.ManageBookSettingsUseCase
import com.sorrowblue.comicviewer.domain.usecase.settings.ManageViewerSettingsUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class BookReaderSessionUiState(
    val pages: List<PageItem> = emptyList(),
    val savedPagerIndex: Int = 0,
    val isInitialized: Boolean = false,
    val configVersion: Int = 0,
)

private data class LayoutConfig(
    val pageFormat: BookSettings.PageFormat,
    val isCompactWindow: Boolean,
    val cutWhitespace: Boolean,
    val alwaysOpenFromFirstPage: Boolean,
)

private data class AspectRatioCache(
    val cutWhitespace: Boolean? = null,
    val ratios: Map<Int, PageAspectRatio> = emptyMap(),
)

private data class BookEndPages(val previous: NextPage, val next: NextPage)

@AssistedInject
internal class BookViewModel(
    @Assisted private val book: Book,
    @Assisted private val collectionId: CollectionId,
    @Assisted isCompactWindowClass: Boolean,
    @IoDispatcher ioDispatcher: CoroutineDispatcher,
    manageBookSettingsUseCase: ManageBookSettingsUseCase,
    manageViewerSettingsUseCase: ManageViewerSettingsUseCase,
    private val getNextBookUseCase: GetNextBookUseCase,
    private val updateLastReadPageUseCase: UpdateLastReadPageUseCase,
    private val openBookPageSessionUseCase: OpenBookPageSessionUseCase,
    private val buildBookPagesUseCase: BuildBookPagesUseCase,
) : ViewModel() {

    private val isExternalBook: Boolean = book.bookshelfId == BookshelfId()
    private val isCompactWindowFlow = MutableStateFlow(isCompactWindowClass)
    private val aspectRatioCacheFlow = MutableStateFlow(AspectRatioCache())
    private val saveScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val _sessionUiState = MutableStateFlow(BookReaderSessionUiState())
    val sessionUiState: StateFlow<BookReaderSessionUiState> = _sessionUiState.asStateFlow()

    @Volatile
    private var latestPagerIndex: Int = 0

    @Volatile
    private var latestCutWhitespace: Boolean? = null

    val bookSettingsFlow =
        manageBookSettingsUseCase.settings.shareIn(viewModelScope, SharingStarted.Eagerly, 1)

    val viewerSettingsFlow =
        manageViewerSettingsUseCase.settings.shareIn(viewModelScope, SharingStarted.Eagerly, 1)

    init {
        val configFlow = combine(
            bookSettingsFlow,
            viewerSettingsFlow,
            isCompactWindowFlow,
        ) { bookSettings, viewerSettings, isCompactWindow ->
            LayoutConfig(
                pageFormat = bookSettings.pageFormat,
                isCompactWindow = isCompactWindow,
                cutWhitespace = viewerSettings.cutWhitespace,
                alwaysOpenFromFirstPage = viewerSettings.alwaysOpenFromFirstPage,
            )
        }.distinctUntilChanged { old, new ->
            val sameCutWhitespace = old.cutWhitespace == new.cutWhitespace
            val sameFormat = if (old.pageFormat != new.pageFormat) {
                false
            } else if (old.pageFormat == BookSettings.PageFormat.Auto) {
                old.isCompactWindow == new.isCompactWindow
            } else {
                true
            }
            sameCutWhitespace && sameFormat
        }

        viewModelScope.launch {
            openBookPageSessionUseCase(book).dataOrNull()?.also(::addCloseable)
            val endPages = if (isExternalBook) {
                null
            } else {
                BookEndPages(
                    previous = NextPage(false, getNextBookUseCase.execute(false)),
                    next = NextPage(true, getNextBookUseCase.execute(true)),
                )
            }

            var appliedConfig: LayoutConfig? = null
            combine(configFlow, aspectRatioCacheFlow) { config, ratioCache ->
                Pair(config, ratioCache)
            }.collectLatest { statePair ->
                val config = statePair.first
                val ratioCache = statePair.second
                val configChanged = appliedConfig != config
                latestCutWhitespace = config.cutWhitespace

                if (appliedConfig != null && appliedConfig?.cutWhitespace != config.cutWhitespace) {
                    appliedConfig = config
                    if (ratioCache.ratios.isNotEmpty() ||
                        ratioCache.cutWhitespace != config.cutWhitespace
                    ) {
                        aspectRatioCacheFlow.value = AspectRatioCache(
                            cutWhitespace = config.cutWhitespace,
                        )
                    }
                } else {
                    appliedConfig = config
                }

                val effectiveRatios = if (ratioCache.cutWhitespace == config.cutWhitespace) {
                    ratioCache.ratios
                } else {
                    emptyMap()
                }

                val bookPages = buildBookPagesUseCase(
                    BuildBookPagesUseCase.Request(
                        totalPageCount = book.totalPageCount,
                        pageFormat = config.pageFormat,
                        isCompactWindow = config.isCompactWindow,
                        aspectRatios = effectiveRatios,
                    ),
                ).dataOrNull().orEmpty()

                val resolvedList: List<PageItem> = if (endPages == null) {
                    bookPages
                } else {
                    buildList(bookPages.size + 2) {
                        add(endPages.previous)
                        addAll(bookPages)
                        add(endPages.next)
                    }
                }

                applyResolvedPages(
                    resolvedList = resolvedList,
                    config = config,
                    configChanged = configChanged,
                )
            }
        }
    }

    fun updateIsCompactWindow(isCompactWindow: Boolean) {
        isCompactWindowFlow.value = isCompactWindow
    }

    internal fun onPageMeasured(
        pageIndex: Int,
        aspectRatio: PageAspectRatio,
        cutWhitespace: Boolean = latestCutWhitespace ?: false,
    ) {
        val expectedCut = latestCutWhitespace
        if (expectedCut != null && expectedCut != cutWhitespace) return
        aspectRatioCacheFlow.update { current ->
            val baseRatios = if (current.cutWhitespace == cutWhitespace) {
                current.ratios
            } else {
                emptyMap()
            }
            if (baseRatios[pageIndex] == aspectRatio && current.cutWhitespace == cutWhitespace) {
                current
            } else {
                AspectRatioCache(
                    cutWhitespace = cutWhitespace,
                    ratios = baseRatios + (pageIndex to aspectRatio),
                )
            }
        }
    }

    fun onPagerIndexChanged(pagerIndex: Int, persistHistory: Boolean = false) {
        latestPagerIndex = pagerIndex
        val current = _sessionUiState.value
        if (!current.isInitialized || current.pages.isEmpty()) return
        val clamped = pagerIndex.coerceIn(0, current.pages.lastIndex)
        latestPagerIndex = clamped
        if (current.savedPagerIndex != clamped) {
            _sessionUiState.value = current.copy(savedPagerIndex = clamped)
        }
        if (persistHistory) {
            persistLastReadPage(current.pages, clamped)
        }
    }

    fun saveCurrentLastReadPage() {
        if (isExternalBook) return
        val state = _sessionUiState.value
        if (!state.isInitialized || state.pages.isEmpty()) return
        val clamped = latestPagerIndex.coerceIn(0, state.pages.lastIndex)
        persistLastReadPage(state.pages, clamped)
    }

    private fun applyResolvedPages(
        resolvedList: List<PageItem>,
        config: LayoutConfig,
        configChanged: Boolean,
    ) {
        val current = _sessionUiState.value
        if (!configChanged &&
            current.isInitialized &&
            current.pages == resolvedList
        ) {
            return
        }

        val nextConfigVersion = if (configChanged) {
            current.configVersion + 1
        } else {
            current.configVersion
        }

        if (resolvedList.isEmpty()) {
            _sessionUiState.value = current.copy(
                pages = emptyList(),
                configVersion = nextConfigVersion,
            )
        } else if (!current.isInitialized) {
            val targetPage = if (config.alwaysOpenFromFirstPage) {
                1
            } else {
                (book.lastPageRead + 1).coerceIn(1, maxOf(1, book.totalPageCount))
            }
            val initialIndex = resolvedList.findPagerIndex(
                targetPage = targetPage,
                totalPageCount = book.totalPageCount,
            )
            latestPagerIndex = initialIndex
            _sessionUiState.value = BookReaderSessionUiState(
                pages = resolvedList,
                savedPagerIndex = initialIndex,
                isInitialized = true,
                configVersion = nextConfigVersion,
            )
            persistLastReadPage(resolvedList, initialIndex)
        } else {
            val activeIndex = latestPagerIndex.coerceIn(0, maxOf(0, current.pages.lastIndex))
            val currentItem = current.pages.getOrNull(activeIndex)
            val targetDisplayPage = currentItem?.toDisplayPage(book.totalPageCount) ?: 1
            val updatedIndex = resolvedList.findPagerIndexFor(
                currentItem = currentItem,
                targetDisplayPage = targetDisplayPage,
                totalPageCount = book.totalPageCount,
            )
            latestPagerIndex = updatedIndex
            _sessionUiState.value = current.copy(
                pages = resolvedList,
                savedPagerIndex = updatedIndex,
                configVersion = nextConfigVersion,
            )
        }
    }

    private fun persistLastReadPage(pages: List<PageItem>, pagerIndex: Int) {
        if (isExternalBook || pages.isEmpty()) return
        val clamped = pagerIndex.coerceIn(0, pages.lastIndex)
        val lastReadPage = pages[clamped].toLastReadPage(book.totalPageCount)
        val _ = saveScope.launch {
            updateLastReadPageUseCase(
                UpdateLastReadPageUseCase.Request(
                    bookshelfId = book.bookshelfId,
                    path = book.path,
                    lastReadPage = lastReadPage,
                ),
            )
        }
    }

    private suspend fun GetNextBookUseCase.execute(isNext: Boolean): List<NextBook> = buildList {
        if (collectionId != CollectionId.Companion()) {
            invoke(
                GetNextBookUseCase.Request(
                    book.bookshelfId,
                    book.path,
                    GetNextBookUseCase.Location.Collection(collectionId),
                    isNext,
                ),
            ).dataOrNull()?.let {
                add(NextBook.Collection(it))
            }
        }
        invoke(
            GetNextBookUseCase.Request(
                book.bookshelfId,
                book.path,
                GetNextBookUseCase.Location.Folder,
                isNext,
            ),
        ).dataOrNull()?.let {
            add(NextBook.Folder(it))
        }
    }

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(
            book: Book,
            collectionId: CollectionId,
            isCompactWindowClass: Boolean,
        ): BookViewModel
    }
}
