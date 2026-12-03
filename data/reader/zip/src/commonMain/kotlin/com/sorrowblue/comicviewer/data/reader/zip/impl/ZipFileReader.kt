/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.reader.zip.impl

import com.sorrowblue.comicviewer.data.storage.client.FileReaderFactory
import com.sorrowblue.comicviewer.data.storage.client.FileReaderKey
import com.sorrowblue.comicviewer.data.storage.client.FileReaderType
import com.sorrowblue.comicviewer.data.storage.client.SeekableInputStream
import com.sorrowblue.comicviewer.data.storage.client.SeekableReaderSession
import com.sorrowblue.comicviewer.data.storage.client.qualifier.ImageExtension
import com.sorrowblue.comicviewer.domain.model.common.IoDispatcher
import com.sorrowblue.comicviewer.domain.model.file.extension
import com.sorrowblue.comicviewer.domain.repository.file.BookFileReader
import com.sorrowblue.kioarch.ArchiveEntry
import com.sorrowblue.kioarch.KioArch
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.io.Buffer
import kotlinx.io.Sink
import kotlinx.io.Source

internal expect fun List<ArchiveEntry>.sortedByName(): List<ArchiveEntry>

@AssistedInject
internal class ZipFileReader(
    @Assisted seekableInputStream: SeekableInputStream,
    @ImageExtension private val supportedExtension: Set<String>,
    @IoDispatcher dispatcher: CoroutineDispatcher,
) : BookFileReader {

    @ContributesIntoMap(AppScope::class)
    @FileReaderKey(FileReaderType.Zip)
    @AssistedFactory
    fun interface Factory : FileReaderFactory {
        override fun create(seekableInputStream: SeekableInputStream): ZipFileReader
    }

    private val session = SeekableReaderSession(
        stream = seekableInputStream,
        dispatcher = dispatcher,
        open = { stream -> KioArch.createReader(SeekableSourceImpl(stream)) },
        loadMetadata = { reader ->
            reader.getEntries()
                .filter { !it.isDirectory && it.name.extension in supportedExtension }
                .sortedByName()
        },
    )

    override suspend fun pageCount(): Int = session.metadata().size

    override suspend fun fileSize(pageIndex: Int): Long = session.metadata()[pageIndex].size

    override suspend fun fileName(pageIndex: Int): String = session.metadata()[pageIndex].name

    override suspend fun source(pageIndex: Int): Source = Buffer().also { extractTo(pageIndex, it) }

    override suspend fun extractTo(pageIndex: Int, sink: Sink) {
        session.withReader { reader, entries ->
            reader.extractEntry(entries[pageIndex], sink = sink)
        }
    }

    override fun close() = session.close()
}
