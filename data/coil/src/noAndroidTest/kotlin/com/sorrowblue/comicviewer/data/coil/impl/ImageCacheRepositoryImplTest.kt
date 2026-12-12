/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.coil.impl

import coil3.ColorImage
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.cache.BookImageCacheTarget
import com.sorrowblue.comicviewer.domain.model.common.InternalDataApi
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import okio.FileSystem as OkioFileSystem
import okio.Path
import okio.SYSTEM

@OptIn(InternalDataApi::class)
class ImageCacheRepositoryImplTest {

    private lateinit var cacheDir: Path
    private lateinit var thumbnailDiskCache: DiskCache
    private lateinit var pageDiskCache: DiskCache
    private lateinit var memoryCache: MemoryCache

    @BeforeTest
    fun setUp() {
        cacheDir = OkioFileSystem.SYSTEM_TEMPORARY_DIRECTORY.resolve(
            "image_cache_repo_test_${Random.nextLong().toULong()}",
        )
        thumbnailDiskCache = DiskCache.Builder()
            .directory(cacheDir.resolve("thumb"))
            .build()
        pageDiskCache = DiskCache.Builder()
            .directory(cacheDir.resolve("page"))
            .build()
        memoryCache = MemoryCache.Builder()
            .maxSizeBytes(1024L * 1024L)
            .build()
    }

    @AfterTest
    fun tearDown() {
        thumbnailDiskCache.shutdown()
        pageDiskCache.shutdown()
        memoryCache.clear()
        OkioFileSystem.SYSTEM.deleteRecursively(cacheDir)
    }

    @Test
    fun clearBookImageCachesSingleBookRemovesOnlyTargetDiskAndMemoryCaches() {
        val bookshelfId = BookshelfId(1)
        val targetPath = "/manga/book1.cbz"
        val otherPath = "/manga/book2.cbz"

        val targetDefaultThumb = "book:1:$targetPath"
        val targetCustomThumb = "custom_key_book1"
        val otherThumb = "book:1:$otherPath"

        putDiskEntry(thumbnailDiskCache, targetDefaultThumb)
        putDiskEntry(thumbnailDiskCache, targetCustomThumb)
        putDiskEntry(thumbnailDiskCache, otherThumb)

        putDiskEntry(pageDiskCache, "id:1,path:$targetPath,index:0")
        putDiskEntry(pageDiskCache, "id:1,path:$targetPath,index:1")
        putDiskEntry(pageDiskCache, "id:1,path:$otherPath,index:0")

        val dummyImage = ColorImage()
        memoryCache[MemoryCache.Key(targetDefaultThumb)] = MemoryCache.Value(dummyImage)
        memoryCache[MemoryCache.Key(targetCustomThumb)] = MemoryCache.Value(dummyImage)
        memoryCache[MemoryCache.Key(otherThumb)] = MemoryCache.Value(dummyImage)
        memoryCache[MemoryCache.Key("folder:1:/manga")] = MemoryCache.Value(dummyImage)
        memoryCache[MemoryCache.Key("folder:2:/manga")] = MemoryCache.Value(dummyImage)
        memoryCache[MemoryCache.Key("collection:10")] = MemoryCache.Value(dummyImage)
        memoryCache[MemoryCache.Key("id:1,path:$targetPath,size:100,mtime:200,index:0")] =
            MemoryCache.Value(dummyImage)
        memoryCache[MemoryCache.Key("id:1,path:$otherPath,size:100,mtime:200,index:0")] =
            MemoryCache.Value(dummyImage)
        memoryCache[MemoryCache.Key("id:2,path:$targetPath,size:100,mtime:200,index:0")] =
            MemoryCache.Value(dummyImage)

        clearBookImageCaches(
            bookshelfId = bookshelfId,
            targets = listOf(
                BookImageCacheTarget(
                    bookshelfId = bookshelfId,
                    path = targetPath,
                    cacheKey = targetCustomThumb,
                    totalPageCount = 2,
                ),
            ),
            thumbnailDiskCache = thumbnailDiskCache,
            pageDiskCache = pageDiskCache,
            memoryCache = memoryCache,
        )

        assertDiskMissing(thumbnailDiskCache, targetDefaultThumb)
        assertDiskMissing(thumbnailDiskCache, targetCustomThumb)
        assertDiskPresent(thumbnailDiskCache, otherThumb)

        assertDiskMissing(pageDiskCache, "id:1,path:$targetPath,index:0")
        assertDiskMissing(pageDiskCache, "id:1,path:$targetPath,index:1")
        assertDiskPresent(pageDiskCache, "id:1,path:$otherPath,index:0")

        assertNull(memoryCache[MemoryCache.Key(targetDefaultThumb)])
        assertNull(memoryCache[MemoryCache.Key(targetCustomThumb)])
        assertNotNull(memoryCache[MemoryCache.Key(otherThumb)])
        assertNull(memoryCache[MemoryCache.Key("folder:1:/manga")])
        assertNotNull(memoryCache[MemoryCache.Key("folder:2:/manga")])
        assertNull(memoryCache[MemoryCache.Key("collection:10")])
        assertNull(
            memoryCache[MemoryCache.Key("id:1,path:$targetPath,size:100,mtime:200,index:0")],
        )
        assertNotNull(
            memoryCache[MemoryCache.Key("id:1,path:$otherPath,size:100,mtime:200,index:0")],
        )
        assertNotNull(
            memoryCache[MemoryCache.Key("id:2,path:$targetPath,size:100,mtime:200,index:0")],
        )
    }

    @Test
    fun clearBookImageCachesMultipleBooksRemovesAllTargetsAndKeepsUnrelated() {
        val bookshelfId = BookshelfId(3)
        val pathA = "/folder/a.cbz"
        val pathB = "/folder/sub/b.cbz"
        val pathC = "/other/c.cbz"

        putDiskEntry(thumbnailDiskCache, "book:3:$pathA")
        putDiskEntry(thumbnailDiskCache, "book:3:$pathB")
        putDiskEntry(thumbnailDiskCache, "book:3:$pathC")

        putDiskEntry(pageDiskCache, "id:3,path:$pathA,index:0")
        putDiskEntry(pageDiskCache, "id:3,path:$pathB,index:0")
        putDiskEntry(pageDiskCache, "id:3,path:$pathB,index:1")
        putDiskEntry(pageDiskCache, "id:3,path:$pathC,index:0")

        clearBookImageCaches(
            bookshelfId = bookshelfId,
            targets = listOf(
                BookImageCacheTarget(bookshelfId, pathA, totalPageCount = 1),
                BookImageCacheTarget(bookshelfId, pathB, totalPageCount = 2),
            ),
            thumbnailDiskCache = thumbnailDiskCache,
            pageDiskCache = pageDiskCache,
            memoryCache = memoryCache,
        )

        assertDiskMissing(thumbnailDiskCache, "book:3:$pathA")
        assertDiskMissing(thumbnailDiskCache, "book:3:$pathB")
        assertDiskPresent(thumbnailDiskCache, "book:3:$pathC")

        assertDiskMissing(pageDiskCache, "id:3,path:$pathA,index:0")
        assertDiskMissing(pageDiskCache, "id:3,path:$pathB,index:0")
        assertDiskMissing(pageDiskCache, "id:3,path:$pathB,index:1")
        assertDiskPresent(pageDiskCache, "id:3,path:$pathC,index:0")
    }

    @Test
    fun clearBookImageCachesEmptyTargetsDoesNothing() {
        val bookshelfId = BookshelfId(1)
        putDiskEntry(thumbnailDiskCache, "book:1:/keep.cbz")
        putDiskEntry(pageDiskCache, "id:1,path:/keep.cbz,index:0")
        val dummyImage = ColorImage()
        memoryCache[MemoryCache.Key("folder:1:/")] = MemoryCache.Value(dummyImage)

        clearBookImageCaches(
            bookshelfId = bookshelfId,
            targets = emptyList(),
            thumbnailDiskCache = thumbnailDiskCache,
            pageDiskCache = pageDiskCache,
            memoryCache = memoryCache,
        )

        assertDiskPresent(thumbnailDiskCache, "book:1:/keep.cbz")
        assertDiskPresent(pageDiskCache, "id:1,path:/keep.cbz,index:0")
        assertNotNull(memoryCache[MemoryCache.Key("folder:1:/")])
    }

    private fun putDiskEntry(cache: DiskCache, key: String) {
        val editor = checkNotNull(cache.openEditor(key))
        cache.fileSystem.write(editor.data) {
            writeUtf8("data-$key")
        }
        editor.commit()
    }

    private fun assertDiskPresent(cache: DiskCache, key: String) {
        val snapshot = cache.openSnapshot(key)
        assertNotNull(snapshot, "Expected disk cache entry for $key")
        snapshot.close()
    }

    private fun assertDiskMissing(cache: DiskCache, key: String) {
        val snapshot = cache.openSnapshot(key)
        assertNull(snapshot, "Expected disk cache entry to be removed for $key")
    }
}
