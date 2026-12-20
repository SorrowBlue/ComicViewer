/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.framework.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.FixedOffsetTimeZone
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset

class DateTimeFormatTest {

    @Test
    fun formatDateTime_utc_formatsIsoDateTime() {
        val instant = Instant.parse("2026-01-02T03:04:05Z")

        assertEquals("2026-01-02 03:04:05", instant.formatDateTime(TimeZone.UTC))
        assertEquals(
            "2026-01-02 03:04:05",
            instant.toEpochMilliseconds().formatDateTime(TimeZone.UTC),
        )
    }

    @Test
    fun formatDateTime_fixedOffset_appliesTimeZoneOffset() {
        val instant = Instant.parse("2026-01-02T20:04:05Z")
        val jst = FixedOffsetTimeZone(UtcOffset(hours = 9))

        assertEquals("2026-01-03 05:04:05", instant.formatDateTime(jst))
        assertEquals("2026-01-03 05:04:05", instant.toEpochMilliseconds().formatDateTime(jst))
    }

    @Test
    fun formatDateTime_contextParameter_usesContextTimeZone() {
        val instant = Instant.parse("2026-01-02T03:04:05Z")

        val formatted = context(TimeZone.UTC) {
            instant.formatDateTime()
        }

        assertEquals("2026-01-02 03:04:05", formatted)
    }
}
