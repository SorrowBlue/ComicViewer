/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.coil.fetcher.page

import com.sorrowblue.comicviewer.data.coil.fetcher.CoilMetadata
import com.sorrowblue.comicviewer.domain.model.book.BookPageImage
import kotlinx.io.Sink
import kotlinx.io.writeString
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class BookPageImageMetadata(
    val pageIndex: Int,
    val fileName: String = "",
    val fileSize: Long = 0,
) : CoilMetadata {
    constructor(data: BookPageImage) : this(
        pageIndex = data.pageIndex,
        fileName = data.name,
        fileSize = data.size,
    )

    override fun writeTo(sink: Sink) {
        sink.writeString(Json.encodeToString(this))
    }
}
