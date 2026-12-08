/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.collection.editor.smart.component

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.sorrowblue.comicviewer.domain.model.settings.folder.SortType
import com.sorrowblue.comicviewer.feature.collection.editor.smart.section.SmartCollectionForm
import com.sorrowblue.comicviewer.framework.ui.form.Field
import com.sorrowblue.comicviewer.framework.ui.form.Form
import comicviewer.feature.collection.editor.generated.resources.Res
import comicviewer.feature.collection.editor.generated.resources.collection_editor_label_sort
import comicviewer.feature.collection.editor.generated.resources.collection_editor_label_sort_date_asc
import comicviewer.feature.collection.editor.generated.resources.collection_editor_label_sort_date_desc
import comicviewer.feature.collection.editor.generated.resources.collection_editor_label_sort_name_asc
import comicviewer.feature.collection.editor.generated.resources.collection_editor_label_sort_name_desc
import comicviewer.feature.collection.editor.generated.resources.collection_editor_label_sort_size_asc
import comicviewer.feature.collection.editor.generated.resources.collection_editor_label_sort_size_desc
import kotlinx.collections.immutable.toPersistentList
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Form<SmartCollectionForm>.SortTypeField(
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Field(
        name = SortTypeField,
        selector = { it.searchCondition.sortType },
        updater = { copy(searchCondition = searchCondition.copy(sortType = it)) },
        enabled = enabled,
    ) { field ->
        DropdownMenuField(
            field = field,
            label = {
                Text(stringResource(Res.string.collection_editor_label_sort))
            },
            value = { stringResource(displayText) },
            menus = remember { SortType.entries.toPersistentList() },
            modifier = modifier,
        )
    }
}

internal const val SortTypeField = "SortTypeField"

private val SortType.displayText: StringResource
    get() = when (this) {
        is SortType.Date if isAsc -> Res.string.collection_editor_label_sort_date_asc
        is SortType.Date -> Res.string.collection_editor_label_sort_date_desc
        is SortType.Name if isAsc -> Res.string.collection_editor_label_sort_name_asc
        is SortType.Name -> Res.string.collection_editor_label_sort_name_desc
        is SortType.Size if isAsc -> Res.string.collection_editor_label_sort_size_asc
        is SortType.Size -> Res.string.collection_editor_label_sort_size_desc
    }
