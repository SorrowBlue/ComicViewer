/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.framework.ui.preview.fake

import com.sorrowblue.comicviewer.domain.model.collection.BasicCollection
import com.sorrowblue.comicviewer.domain.model.collection.CollectionId
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import kotlin.time.Instant

@OptIn(InternalDataApi::class)
fun fakeBasicCollection(collectionId: Int = 0, name: String = nextLoremIpsum()) = BasicCollection(
    id = CollectionId(collectionId),
    name = name,
    count = 999,
    createdAt = fakeCreatedAt,
    updatedAt = fakeUpdatedAt,
)

val fakeCreatedAt get() = Instant.fromEpochSeconds(0)
val fakeUpdatedAt get() = Instant.parse("2261-12-31T23:59:00Z")
