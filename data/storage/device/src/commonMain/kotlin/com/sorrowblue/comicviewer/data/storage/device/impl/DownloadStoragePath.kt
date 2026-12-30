/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.device.impl

import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.filesDir
import io.github.vinceglb.filekit.path
import io.github.vinceglb.filekit.resolve

internal object DownloadStoragePath {
    private const val DOWNLOADS_DIR_NAME = "downloads"
    private const val FALLBACK_SEGMENT = "_"
    private const val FALLBACK_BOOK_NAME = "book"
    private const val PART_SUFFIX = ".part"

    fun defaultRootPath(): String = FileKit.filesDir.resolve(DOWNLOADS_DIR_NAME).path

    fun resolveLocalPath(
        rootPath: String,
        sourceBookshelfId: BookshelfId,
        sourcePath: String,
    ): String {
        val sanitizedSegments = sourcePath
            .split('/', '\\')
            .filter { it.isNotEmpty() && it != "." && it != ".." }
            .map(::sanitizeSegment)
            .ifEmpty { listOf(FALLBACK_BOOK_NAME) }
        val normalizedRoot = rootPath.trimEnd('/', '\\')
        return "$normalizedRoot/bookshelf_${sourceBookshelfId.value}/" +
            sanitizedSegments.joinToString("/")
    }

    fun partPath(targetPath: String): String = "$targetPath$PART_SUFFIX"

    private fun sanitizeSegment(segment: String): String {
        val replaced = buildString(segment.length) {
            for (ch in segment) {
                if (ch in INVALID_WINDOWS_CHARS || ch.code in 0..0x1F) {
                    append('_')
                } else {
                    append(ch)
                }
            }
        }
        val trimmed = replaced.trimEnd('.', ' ')
        return trimmed.ifEmpty { FALLBACK_SEGMENT }
    }

    private val INVALID_WINDOWS_CHARS = setOf('<', '>', ':', '"', '|', '?', '*')
}
