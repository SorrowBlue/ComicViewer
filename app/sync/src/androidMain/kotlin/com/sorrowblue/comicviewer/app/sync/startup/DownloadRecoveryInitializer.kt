/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.app.sync.startup

import android.content.Context
import androidx.startup.Initializer
import com.sorrowblue.comicviewer.domain.model.common.IoDispatcher
import com.sorrowblue.comicviewer.domain.usecase.download.RecoverDownloadsUseCase
import com.sorrowblue.comicviewer.framework.common.appGraph
import com.sorrowblue.comicviewer.framework.startup.LogcatInitializer
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import io.github.vinceglb.filekit.initializer.FileKitInitializer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

internal class DownloadRecoveryInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        val injector = context.appGraph<DownloadRecoveryInitializerInjector>()
        CoroutineScope(SupervisorJob() + injector.ioDispatcher()).launch {
            val _ = injector.recoverDownloadsUseCase(Unit)
        }
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = [
        LogcatInitializer::class.java,
        FileKitInitializer::class.java,
    ]
}

/**
 * Dependency injection entry point for [DownloadRecoveryInitializer].
 */
@ContributesTo(AppScope::class)
interface DownloadRecoveryInitializerInjector {
    /**
     * Use case executed on startup to recover interrupted downloads.
     */
    val recoverDownloadsUseCase: RecoverDownloadsUseCase

    /**
     * Returns the dispatcher used for running download recovery asynchronously.
     */
    @IoDispatcher
    fun ioDispatcher(): CoroutineDispatcher
}
