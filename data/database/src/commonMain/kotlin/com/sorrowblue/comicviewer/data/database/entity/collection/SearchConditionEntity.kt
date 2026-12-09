/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.database.entity.collection

import androidx.room3.ColumnInfo
import com.sorrowblue.comicviewer.domain.model.search.SearchCondition
import com.sorrowblue.comicviewer.domain.model.settings.folder.SortType as SortTypeModel

internal data class SearchConditionEntity(
    val query: String,
    val range: Range,
    @ColumnInfo("range_parent") val rangeParent: String,
    val period: SearchCondition.Period,
    @ColumnInfo("sort_type") val sortType: SortType,
    @ColumnInfo("sort_type_asc") val sortTypeAsc: Boolean,
    @ColumnInfo("show_hidden") val showHidden: Boolean,
) {
    enum class Range {
        Bookshelf,
        InFolder,
        SubFolder,
    }

    enum class SortType {
        Name,
        Date,
        Size,
    }

    fun toModel(): SearchCondition = SearchCondition(
        query = query,
        range = when (range) {
            Bookshelf -> SearchCondition.Range.Bookshelf
            InFolder -> SearchCondition.Range.InFolder(rangeParent)
            SubFolder -> SearchCondition.Range.SubFolder(rangeParent)
        },
        period = period,
        sortType = when (sortType) {
            Name -> SortTypeModel.Name(
                sortTypeAsc,
            )

            Date -> SortTypeModel.Date(
                sortTypeAsc,
            )

            Size -> SortTypeModel.Size(
                sortTypeAsc,
            )
        },
        showHidden = showHidden,
    )

    companion object {
        fun fromModel(model: SearchCondition): SearchConditionEntity = SearchConditionEntity(
            query = model.query,
            range = when (model.range) {
                Bookshelf -> Range.Bookshelf
                is InFolder -> Range.InFolder
                is SubFolder -> Range.SubFolder
            },
            rangeParent = when (val range = model.range) {
                Bookshelf -> ""
                is InFolder -> range.parent
                is SubFolder -> range.parent
            },
            period = model.period,
            sortType = when (model.sortType) {
                is Name -> SortType.Name
                is Date -> SortType.Date
                is Size -> SortType.Size
            },
            sortTypeAsc = model.sortType.isAsc,
            showHidden = model.showHidden,
        )
    }
}
