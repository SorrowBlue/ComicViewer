/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.settings.info

import androidx.compose.ui.platform.UriHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.ExperimentalForInheritanceTimeZoneApi
import kotlinx.datetime.FixedOffsetTimeZone
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.UtcOffset

@OptIn(ExperimentalForInheritanceTimeZoneApi::class)
class InfoSettingsScreenStateTest {

    private class FakeUriHandler : UriHandler {
        override fun openUri(uri: String) = Unit
    }

    private fun fixedTimeZoneContext(timeZone: TimeZone): TimeZoneContext =
        object : TimeZoneContext by TimeZoneContext.System {
            override fun currentTimeZone(): TimeZone = timeZone
        }

    @Test
    fun uiState_buildAt_formatsTimestampUsingProvidedTimeZoneContext() {
        val timestamp = Instant.parse("2026-01-02T20:04:05Z").toEpochMilliseconds()

        val utcState = InfoSettingsScreenStateImpl(
            urlHandler = FakeUriHandler(),
            timeZoneContext = fixedTimeZoneContext(TimeZone.UTC),
            buildTimestamp = timestamp,
        )
        assertEquals("2026-01-02 20:04:05", utcState.uiState.buildAt)

        val jstState = InfoSettingsScreenStateImpl(
            urlHandler = FakeUriHandler(),
            timeZoneContext = fixedTimeZoneContext(FixedOffsetTimeZone(UtcOffset(hours = 9))),
            buildTimestamp = timestamp,
        )
        assertEquals("2026-01-03 05:04:05", jstState.uiState.buildAt)
    }
}
