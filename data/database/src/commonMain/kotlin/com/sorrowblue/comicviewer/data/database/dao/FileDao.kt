/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.database.dao

import androidx.paging.PagingSource
import androidx.room3.Dao
import androidx.room3.DaoReturnTypeConverters
import androidx.room3.Delete
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.RawQuery
import androidx.room3.RoomRawQuery
import androidx.room3.Transaction
import androidx.room3.Update
import androidx.room3.Upsert
import androidx.room3.paging.PagingSourceDaoReturnTypeConverter
import com.sorrowblue.comicviewer.data.database.entity.bookshelf.BookshelfIdCacheKey
import com.sorrowblue.comicviewer.data.database.entity.download.DownloadTaskEntity
import com.sorrowblue.comicviewer.data.database.entity.file.FileEntity
import com.sorrowblue.comicviewer.data.database.entity.file.QueryFileWithCountEntity
import com.sorrowblue.comicviewer.data.database.entity.file.UpdateFileEntityMinimum
import com.sorrowblue.comicviewer.data.database.entity.file.UpdateFileEntityMinimumWithSortIndex
import com.sorrowblue.comicviewer.data.database.entity.file.UpdateFileEntityMinimumWithSortIndexWithoutFileType
import com.sorrowblue.comicviewer.data.database.entity.file.UpdateFileHistoryEntity
import com.sorrowblue.comicviewer.data.database.entity.file.UpdateFileInfoEntity
import com.sorrowblue.comicviewer.data.database.entity.file.UpdateFileTypeInfoEntity
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.search.SearchCondition
import com.sorrowblue.comicviewer.domain.model.settings.folder.SortType
import kotlinx.coroutines.flow.Flow

@Dao
@DaoReturnTypeConverters(PagingSourceDaoReturnTypeConverter::class)
internal interface FileDao {
    @IgnorableReturnValue
    @Upsert
    suspend fun upsert(fileEntity: FileEntity): Long

    @IgnorableReturnValue
    @Upsert
    suspend fun upsertAll(fileEntity: List<FileEntity>): List<Long>

    @IgnorableReturnValue
    @Update(entity = FileEntity::class, onConflict = OnConflictStrategy.REPLACE)
    suspend fun updateHistory(updateFileHistoryEntity: UpdateFileHistoryEntity): Int

    @Update(entity = FileEntity::class, onConflict = OnConflictStrategy.REPLACE)
    suspend fun updateInfo(updateFileInfoEntity: UpdateFileInfoEntity)

    @Update(entity = FileEntity::class, onConflict = OnConflictStrategy.REPLACE)
    suspend fun updateFileType(updateFileTypeInfoEntity: UpdateFileTypeInfoEntity)

    @IgnorableReturnValue
    @Update(entity = FileEntity::class, onConflict = OnConflictStrategy.REPLACE)
    suspend fun updateSimple(entity: UpdateFileEntityMinimum): Int

    @Update(entity = FileEntity::class, onConflict = OnConflictStrategy.REPLACE)
    suspend fun updateSimple(list: List<UpdateFileEntityMinimumWithSortIndex>)

    @Update(entity = FileEntity::class, onConflict = OnConflictStrategy.REPLACE)
    suspend fun updateSimple2(list: List<UpdateFileEntityMinimumWithSortIndexWithoutFileType>)

    @Transaction
    suspend fun updateSimpleGet(entity: UpdateFileEntityMinimum): QueryFileWithCountEntity? {
        updateSimple(entity)
        if (entity.fileEntityType == FileEntity.Type.FOLDER) {
            clearFolderBookInfo(entity.bookshelfId.value, entity.path)
        }
        return find(entity.bookshelfId.value, entity.path)
    }

    @Transaction
    suspend fun updateSame(
        entity: FileEntity,
        entityList: List<FileEntity>,
        preserveImageFolder: Boolean = false,
    ) {
        // リモートになくてDBにある項目：削除対象
        val deleteFileData = findByNotPaths(
            entity.bookshelfId,
            entity.path,
            entityList.map { it.path },
        )
        // DBから削除
        deleteAll(deleteFileData)

        // existsFiles DBにある項目：更新対象
        // noExistsFiles DBにない項目：挿入対象
        val existingPaths = findPathsByParent(entity.bookshelfId, entity.path).toSet()
        (val existsFiles = first, val noExistsFiles = second) = entityList.partition {
            it.path in existingPaths
        }

        // DBにない項目を挿入
        upsertAll(noExistsFiles)

        // DBにファイルを更新
        // ファイルサイズ、更新日時、タイプ ソート、インデックス
        if (preserveImageFolder) {
            (val folder = first, val file = second) = existsFiles.partition {
                it.fileType == FileEntity.Type.FOLDER
            }
            updateSimple2(
                folder.map(
                    UpdateFileEntityMinimumWithSortIndexWithoutFileType.Companion::fromFileEntity,
                ),
            )
            updateSimple(file.map(UpdateFileEntityMinimumWithSortIndex.Companion::fromFileEntity))
        } else {
            updateSimple(
                existsFiles.map(UpdateFileEntityMinimumWithSortIndex.Companion::fromFileEntity),
            )
            clearFolderBookInfoByParent(entity.bookshelfId, entity.path)
        }
    }

    @Query(
        "UPDATE file SET cache_key = '', total_page_count = 0 WHERE bookshelf_id = :bookshelfId AND path = :path AND (cache_key != '' OR total_page_count != 0)",
    )
    suspend fun clearFolderBookInfo(bookshelfId: Int, path: String)

    @Query(
        "UPDATE file SET cache_key = '', total_page_count = 0 WHERE bookshelf_id = :bookshelfId AND parent = :parent AND file_type = 'FOLDER' AND (cache_key != '' OR total_page_count != 0)",
    )
    suspend fun clearFolderBookInfoByParent(bookshelfId: Int, parent: String)

    @Query(
        "UPDATE file SET file_type = 'FOLDER', file_type_order = :folderOrder, cache_key = '', total_page_count = 0 WHERE file_type = 'IMAGE_FOLDER'",
    )
    suspend fun resetImageFolders(folderOrder: Int = FileEntity.Type.FOLDER.order)

    @Delete
    suspend fun deleteAll(list: List<FileEntity>)

    @Query(
        """
        SELECT
          *,
          CASE
            WHEN file_type = 'FOLDER' then (SELECT COUNT(f1.path) FROM file f1 WHERE f1.bookshelf_id = file.bookshelf_id AND f1.parent = file.path)
            else 0
          END count
        FROM
          file
        WHERE
          bookshelf_id = :bookshelfId AND path = :path""",
    )
    suspend fun find(bookshelfId: Int, path: String): QueryFileWithCountEntity?

    @Query(
        """
        SELECT
          *,
          CASE
            WHEN file_type = 'FOLDER' then (SELECT COUNT(f1.path) FROM file f1 WHERE f1.bookshelf_id = file.bookshelf_id AND f1.parent = file.path)
            else 0
          END count
        FROM
          file
        WHERE
          bookshelf_id = :bookshelfId AND path = :path""",
    )
    fun flow(bookshelfId: Int, path: String): Flow<QueryFileWithCountEntity?>

    @Query(
        "SELECT * FROM file WHERE bookshelf_id = :id AND parent = :parent AND path NOT IN (:paths)",
    )
    suspend fun findByNotPaths(id: Int, parent: String, paths: List<String>): List<FileEntity>

    @Query("SELECT path FROM file WHERE bookshelf_id = :id AND parent = :parent")
    suspend fun findPathsByParent(id: Int, parent: String): List<String>

    @RawQuery(observedEntities = [FileEntity::class])
    fun flowPrevNextFile(supportSQLiteQuery: RoomRawQuery): Flow<List<FileEntity>>

    @RawQuery(observedEntities = [FileEntity::class, DownloadTaskEntity::class])
    fun flowPrevNextFileObservingDownloads(supportSQLiteQuery: RoomRawQuery): Flow<List<FileEntity>>

    @RawQuery(observedEntities = [FileEntity::class])
    fun pagingSourceFileSearch(query: RoomRawQuery): PagingSource<Int, QueryFileWithCountEntity>

    @RawQuery(observedEntities = [FileEntity::class, DownloadTaskEntity::class])
    fun pagingSourceFileSearchObservingDownloads(
        query: RoomRawQuery,
    ): PagingSource<Int, QueryFileWithCountEntity>

    @RawQuery(observedEntities = [FileEntity::class])
    suspend fun bookshelfIdCacheKey(query: RoomRawQuery): List<BookshelfIdCacheKey>

    @Query(
        """SELECT cache_key FROM file WHERE bookshelf_id = :bookshelfId AND parent LIKE :parent AND file_type != 'FOLDER' AND cache_key != '' ORDER BY parent, sort_index LIMIT :limit""",
    )
    suspend fun findCacheKeyOrderSortIndex(
        bookshelfId: Int,
        parent: String,
        limit: Int,
    ): List<String>

    @Query(
        """SELECT cache_key FROM file WHERE bookshelf_id = :bookshelfId AND parent LIKE :parent AND file_type != 'FOLDER' AND cache_key != '' ORDER BY last_modified DESC LIMIT :limit""",
    )
    suspend fun findCacheKeyOrderLastModified(
        bookshelfId: Int,
        parent: String,
        limit: Int,
    ): List<String>

    @Query(
        """SELECT cache_key FROM file WHERE bookshelf_id = :bookshelfId AND parent LIKE :parent AND file_type != 'FOLDER' AND cache_key != '' ORDER BY last_read DESC LIMIT :limit""",
    )
    suspend fun findCacheKeysOrderLastRead(
        bookshelfId: Int,
        parent: String,
        limit: Int,
    ): List<String>

    @Query("UPDATE file SET cache_key = '' WHERE cache_key = :cacheKey")
    suspend fun deleteCacheKeyBy(cacheKey: String)

    @Query("UPDATE file SET cache_key = '' WHERE bookshelf_id = :bookshelfId AND cache_key != ''")
    suspend fun updateCacheKeyToEmpty(bookshelfId: Int)

    @Query(
        "UPDATE file SET cache_key = '' WHERE bookshelf_id = :bookshelfId AND path = :path AND cache_key != ''",
    )
    suspend fun updateCacheKeyToEmpty(bookshelfId: Int, path: String)

    @Query(
        "UPDATE file SET cache_key = '' WHERE bookshelf_id = :bookshelfId AND parent = :parent AND file_type != 'FOLDER' AND cache_key != ''",
    )
    suspend fun updateCacheKeysToEmptyByParent(bookshelfId: Int, parent: String)

    @Query(
        "UPDATE file SET cache_key = '' WHERE bookshelf_id = :bookshelfId AND parent IN (:parents) AND file_type != 'FOLDER' AND cache_key != ''",
    )
    suspend fun updateCacheKeysToEmptyByParents(bookshelfId: Int, parents: List<String>)

    @Query(
        "SELECT * FROM file WHERE bookshelf_id = :bookshelfId AND parent = :parent AND file_type != 'FOLDER'",
    )
    suspend fun findBooksByParent(bookshelfId: Int, parent: String): List<FileEntity>

    @Query(
        """
        WITH RECURSIVE folder_tree(path) AS (
          SELECT :parent
          UNION
          SELECT f.path FROM file f
          INNER JOIN folder_tree ft ON f.parent = ft.path
          WHERE f.bookshelf_id = :bookshelfId AND f.file_type = 'FOLDER'
        )
        SELECT * FROM file
        WHERE bookshelf_id = :bookshelfId
          AND file_type != 'FOLDER'
          AND parent IN (SELECT path FROM folder_tree)
        """,
    )
    suspend fun findBooksRecursively(bookshelfId: Int, parent: String): List<FileEntity>

    @Query(
        """
        WITH RECURSIVE folder_tree(path) AS (
          SELECT :parent
          UNION
          SELECT f.path FROM file f
          INNER JOIN folder_tree ft ON f.parent = ft.path
          WHERE f.bookshelf_id = :bookshelfId AND f.file_type = 'FOLDER'
        )
        SELECT path FROM folder_tree
        """,
    )
    suspend fun findDescendantFolderPaths(bookshelfId: Int, parent: String): List<String>

    @Transaction
    suspend fun updateCacheKeysToEmptyRecursively(bookshelfId: Int, parent: String) {
        findDescendantFolderPaths(bookshelfId, parent)
            .chunked(SqlBindChunkSize)
            .forEach { parents ->
                updateCacheKeysToEmptyByParents(bookshelfId, parents)
            }
    }

    @Query("SELECT * FROM file WHERE bookshelf_id = :bookshelfId AND parent = ''")
    suspend fun findRootFile(bookshelfId: Int): FileEntity?

    @Query(
        "SELECT * FROM file WHERE file_type != 'FOLDER' AND last_read != 0 ORDER BY last_read DESC",
    )
    fun pagingSourceHistory(): PagingSource<Int, FileEntity>

    /**
     * Get all files (excluding folders) for a specific bookshelf as a
     * PagingSource.
     *
     * @param bookshelfId The ID of the bookshelf.
     * @return PagingSource for FileEntity.
     */
    @Query("SELECT * FROM file WHERE bookshelf_id = :bookshelfId AND file_type != 'FOLDER'")
    fun pagingSourceFileOnBookshelf(bookshelfId: Int): PagingSource<Int, FileEntity>

    @Query(
        "SELECT * FROM file WHERE file_type != 'FOLDER' AND last_read != 0 ORDER BY last_read DESC LIMIT 1",
    )
    fun lastHistory(): Flow<FileEntity?>

    @Query("DELETE FROM file WHERE bookshelf_id = :id")
    suspend fun deleteAll(id: Int)

    @Query("SELECT cache_key FROM file WHERE bookshelf_id = :id")
    suspend fun cacheKeyList(id: Int): List<String>

    @Query(
        "SELECT * FROM file WHERE bookshelf_id = :id AND file_type = 'FILE' ORDER BY path LIMIT :limit OFFSET :offset",
    )
    fun fileList(id: Int, limit: Int, offset: Long): Flow<List<FileEntity>>

    @Query("SELECT Count(*) FROM file WHERE bookshelf_id = :id AND file_type = 'FILE'")
    fun count(id: Int): Flow<Long>

    @Query("UPDATE file SET last_read = 0, last_read_page = 0")
    suspend fun deleteAllHistory()
}

internal fun FileDao.pagingSourceFileSearch(
    bookshelfId: BookshelfId?,
    searchCondition: SearchCondition,
    excludeFolder: Boolean = false,
): PagingSource<Int, QueryFileWithCountEntity> {
    val bindArgs = mutableListOf<Any>()
    val selectionStr = buildList {
        if (bookshelfId != null) {
            add("bookshelf_id = :bookshelfId")
            bindArgs += bookshelfId.value
        }
        if (excludeFolder) {
            add("file_type != 'FOLDER'")
        }
        addSearchConditionClauses(searchCondition, bindArgs)
    }
    val orderBy = searchCondition.sortType.toOrderByClause()
    val query = roomRawQuery(
        """
        SELECT
          *,
          CASE
            WHEN file_type = 'FOLDER' then (SELECT COUNT(f1.path) FROM file f1 WHERE f1.bookshelf_id = file.bookshelf_id AND f1.parent = file.path)
            else 0
          END count
        FROM
          file
        WHERE
          ${selectionStr.joinToString(" AND ")}
        ORDER BY
          $orderBy
        """.trimIndent(),
        bindArgs,
    )
    return if (searchCondition.downloadedOnly) {
        pagingSourceFileSearchObservingDownloads(query)
    } else {
        pagingSourceFileSearch(query)
    }
}

internal suspend fun FileDao.bookshelfIdCacheKey(
    bookshelfId: BookshelfId?,
    searchCondition: SearchCondition,
    limit: Int,
): List<BookshelfIdCacheKey> {
    val bindArgs = mutableListOf<Any>()
    val selectionStr = buildList {
        add("cache_key != ''")
        add("file_type != 'FOLDER'")
        if (bookshelfId != null) {
            add("bookshelf_id = :bookshelfId")
            bindArgs += bookshelfId.value
        }
        addSearchConditionClauses(searchCondition, bindArgs)
    }
    val orderBy = searchCondition.sortType.toOrderByClause()
    bindArgs += limit
    val query = roomRawQuery(
        """
        SELECT
          bookshelf_id,
          cache_key
        FROM
          file
        WHERE
          ${selectionStr.joinToString(" AND ")}
        ORDER BY
          $orderBy
        LIMIT :limit
        """.trimIndent(),
        bindArgs,
    )
    return bookshelfIdCacheKey(query)
}

internal fun FileDao.flowPrevNextFile(
    bookshelfId: BookshelfId,
    path: String,
    searchCondition: SearchCondition,
    isNext: Boolean,
    sortType: SortType,
): Flow<List<FileEntity>> {
    val column = when (sortType) {
        is Name -> "sort_index"
        is Date -> "last_modified"
        is Size -> "size"
    }

    val op =
        if ((isNext && sortType.isAsc) || (!isNext && !sortType.isAsc)) ">" else "<"
    val order =
        if ((isNext && sortType.isAsc) || (!isNext && !sortType.isAsc)) "ASC" else "DESC"

    val bindArgs = mutableListOf<Any>()
    bindArgs += bookshelfId.value
    bindArgs += path

    val selectionStr = buildList {
        add("bookshelf_id = c_bookshelf_id")
        add("file_type != 'FOLDER'")
        add("path != c_path")
        add(
            "($column $op c_$column OR ($column = c_$column AND sort_index $op c_sort_index) OR ($column = c_$column AND sort_index = c_sort_index AND path $op c_path))",
        )
        addSearchConditionClauses(searchCondition, bindArgs)
    }

    val query = roomRawQuery(
        """
        SELECT
          *
        FROM
          file
        , (
          SELECT
            bookshelf_id c_bookshelf_id, path c_path, sort_index c_sort_index, $column c_$column
          FROM
            file
          WHERE
            bookshelf_id = :bookshelf_id AND path = :path
        )
        WHERE
          ${selectionStr.joinToString(" AND ")}
        ORDER BY
          $column $order, sort_index $order, path $order
        LIMIT 1
        ;
        """.trimIndent(),
        bindArgs,
    )
    return if (searchCondition.downloadedOnly) {
        flowPrevNextFileObservingDownloads(query)
    } else {
        flowPrevNextFile(query)
    }
}

private fun MutableList<String>.addSearchConditionClauses(
    searchCondition: SearchCondition,
    bindArgs: MutableList<Any>,
) {
    if (!searchCondition.showHidden) {
        add("hidden = :hidden")
        add("name NOT LIKE '.%'")
        bindArgs += false
    }

    when (val range = searchCondition.range) {
        is InFolder -> {
            add("parent = :parent")
            bindArgs += range.parent
        }

        is SubFolder -> {
            add("parent LIKE :parent")
            bindArgs += "${range.parent}%"
        }

        Bookshelf -> {
            add("parent != ''")
        }
    }

    if (searchCondition.query.isNotEmpty()) {
        add("name LIKE :q")
        bindArgs += "%${searchCondition.query}%"
    }

    if (searchCondition.downloadedOnly) {
        add(
            """
            (
              (file.file_type != 'FOLDER' AND EXISTS (
                SELECT 1 FROM download_task dt
                WHERE dt.bookshelf_id = file.bookshelf_id
                  AND dt.file_path = file.path
                  AND dt.status = 'COMPLETED'
              ))
              OR
              (file.file_type = 'FOLDER' AND EXISTS (
                SELECT 1 FROM download_task dt
                WHERE dt.bookshelf_id = file.bookshelf_id
                  AND dt.status = 'COMPLETED'
                  AND (
                    SUBSTR(dt.file_path, 1, LENGTH(RTRIM(file.path, '/\')) + 1) = RTRIM(file.path, '/\') || '/'
                    OR SUBSTR(dt.file_path, 1, LENGTH(RTRIM(file.path, '/\')) + 1) = RTRIM(file.path, '/\') || '\'
                  )
              ))
            )
            """.trimIndent(),
        )
    }

    when (searchCondition.period) {
        None -> Unit

        Hour24 -> add(
            "last_modified > strftime('%s000', datetime('now', '-24 hours'))",
        )

        Week1 -> add(
            "last_modified > strftime('%s000', datetime('now', '-7 days'))",
        )

        Month1 -> add(
            "last_modified > strftime('%s000', datetime('now', '-1 months'))",
        )
    }
}

private fun SortType.toOrderByClause(): String {
    val sortStr = if (isAsc) "ASC" else "DESC"
    return when (this) {
        is Name -> "file_type_order $sortStr, sort_index $sortStr"
        is Date -> "file_type_order $sortStr, last_modified $sortStr, sort_index $sortStr"
        is Size -> "file_type_order $sortStr, size $sortStr, sort_index $sortStr"
    }
}

private fun roomRawQuery(sql: String, bindArgs: List<Any>): RoomRawQuery =
    RoomRawQuery(sql) { statement ->
        bindArgs.forEachIndexed { index, any ->
            when (any) {
                is Int -> statement.bindInt(index + 1, any)
                is Long -> statement.bindLong(index + 1, any)
                is String -> statement.bindText(index + 1, any)
                is Boolean -> statement.bindBoolean(index + 1, any)
            }
        }
    }

private const val SqlBindChunkSize = 500
