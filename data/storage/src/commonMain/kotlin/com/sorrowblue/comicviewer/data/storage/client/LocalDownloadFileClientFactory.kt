/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.client

import com.sorrowblue.comicviewer.domain.model.bookshelf.DeviceStorage

/**
 * Platform factory creating a direct local [FileClient] for reading downloaded comic files.
 */
interface LocalDownloadFileClientFactory {
    /**
     * Creates a [FileClient] backed by direct app-private filesystem access.
     */
    fun create(): FileClient<DeviceStorage>
}
