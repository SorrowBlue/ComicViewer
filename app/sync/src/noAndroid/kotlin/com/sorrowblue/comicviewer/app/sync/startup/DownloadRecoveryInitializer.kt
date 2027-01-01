/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.app.sync.startup

import com.sorrowblue.comicviewer.domain.model.common.IoDispatcher
import com.sorrowblue.comicviewer.domain.usecase.download.RecoverDownloadsUseCase
import com.sorrowblue.comicviewer.framework.startup.Initializer
import com.sorrowblue.comicviewer.framework.startup.LogcatInitializer
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.ExperimentalMetroApi
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.OnGraphClose
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlin.reflect.KClass
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Graph lifecycle callbacks for cancelling the download recovery scope when the graph closes.
 */
@OptIn(ExperimentalMetroApi::class)
@ContributesTo(AppScope::class)
interface DownloadRecoveryGraphLifecycle {

    /**
     * Cancels the active recovery coroutine scope when the application graph is closed.
     *
     * @param holder Holder owning the download recovery coroutine scope.
     */
    @OnGraphClose
    fun closeDownloadRecovery(holder: ScopeHolder) {
        holder.close()
    }

    /**
     * Owns the coroutine scope used to run startup download recovery without blocking graph init.
     */
    @SingleIn(AppScope::class)
    @Inject
    class ScopeHolder internal constructor(@IoDispatcher ioDispatcher: CoroutineDispatcher) :
        AutoCloseable {
        internal val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

        override fun close() {
            scope.cancel()
        }
    }
}

@ContributesIntoSet(AppScope::class, binding = binding<Initializer<*>>())
@Inject
internal class DownloadRecoveryInitializer(
    private val recoverDownloadsUseCase: RecoverDownloadsUseCase,
    private val scopeHolder: DownloadRecoveryGraphLifecycle.ScopeHolder,
) : Initializer<Unit> {
    override fun create() {
        scopeHolder.scope.launch {
            val _ = recoverDownloadsUseCase(Unit)
        }
    }

    override fun dependencies(): List<KClass<out Initializer<*>>> = [LogcatInitializer::class]
}
