/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.feature.book.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import com.sorrowblue.comicviewer.domain.model.book.BookPage
import com.sorrowblue.comicviewer.domain.model.book.BookPageImage
import com.sorrowblue.comicviewer.domain.model.book.PageAspectRatio
import com.sorrowblue.comicviewer.domain.model.file.Book
import com.sorrowblue.comicviewer.framework.designsystem.icon.ComicIcons
import com.sorrowblue.comicviewer.framework.designsystem.theme.ComicTheme
import com.sorrowblue.comicviewer.framework.ui.component.book.BookPageAsyncImage
import comicviewer.feature.book.generated.resources.Res
import comicviewer.feature.book.generated.resources.book_action_reload
import comicviewer.feature.book.generated.resources.book_msg_page_not_loaded
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun BookPage(
    page: BookPage,
    book: Book,
    pageScale: PageScale,
    cutWhitespace: Boolean,
    onPageMeasure: (pageIndex: Int, aspectRatio: PageAspectRatio) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (page) {
        is BookPage.Single -> {
            val pageImage = rememberPageImage(book = book, pageIndex = page.index)
            BookPageAsyncImage(
                pageImage = pageImage,
                modifier = modifier.fillMaxSize(),
                cutWhitespace = cutWhitespace,
                isPendingSplitCheck = page.isPendingSplitCheck,
                contentScale = pageScale.contentScale,
                onAspectRatioMeasure = { ratio -> onPageMeasure(page.index, ratio) },
                loading = { PageLoadingIndicator(modifier = Modifier.align(Alignment.Center)) },
                error = { onRetry -> PageErrorContent(onReload = onRetry) },
            )
        }

        is BookPage.Split -> {
            val pageImage = rememberPageImage(book = book, pageIndex = page.index)
            BookPageAsyncImage(
                pageImage = pageImage,
                modifier = modifier.fillMaxSize(),
                splitPart = page.part,
                cutWhitespace = cutWhitespace,
                contentScale = pageScale.contentScale,
                loading = { PageLoadingIndicator(modifier = Modifier.align(Alignment.Center)) },
                error = { onRetry -> PageErrorContent(onReload = onRetry) },
            )
        }

        is BookPage.Spread -> Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier.fillMaxSize(),
        ) {
            val leftPageImage = rememberPageImage(book = book, pageIndex = page.nextIndex)
            val rightPageImage = rememberPageImage(book = book, pageIndex = page.index)
            BookPageAsyncImage(
                pageImage = leftPageImage,
                modifier = Modifier
                    .fillMaxHeight()
                    .weight(1f),
                cutWhitespace = cutWhitespace,
                contentScale = pageScale.contentScale,
                alignment = Alignment.CenterEnd,
                onAspectRatioMeasure = { ratio -> onPageMeasure(page.nextIndex, ratio) },
                loading = { PageLoadingIndicator(modifier = Modifier.align(Alignment.Center)) },
                error = { onRetry -> PageErrorContent(onReload = onRetry) },
            )
            BookPageAsyncImage(
                pageImage = rightPageImage,
                modifier = Modifier
                    .fillMaxHeight()
                    .weight(1f),
                cutWhitespace = cutWhitespace,
                contentScale = pageScale.contentScale,
                alignment = Alignment.CenterStart,
                onAspectRatioMeasure = { ratio -> onPageMeasure(page.index, ratio) },
                loading = { PageLoadingIndicator(modifier = Modifier.align(Alignment.Center)) },
                error = { onRetry -> PageErrorContent(onReload = onRetry) },
            )
        }
    }
}

@Composable
private fun rememberPageImage(book: Book, pageIndex: Int): BookPageImage = remember(
    book.bookshelfId,
    book.path,
    book.name,
    book.parent,
    book.size,
    book.lastModifier,
    pageIndex,
) {
    BookPageImage.from(book = book, pageIndex = pageIndex)
}

@Composable
private fun PageLoadingIndicator(modifier: Modifier = Modifier) {
    CircularProgressIndicator(
        modifier = modifier
            .wrapContentSize()
            .padding(ComicTheme.dimension.margin),
    )
}

@Composable
private fun PageErrorContent(onReload: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .then(modifier),
    ) {
        Icon(
            modifier = Modifier.size(96.dp),
            painter = rememberVectorPainter(image = ComicIcons.BrokenImage),
            contentDescription = null,
        )
        Spacer(modifier = Modifier.size(ComicTheme.dimension.padding))
        Text(
            text = stringResource(Res.string.book_msg_page_not_loaded),
            style = ComicTheme.typography.bodyLarge,
        )

        OutlinedButton(onClick = onReload) {
            Text(text = stringResource(Res.string.book_action_reload))
        }
    }
}
