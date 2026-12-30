/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.storage.device.impl

import com.sorrowblue.comicviewer.data.storage.client.FileClient
import com.sorrowblue.comicviewer.data.storage.client.FileReaderFactory
import com.sorrowblue.comicviewer.data.storage.client.LocalDownloadFileClientFactory
import com.sorrowblue.comicviewer.domain.model.bookshelf.DeviceStorage
import com.sorrowblue.comicviewer.domain.model.common.IoDispatcher
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineDispatcher

@Inject
@ContributesBinding(AppScope::class)
internal class LocalDownloadFileClientFactoryImpl(
    private val fileReaderFactoryMap: FileReaderFactory.FactoryMap,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : LocalDownloadFileClientFactory {
    override fun create(): FileClient<DeviceStorage> = DownloadFileClient(
        bookshelf = DeviceStorage("downloads"),
        fileReaderFactoryMap = fileReaderFactoryMap,
        dispatcher = dispatcher,
    )
}

internal class DownloadFileClient(
    bookshelf: DeviceStorage,
    fileReaderFactoryMap: FileReaderFactory.FactoryMap,
    dispatcher: CoroutineDispatcher,
) : BaseJvmFileClient<DeviceStorage>(bookshelf, fileReaderFactoryMap, dispatcher)
