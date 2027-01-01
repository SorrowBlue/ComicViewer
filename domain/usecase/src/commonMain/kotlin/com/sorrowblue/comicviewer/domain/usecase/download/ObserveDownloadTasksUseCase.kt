/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.download

import com.sorrowblue.comicviewer.domain.model.download.DownloadTask
import com.sorrowblue.comicviewer.domain.repository.DownloadRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow

/**
 * Observes all download tasks ordered by newest first.
 */
interface ObserveDownloadTasksUseCase {
    /**
     * Returns a [Flow] emitting the full list of download tasks whenever it changes.
     */
    operator fun invoke(): Flow<List<DownloadTask>>
}

@Inject
@ContributesBinding(AppScope::class)
internal class ObserveDownloadTasksUseCaseImpl(private val downloadRepository: DownloadRepository) :
    ObserveDownloadTasksUseCase {
    override fun invoke(): Flow<List<DownloadTask>> = downloadRepository.observeAll()
}
