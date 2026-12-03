/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.reader.document

import com.sorrowblue.comicviewer.data.storage.client.FileReaderFactory
import com.sorrowblue.comicviewer.data.storage.client.FileReaderKey
import com.sorrowblue.comicviewer.data.storage.client.FileReaderType
import com.sorrowblue.comicviewer.data.storage.client.SeekableInputStream
import com.sorrowblue.comicviewer.data.storage.client.SeekableReaderSession
import com.sorrowblue.comicviewer.domain.model.common.IoDispatcher
import com.sorrowblue.comicviewer.domain.repository.file.BookFileReader
import com.sorrowblue.kpdfium.PdfExtractor
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.io.Buffer
import kotlinx.io.Sink
import kotlinx.io.Source

@AssistedInject
internal class DocumentFileReader(
    @Assisted seekableInputStream: SeekableInputStream,
    @IoDispatcher dispatcher: CoroutineDispatcher,
) : BookFileReader {

    @ContributesIntoMap(AppScope::class)
    @FileReaderKey(FileReaderType.Document)
    @AssistedFactory
    fun interface Factory : FileReaderFactory {
        override fun create(seekableInputStream: SeekableInputStream): DocumentFileReader
    }

    private val session = SeekableReaderSession(
        stream = seekableInputStream,
        dispatcher = dispatcher,
        open = { stream -> PdfExtractor.openDocument(RealSeekableSource(stream)) },
        loadMetadata = { document -> document.pageCount },
    )

    override suspend fun pageCount(): Int = session.metadata()

    override suspend fun source(pageIndex: Int): Source = Buffer().also { extractTo(pageIndex, it) }

    override suspend fun extractTo(pageIndex: Int, sink: Sink) {
        session.withReader { document, _ ->
            document.getPage(pageIndex).use { page ->
                page.render(sink = sink)
            }
        }
    }

    override suspend fun fileSize(pageIndex: Int): Long = session.withReader { document, _ ->
        document.getPage(pageIndex).use { page ->
            page.pageIndex.toLong()
        }
    }

    override suspend fun fileName(pageIndex: Int): String {
        session.checkOpen()
        return pageIndex.toString()
    }

    override fun close() = session.close()
}
