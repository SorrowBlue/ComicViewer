/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.usecase.settings

import com.sorrowblue.comicviewer.domain.model.settings.FolderSettings
import com.sorrowblue.comicviewer.domain.repository.FileRepository
import com.sorrowblue.comicviewer.domain.repository.SettingsRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow

/**
 * Use case for observing and updating [FolderSettings].
 */
interface ManageFolderSettingsUseCase : ManageSettingsUseCase<FolderSettings>

@Inject
@ContributesBinding(AppScope::class)
internal class ManageFolderSettingsUseCaseImpl(
    private val settingsRepository: SettingsRepository,
    private val fileRepository: FileRepository,
) : ManageFolderSettingsUseCase {

    override val settings: Flow<FolderSettings> = settingsRepository.folderSettings

    override suspend fun edit(action: (FolderSettings) -> FolderSettings) {
        var resolveImageFolderDisabled = false
        settingsRepository.updateFolderSettings { current ->
            action(current).also { updated ->
                resolveImageFolderDisabled = !updated.resolveImageFolder
            }
        }
        if (resolveImageFolderDisabled) {
            fileRepository.resetImageFolders()
        }
    }
}
