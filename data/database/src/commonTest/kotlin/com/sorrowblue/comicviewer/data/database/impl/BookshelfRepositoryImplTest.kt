/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.database.impl

import com.sorrowblue.comicviewer.data.database.DatabaseTest
import com.sorrowblue.comicviewer.data.database.entity.file.FileEntity
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.bookshelf.DeviceStorage
import com.sorrowblue.comicviewer.domain.model.bookshelf.SmbServer
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import com.sorrowblue.comicviewer.domain.model.file.BookFile
import com.sorrowblue.comicviewer.domain.model.file.Folder
import com.sorrowblue.comicviewer.framework.test.MediumTest
import com.sorrowblue.comicviewer.framework.test.MultiplatformAndroidJUnit4
import com.sorrowblue.comicviewer.framework.test.MultiplatformRunWith
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class, InternalDataApi::class)
@MediumTest
@MultiplatformRunWith(MultiplatformAndroidJUnit4::class)
internal class BookshelfRepositoryImplTest : DatabaseTest() {

    @Test
    fun upsertBookshelf_whenNewBookshelf_assignsIdInsertsRootAndReturnsEmptyCacheKeys() = runTest {
        val repository = BookshelfRepositoryImpl(
            dao = database.bookshelfDao(),
            fileDao = database.fileDao(),
            dispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        val bookshelf = DeviceStorage(displayName = "LocalComics")
        val rootFolder = Folder(
            bookshelfId = BookshelfId(),
            name = "Comics",
            parent = "/storage/emulated/0",
            path = "/storage/emulated/0/Comics/",
            size = 0L,
            lastModifier = 100L,
            isHidden = false,
        )

        val result = assertNotNull(repository.upsertBookshelf(bookshelf, rootFolder))

        assertTrue(result.bookshelf.id.value > 0)
        assertEquals("LocalComics", result.bookshelf.displayName)
        assertEquals(emptyList(), result.removedCacheKeys)

        val persistedRoot = assertNotNull(
            database.fileDao().findRootFile(result.bookshelf.id.value)?.toModel(),
        )
        assertEquals(result.bookshelf.id, persistedRoot.bookshelfId)
        assertEquals("", persistedRoot.parent)
        assertEquals("/storage/emulated/0/Comics/", persistedRoot.path)
    }

    @Test
    fun upsertBookshelf_whenSameRootPath_updatesBookshelfAndPreservesChildFiles() = runTest {
        val repository = BookshelfRepositoryImpl(
            dao = database.bookshelfDao(),
            fileDao = database.fileDao(),
            dispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        val initialRoot = Folder(
            bookshelfId = BookshelfId(),
            name = "Comics",
            parent = "/storage",
            path = "/storage/Comics/",
            size = 0L,
            lastModifier = 100L,
            isHidden = false,
        )
        val created = assertNotNull(
            repository.upsertBookshelf(DeviceStorage(displayName = "Original"), initialRoot),
        ).bookshelf

        val child = BookFile(
            bookshelfId = created.id,
            name = "vol1.cbz",
            parent = "/storage/Comics/",
            path = "/storage/Comics/vol1.cbz",
            size = 1024L,
            lastModifier = 200L,
            isHidden = false,
            cacheKey = "thumb-1",
        )
        database.fileDao().upsert(FileEntity.fromModel(child))

        val updated = DeviceStorage(
            id = created.id,
            displayName = "Renamed",
            fileCount = 0,
            isDeleted = false,
        )
        val result = assertNotNull(repository.upsertBookshelf(updated, initialRoot))

        assertEquals("Renamed", result.bookshelf.displayName)
        assertEquals(emptyList(), result.removedCacheKeys)
        assertNotNull(database.fileDao().find(created.id.value, child.path))
    }

    @Test
    fun upsertBookshelf_whenRootPathChanged_deletesOldFilesCollectsNonEmptyKeysAndSavesNewRoot() =
        runTest {
            val repository = BookshelfRepositoryImpl(
                dao = database.bookshelfDao(),
                fileDao = database.fileDao(),
                dispatcher = UnconfinedTestDispatcher(testScheduler),
            )
            val oldRoot = Folder(
                bookshelfId = BookshelfId(),
                name = "OldShare",
                parent = "/",
                path = "/OldShare/",
                size = 0L,
                lastModifier = 100L,
                isHidden = false,
            )
            val server = SmbServer(
                displayName = "NAS",
                host = "192.168.0.10",
                port = 445,
                auth = SmbServer.Auth.Guest,
            )
            val created = assertNotNull(repository.upsertBookshelf(server, oldRoot)).bookshelf

            val cachedChild = BookFile(
                bookshelfId = created.id,
                name = "a.cbz",
                parent = "/OldShare/",
                path = "/OldShare/a.cbz",
                size = 1024L,
                lastModifier = 100L,
                isHidden = false,
                cacheKey = "cache-a",
            )
            val uncachedChild = BookFile(
                bookshelfId = created.id,
                name = "b.cbz",
                parent = "/OldShare/",
                path = "/OldShare/b.cbz",
                size = 2048L,
                lastModifier = 100L,
                isHidden = false,
                cacheKey = "",
            )
            database.fileDao().upsertAll(
                listOf(FileEntity.fromModel(cachedChild), FileEntity.fromModel(uncachedChild)),
            )

            val updatedServer = SmbServer(
                id = created.id,
                displayName = "NAS-Updated",
                host = "192.168.0.11",
                port = 445,
                auth = SmbServer.Auth.Guest,
            )
            val newRoot = Folder(
                bookshelfId = BookshelfId(),
                name = "NewShare",
                parent = "/",
                path = "/NewShare/",
                size = 0L,
                lastModifier = 200L,
                isHidden = false,
            )

            val result = assertNotNull(repository.upsertBookshelf(updatedServer, newRoot))

            assertEquals("NAS-Updated", result.bookshelf.displayName)
            assertEquals(listOf("cache-a"), result.removedCacheKeys)
            assertNull(database.fileDao().find(created.id.value, oldRoot.path))
            assertNull(database.fileDao().find(created.id.value, cachedChild.path))
            assertNull(database.fileDao().find(created.id.value, uncachedChild.path))

            val persistedRoot = assertNotNull(
                database.fileDao().findRootFile(created.id.value)?.toModel(),
            )
            assertEquals("/NewShare/", persistedRoot.path)
            assertEquals("", persistedRoot.parent)
            assertEquals(
                "NAS-Updated",
                database.bookshelfDao().flow(created.id.value).first()?.displayName,
            )
        }
}
