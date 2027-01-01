/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book

import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.flowWithLifecycle
import com.sorrowblue.comicviewer.domain.model.book.PageAspectRatio
import com.sorrowblue.comicviewer.domain.model.book.PageItem
import com.sorrowblue.comicviewer.domain.model.settings.BookSettings
import com.sorrowblue.comicviewer.domain.model.settings.ViewerSettings
import com.sorrowblue.comicviewer.feature.book.section.PageScale
import com.sorrowblue.comicviewer.framework.ui.SystemUiController
import com.sorrowblue.comicviewer.framework.ui.core.isCompactWindowClass
import com.sorrowblue.comicviewer.framework.ui.rememberIsChangingConfigurations
import com.sorrowblue.comicviewer.framework.ui.rememberSystemUiController
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

@Composable
internal fun rememberBookScreenState(
    initialUiState: BookScreenUiState.Loaded,
    isCompactWindowClass: Boolean = isCompactWindowClass(),
    viewModel: BookViewModel = assistedMetroViewModel<BookViewModel, BookViewModel.Factory> {
        create(
            book = initialUiState.book,
            collectionId = initialUiState.collectionId,
            isCompactWindowClass = isCompactWindowClass,
        )
    },
): BookScreenState {
    val coroutineScope = rememberCoroutineScope()
    val systemUiController = rememberSystemUiController()
    val isChangingConfigurations = rememberIsChangingConfigurations()
    var isVisibleTooltip by rememberSaveable { mutableStateOf(initialUiState.isVisibleTooltip) }
    val sessionUiState by viewModel.sessionUiState.collectAsStateWithLifecycle()
    val pages = sessionUiState.pages
    val pagesState = rememberUpdatedState(pages)
    val pagerState = key(sessionUiState.isInitialized) {
        rememberPagerState(
            initialPage = sessionUiState.savedPagerIndex.coerceIn(
                0,
                maxOf(0, pages.lastIndex),
            ),
            pageCount = { pagesState.value.size },
        )
    }
    val pagerStateHolder = rememberUpdatedState(pagerState)

    if (sessionUiState.isInitialized) {
        var appliedConfigVersion by remember {
            mutableIntStateOf(sessionUiState.configVersion)
        }
        var appliedPages by remember {
            mutableStateOf(pages)
        }

        LaunchedEffect(pagerState, pages, sessionUiState.configVersion) {
            if (pages.isEmpty()) return@LaunchedEffect
            val targetIndex = sessionUiState.savedPagerIndex.coerceIn(0, pages.lastIndex)
            val configChanged = appliedConfigVersion != sessionUiState.configVersion
            val pagesChanged = appliedPages !== pages
            appliedConfigVersion = sessionUiState.configVersion
            appliedPages = pages

            if (configChanged) {
                if (pagerState.currentPage != targetIndex) {
                    pagerState.scrollToPage(targetIndex)
                }
            } else if (pagesChanged && !pagerState.isScrollInProgress) {
                if (pagerState.currentPage != targetIndex) {
                    pagerState.scrollToPage(targetIndex)
                }
            }
        }

        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.currentPage }
                .distinctUntilChanged()
                .collect { page ->
                    if (pagesState.value.isNotEmpty()) {
                        viewModel.onPagerIndexChanged(page, persistHistory = false)
                    }
                }
        }

        LaunchedEffect(pagerState) {
            var isInitialEmission = true
            snapshotFlow { pagerState.settledPage }
                .distinctUntilChanged()
                .collect { page ->
                    if (isInitialEmission) {
                        isInitialEmission = false
                    } else if (pagesState.value.isNotEmpty()) {
                        viewModel.onPagerIndexChanged(page, persistHistory = true)
                    }
                }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (!isChangingConfigurations()) {
                systemUiController.keepScreenOn = false
                systemUiController.screenBrightness = SystemUiController.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }

    SideEffect(isCompactWindowClass) {
        viewModel.updateIsCompactWindow(isCompactWindowClass)
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state = remember(lifecycle, viewModel) {
        BookScreenStateImpl(
            initialUiState = initialUiState.copy(isVisibleTooltip = isVisibleTooltip),
            pagesState = pagesState,
            pagerStateHolder = pagerStateHolder,
            coroutineScope = coroutineScope,
            systemUiController = systemUiController,
            lifecycle = lifecycle,
            bookSettingsFlow = viewModel.bookSettingsFlow,
            viewerSettingsFlow = viewModel.viewerSettingsFlow,
            saveCurrentLastReadPage = viewModel::saveCurrentLastReadPage,
            reportPageMeasured = viewModel::onPageMeasured,
            onTooltipVisibilityChange = { isVisibleTooltip = it },
        )
    }
    DisposableEffect(state) {
        onDispose {
            state.onScreenDispose(restoreSystemBars = !isChangingConfigurations())
        }
    }
    LifecycleEventEffect(event = Lifecycle.Event.ON_PAUSE, onEvent = state::onStop)
    LifecycleEventEffect(event = Lifecycle.Event.ON_STOP, onEvent = state::onStop)
    return state
}

internal interface BookScreenState {
    val pages: List<PageItem>
    val pagerState: PagerState
    val uiState: BookScreenUiState.Loaded

    fun toggleTooltip()

    fun onScreenDispose(restoreSystemBars: Boolean = true)

    fun onPageChange(page: Int)

    fun onPageMeasure(pageIndex: Int, aspectRatio: PageAspectRatio, cutWhitespace: Boolean)

    fun onStop()
}

private class BookScreenStateImpl(
    initialUiState: BookScreenUiState.Loaded,
    private val pagesState: State<List<PageItem>>,
    private val pagerStateHolder: State<PagerState>,
    private val coroutineScope: CoroutineScope,
    private val systemUiController: SystemUiController,
    lifecycle: Lifecycle,
    bookSettingsFlow: SharedFlow<BookSettings>,
    private val viewerSettingsFlow: SharedFlow<ViewerSettings>,
    private val saveCurrentLastReadPage: () -> Unit,
    private val reportPageMeasured: (Int, PageAspectRatio, Boolean) -> Unit,
    private val onTooltipVisibilityChange: (Boolean) -> Unit,
) : BookScreenState {
    override val pages: List<PageItem>
        get() = pagesState.value

    override val pagerState: PagerState
        get() = pagerStateHolder.value

    override var uiState by mutableStateOf(initialUiState)
        private set

    init {
        bookSettingsFlow
            .flowWithLifecycle(lifecycle)
            .onEach { settings ->
                uiState = uiState.copy(
                    bookSheetUiState = uiState.bookSheetUiState.copy(
                        pageScale = mapPageScale(settings.pageScale),
                    ),
                )
            }
            .launchIn(coroutineScope)

        viewerSettingsFlow
            .flowWithLifecycle(lifecycle)
            .onEach { settings ->
                systemUiController.keepScreenOn = settings.keepOnScreen
                if (settings.enableBrightnessControl) {
                    systemUiController.screenBrightness = settings.screenBrightness
                }
                uiState = uiState.copy(
                    bookSheetUiState = uiState.bookSheetUiState.copy(
                        cutWhitespace = settings.cutWhitespace,
                        beyondViewportPageCount = settings.readAheadPageCount.coerceAtLeast(1),
                    ),
                )
            }
            .launchIn(coroutineScope)

        val _ = coroutineScope.launch {
            if (!uiState.isVisibleTooltip) {
                val settings = viewerSettingsFlow.first()
                if (!settings.showStatusBar) {
                    systemUiController.isStatusBarVisible = false
                }
                if (!settings.showNavigationBar) {
                    systemUiController.isNavigationBarVisible = false
                }
            }
        }
    }

    private fun mapPageScale(pageScale: BookSettings.PageScale): PageScale = when (pageScale) {
        Fit -> PageScale.Fit
        FillWidth -> PageScale.FillWidth
        FillHeight -> PageScale.FillHeight
        Inside -> PageScale.Inside
        None -> PageScale.None
        FillBounds -> PageScale.FillBounds
    }

    override fun toggleTooltip() {
        val currentVisibleTooltip = uiState.isVisibleTooltip
        val nextVisibleTooltip = !currentVisibleTooltip
        onTooltipVisibilityChange(nextVisibleTooltip)
        uiState = uiState.copy(isVisibleTooltip = nextVisibleTooltip)
        if (currentVisibleTooltip) {
            val _ = coroutineScope.launch {
                val settings = viewerSettingsFlow.first()
                if (!settings.showStatusBar) {
                    systemUiController.isStatusBarVisible = false
                }
                if (!settings.showNavigationBar) {
                    systemUiController.isNavigationBarVisible = false
                }
            }
        } else {
            systemUiController.isSystemBarsVisible = true
        }
    }

    override fun onScreenDispose(restoreSystemBars: Boolean) {
        if (restoreSystemBars) {
            systemUiController.isSystemBarsVisible = true
        }
        saveCurrentLastReadPage()
    }

    override fun onStop() {
        saveCurrentLastReadPage()
    }

    override fun onPageChange(page: Int) {
        val _ = coroutineScope.launch {
            val pagerIndex = pages.findPagerIndex(page, uiState.book.totalPageCount)
            pagerState.animateScrollToPage(pagerIndex)
        }
    }

    override fun onPageMeasure(
        pageIndex: Int,
        aspectRatio: PageAspectRatio,
        cutWhitespace: Boolean,
    ) {
        reportPageMeasured(pageIndex, aspectRatio, cutWhitespace)
    }
}
