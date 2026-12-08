/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.search.component

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.sorrowblue.comicviewer.domain.model.search.SearchCondition
import com.sorrowblue.comicviewer.domain.model.settings.folder.SortType
import com.sorrowblue.comicviewer.framework.designsystem.icon.ComicIcons
import com.sorrowblue.comicviewer.framework.designsystem.theme.ComicTheme
import com.sorrowblue.comicviewer.framework.ui.adaptive.AdaptiveAppBar
import com.sorrowblue.comicviewer.framework.ui.material3.BackIconButton
import com.sorrowblue.comicviewer.framework.ui.material3.SettingsIconButton
import comicviewer.feature.search.generated.resources.Res
import comicviewer.feature.search.generated.resources.search_label_bookshelf
import comicviewer.feature.search.generated.resources.search_label_hour24
import comicviewer.feature.search.generated.resources.search_label_in_folder
import comicviewer.feature.search.generated.resources.search_label_month1
import comicviewer.feature.search.generated.resources.search_label_none
import comicviewer.feature.search.generated.resources.search_label_search
import comicviewer.feature.search.generated.resources.search_label_show_hidden_files
import comicviewer.feature.search.generated.resources.search_label_sub_folder
import comicviewer.feature.search.generated.resources.search_label_week1
import comicviewer.feature.search.generated.resources.search_sorttype_label_date_asc
import comicviewer.feature.search.generated.resources.search_sorttype_label_date_desc
import comicviewer.feature.search.generated.resources.search_sorttype_label_name_asc
import comicviewer.feature.search.generated.resources.search_sorttype_label_name_desc
import comicviewer.feature.search.generated.resources.search_sorttype_label_size_asc
import comicviewer.feature.search.generated.resources.search_sorttype_label_size_desc
import kotlinx.collections.immutable.toPersistentList
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SearchTopAppBar(
    queryState: TextFieldState,
    searchCondition: SearchCondition,
    scrollBehavior: TopAppBarScrollBehavior,
    onBackClick: () -> Unit,
    onSmartCollectionClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onRangeClick: (SearchCondition.Range) -> Unit,
    onPeriodClick: (SearchCondition.Period) -> Unit,
    onSortTypeClick: (SortType) -> Unit,
    onShowHiddenClick: () -> Unit,
) {
    Column {
        AdaptiveAppBar(
            title = {
                val skc = LocalSoftwareKeyboardController.current
                TextField(
                    state = queryState,
                    placeholder = { Text(text = stringResource(Res.string.search_label_search)) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                    ),
                    trailingIcon = if (queryState.text.isEmpty()) {
                        null
                    } else {
                        {
                            IconButton(onClick = queryState::clearText) {
                                Icon(ComicIcons.Close, null)
                            }
                        }
                    },
                    onKeyboardAction = { skc?.hide() },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            navigationIcon = {
                BackIconButton(onClick = onBackClick)
            },
            actions = {
                IconButton(
                    onClick = onSmartCollectionClick,
                    modifier = Modifier.testTag("SmartCollectionButton"),
                ) {
                    Icon(ComicIcons.CollectionsBookmark, null)
                }
                SettingsIconButton(onClick = onSettingsClick)
            },
            scrollBehavior = scrollBehavior,
        )
        TopAppBar(
            title = {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
                        ).padding(horizontal = ComicTheme.dimension.margin),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DropdownMenuChip(
                        text = stringResource(searchCondition.range.displayText),
                        onChangeSelect = onRangeClick,
                        menus = remember { SearchCondition.Range.entries.toPersistentList() },
                    ) {
                        Text(stringResource(it.displayText))
                    }
                    DropdownMenuChip(
                        text = stringResource(searchCondition.period.displayText),
                        onChangeSelect = onPeriodClick,
                        menus = remember { SearchCondition.Period.entries.toPersistentList() },
                    ) {
                        Text(stringResource(it.displayText))
                    }
                    DropdownMenuChip(
                        text = stringResource(searchCondition.sortType.displayText),
                        onChangeSelect = onSortTypeClick,
                        menus = remember { SortType.entries.toPersistentList() },
                    ) {
                        Text(text = stringResource(it.displayText))
                    }
                    FilterChip(
                        selected = searchCondition.showHidden,
                        onClick = onShowHiddenClick,
                        label = {
                            Text(
                                text = stringResource(Res.string.search_label_show_hidden_files),
                            )
                        },
                        leadingIcon = {
                            if (searchCondition.showHidden) {
                                Icon(imageVector = ComicIcons.Check, contentDescription = null)
                            }
                        },
                    )
                }
            },
            windowInsets = WindowInsets(),
            scrollBehavior = scrollBehavior,
        )
    }
}

private val SearchCondition.Period.displayText
    get() = when (this) {
        SearchCondition.Period.None -> Res.string.search_label_none
        SearchCondition.Period.Hour24 -> Res.string.search_label_hour24
        SearchCondition.Period.Week1 -> Res.string.search_label_week1
        SearchCondition.Period.Month1 -> Res.string.search_label_month1
    }

private val SearchCondition.Range.displayText
    get() = when (this) {
        SearchCondition.Range.Bookshelf -> Res.string.search_label_bookshelf
        is SearchCondition.Range.InFolder -> Res.string.search_label_in_folder
        is SearchCondition.Range.SubFolder -> Res.string.search_label_sub_folder
    }

private val SortType.displayText
    get() = when (this) {
        is SortType.Date if isAsc -> Res.string.search_sorttype_label_date_asc
        is SortType.Date -> Res.string.search_sorttype_label_date_desc
        is SortType.Name if isAsc -> Res.string.search_sorttype_label_name_asc
        is SortType.Name -> Res.string.search_sorttype_label_name_desc
        is SortType.Size if isAsc -> Res.string.search_sorttype_label_size_asc
        is SortType.Size -> Res.string.search_sorttype_label_size_desc
    }
