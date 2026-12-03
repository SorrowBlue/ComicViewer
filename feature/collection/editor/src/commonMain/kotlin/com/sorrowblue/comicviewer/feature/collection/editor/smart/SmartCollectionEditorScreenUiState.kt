/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.collection.editor.smart

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.github.skydoves.navgraph.annotations.NavPreview
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.feature.collection.editor.smart.component.CreateButton
import com.sorrowblue.comicviewer.feature.collection.editor.smart.section.SmartCollectionEditorForm
import com.sorrowblue.comicviewer.feature.collection.editor.smart.section.SmartCollectionForm
import com.sorrowblue.comicviewer.feature.collection.nav.SmartCollectionCreateNavKey
import com.sorrowblue.comicviewer.feature.collection.nav.SmartCollectionEditNavKey
import com.sorrowblue.comicviewer.framework.designsystem.theme.ComicTheme
import com.sorrowblue.comicviewer.framework.ui.core.isCompactWindowClass
import com.sorrowblue.comicviewer.framework.ui.form.Form
import com.sorrowblue.comicviewer.framework.ui.form.rememberForm
import com.sorrowblue.comicviewer.framework.ui.form.rememberFormState
import com.sorrowblue.comicviewer.framework.ui.kSerializableSaver
import com.sorrowblue.comicviewer.framework.ui.material3.AlertDialogContent
import com.sorrowblue.comicviewer.framework.ui.material3.CloseIconButton
import com.sorrowblue.comicviewer.framework.ui.material3.TextButtonWithIcon
import com.sorrowblue.comicviewer.framework.ui.preview.PreviewTheme
import comicviewer.feature.collection.editor.generated.resources.Res
import comicviewer.feature.collection.editor.generated.resources.collection_editor_label_cancel
import comicviewer.feature.collection.editor.generated.resources.collection_editor_label_save
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource

@Serializable
internal data class SmartCollectionEditorScreenUiState(
    val enabledForm: Boolean = true,
    val bookshelf: Map<BookshelfId?, String> = emptyMap(),
)

@Composable
internal fun SmartCollectionEditorScreen(
    form: Form<SmartCollectionForm>,
    uiState: SmartCollectionEditorScreenUiState,
    title: @Composable () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isCompactWindowClass()) {
        val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
        Scaffold(
            topBar = {
                TopAppBar(
                    title = title,
                    navigationIcon = {
                        CloseIconButton(onClick = onCancel)
                    },
                    actions = {
                        TextButtonWithIcon(
                            onClick = form::handleSubmit,
                            icon = {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                            },
                            iconEnabled = !uiState.enabledForm,
                            enabled = uiState.enabledForm && form.meta.canSubmit,
                            modifier = Modifier.testTag("CreateButton"),
                        ) {
                            Text(text = stringResource(Res.string.collection_editor_label_save))
                        }
                    },
                    windowInsets = WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Horizontal + WindowInsetsSides.Top,
                    ),
                    scrollBehavior = scrollBehavior,
                )
            },
            contentWindowInsets = WindowInsets.safeDrawing,
            modifier = modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
        ) { contentPadding ->
            SmartCollectionEditorForm(
                form = form,
                uiState = uiState,
                bookshelf = uiState.bookshelf,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = ComicTheme.dimension.margin)
                    .padding(contentPadding),
            )
        }
    } else {
        val scrollState = rememberScrollState()
        BasicAlertDialog(
            onDismissRequest = onCancel,
            modifier = modifier.padding(ComicTheme.dimension.margin),
        ) {
            AlertDialogContent(
                title = title,
                confirmButton = {
                    CreateButton(form = form, modifier = Modifier.testTag("CreateButton"))
                },
                dismissButton = {
                    TextButton(onClick = onCancel, modifier = Modifier.testTag("CloseButton")) {
                        Text(text = stringResource(Res.string.collection_editor_label_cancel))
                    }
                },
                scrollableState = scrollState,
            ) { contentPadding ->
                SmartCollectionEditorForm(
                    form = form,
                    uiState = uiState,
                    bookshelf = uiState.bookshelf,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(contentPadding),
                )
            }
        }
    }
}

@OptIn(InternalDataApi::class)
@NavPreview(SmartCollectionCreateNavKey::class, primary = true)
@Preview
@Composable
private fun SmartCollectionCreateScreenPreview() = ComicTheme {
    val formState =
        rememberFormState(initialValue = SmartCollectionForm(), saver = kSerializableSaver())
    val form = rememberForm(state = formState, onSubmit = {})
    SmartCollectionEditorScreen(
        form = form,
        uiState = SmartCollectionEditorScreenUiState(
            enabledForm = true,
            bookshelf = mapOf(
                null to "All Books",
                BookshelfId(1) to "Bookshelf 1",
                BookshelfId(2) to "Bookshelf 2",
            ),
        ),
        title = { Text(text = "Edit Smart Collection") },
        onCancel = {},
    )
}

@OptIn(InternalDataApi::class)
@NavPreview(SmartCollectionEditNavKey::class, primary = true)
@Preview
@Composable
private fun SmartCollectionEditScreenPreview() = PreviewTheme {
    val formState =
        rememberFormState(initialValue = SmartCollectionForm(), saver = kSerializableSaver())
    val form = rememberForm(state = formState, onSubmit = {})
    SmartCollectionEditorScreen(
        form = form,
        uiState = SmartCollectionEditorScreenUiState(
            enabledForm = true,
            bookshelf = mapOf(
                null to "All Books",
                BookshelfId(1) to "Bookshelf 1",
                BookshelfId(2) to "Bookshelf 2",
            ),
        ),
        title = { Text(text = "Edit Smart Collection") },
        onCancel = {},
    )
}
