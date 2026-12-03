/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.smb.impl

import com.sorrowblue.comicviewer.domain.model.bookshelf.SmbServer

internal data class SmbConnectionKey(val host: String, val port: Int, val auth: SmbServer.Auth) {
    companion object {
        fun from(server: SmbServer): SmbConnectionKey = SmbConnectionKey(
            host = server.host,
            port = server.port,
            auth = server.auth,
        )
    }
}
