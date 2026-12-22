/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.file.section

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.domain.model.file.File
import com.sorrowblue.comicviewer.domain.model.file.Folder
import kotlin.math.pow
import kotlin.math.roundToInt

@Composable
internal fun FileInfoList(file: File, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        if (file is Book) {
            BookIdentity(book = file)
            Spacer(Modifier.size(16.dp))
            ReadingInsight(book = file)
        } else if (file is Folder) {
            FolderIdentity(folder = file)
        }
    }
}

internal val Long.asFileSize: String
    get() {
        var a = this / Byte
        return if (a < Byte) {
            "${a.format()} KB"
        } else {
            a /= Byte
            if (a < Byte) {
                "${a.format()} MB"
            } else {
                a /= Byte
                "${a.format()} GB"
            }
        }
    }

private const val Byte = 1024f

private fun Float.format(decimalPlaces: Int = 2): String {
    val multiplier = 10.0.pow(decimalPlaces.toDouble())
    return ((this * multiplier).roundToInt() / multiplier).toString()
}
