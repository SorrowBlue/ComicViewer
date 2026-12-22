/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.framework.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime

private val dateTimeFormatter = LocalDateTime.Format {
    date(LocalDate.Formats.ISO)
    char(' ')
    time(LocalTime.Formats.ISO)
}

/**
 * Formats this [Instant] as `YYYY-MM-DD HH:MM:SS` in the context [timeZone].
 */
context(timeZone: TimeZone)
fun Instant.formatDateTime(): String = toLocalDateTime().format(dateTimeFormatter)

/**
 * Formats this [Instant] as `YYYY-MM-DD HH:MM:SS` in the given [timeZone].
 */
fun Instant.formatDateTime(timeZone: TimeZone): String = context(timeZone) { formatDateTime() }

/**
 * Formats this epoch millisecond timestamp as `YYYY-MM-DD HH:MM:SS` in the given [timeZone].
 */
fun Long.formatDateTime(timeZone: TimeZone): String =
    Instant.fromEpochMilliseconds(this).formatDateTime(timeZone)

/**
 * Remembers the formatted `YYYY-MM-DD HH:MM:SS` string for [epochMillis] using
 * [LocalTimeZoneContext].
 */
@Composable
fun rememberFormattedDateTime(epochMillis: Long): String {
    val timeZoneContext = LocalTimeZoneContext.current
    return remember(epochMillis, timeZoneContext) {
        epochMillis.formatDateTime(timeZoneContext.currentTimeZone())
    }
}
