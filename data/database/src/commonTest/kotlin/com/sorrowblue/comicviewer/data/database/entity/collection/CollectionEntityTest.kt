/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.database.entity.collection

import com.sorrowblue.comicviewer.domain.model.collection.BasicCollection
import com.sorrowblue.comicviewer.domain.model.collection.CollectionId
import com.sorrowblue.comicviewer.domain.model.collection.SmartCollection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant

internal class CollectionEntityTest {

    @Test
    fun toModel_basicCollection_parsesSqliteTimestampsAsUtcInstant() {
        val entity = CollectionEntity(
            id = CollectionId(1),
            name = "Favorites",
            type = CollectionEntity.Type.Basic,
            bookshelfId = null,
            searchCondition = null,
            createdAt = "2026-01-02 03:04:05",
            updatedAt = "2026-02-03 04:05:06",
        )

        val model = assertIs<BasicCollection>(entity.toModel(count = 7))
        assertEquals(Instant.parse("2026-01-02T03:04:05Z"), model.createdAt)
        assertEquals(Instant.parse("2026-02-03T04:05:06Z"), model.updatedAt)
        assertEquals(7, model.count)
    }

    @Test
    fun toModel_smartCollection_parsesSqliteTimestampsAsUtcInstant() {
        val entity = CollectionEntity(
            id = CollectionId(2),
            name = "Smart",
            type = CollectionEntity.Type.Smart,
            bookshelfId = null,
            searchCondition = null,
            createdAt = "2026-03-04 05:06:07",
            updatedAt = "2026-04-05 06:07:08",
        )

        val model = assertIs<SmartCollection>(entity.toModel(count = 3))
        assertEquals(Instant.parse("2026-03-04T05:06:07Z"), model.createdAt)
        assertEquals(Instant.parse("2026-04-05T06:07:08Z"), model.updatedAt)
        assertEquals(3, model.count)
    }
}
