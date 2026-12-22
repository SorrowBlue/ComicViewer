/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.settings.info

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import com.sorrowblue.comicviewer.feature.settings.BuildConfig
import com.sorrowblue.comicviewer.framework.ui.LocalTimeZoneContext
import com.sorrowblue.comicviewer.framework.ui.formatDateTime
import kotlinx.datetime.TimeZoneContext

internal interface InfoSettingsScreenState {
    var uiState: InfoSettingsScreenUiState

    fun launchReview()
}

@Composable
internal fun rememberInfoSettingsScreenState(
    timeZoneContext: TimeZoneContext = LocalTimeZoneContext.current,
): InfoSettingsScreenState {
    val urlHandler = LocalUriHandler.current
    return remember(urlHandler, timeZoneContext) {
        InfoSettingsScreenStateImpl(
            urlHandler = urlHandler,
            timeZoneContext = timeZoneContext,
        )
    }
}

internal class InfoSettingsScreenStateImpl(
    private val urlHandler: UriHandler,
    timeZoneContext: TimeZoneContext,
    buildTimestamp: Long = BuildConfig.TIMESTAMP,
) : InfoSettingsScreenState {
    override var uiState: InfoSettingsScreenUiState by mutableStateOf(
        InfoSettingsScreenUiState(
            versionName = BuildConfig.VERSION_NAME,
            buildAt = buildTimestamp.formatDateTime(timeZoneContext.currentTimeZone()),
        ),
    )

    override fun launchReview() {
        urlHandler.openUri(
            "http://play.google.com/store/apps/details?id=com.sorrowblue.comicviewer",
        )
    }
}
