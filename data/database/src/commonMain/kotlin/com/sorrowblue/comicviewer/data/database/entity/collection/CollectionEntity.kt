/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.data.database.entity.collection

import androidx.room3.ColumnInfo
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import com.sorrowblue.comicviewer.data.database.entity.bookshelf.BookshelfEntity
import com.sorrowblue.comicviewer.domain.model.bookshelf.BookshelfId
import com.sorrowblue.comicviewer.domain.model.collection.BasicCollection
import com.sorrowblue.comicviewer.domain.model.collection.Collection
import com.sorrowblue.comicviewer.domain.model.collection.CollectionId
import com.sorrowblue.comicviewer.domain.model.collection.SmartCollection
import com.sorrowblue.comicviewer.domain.model.search.SearchCondition
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.format.char
import kotlinx.datetime.toInstant

@Entity(
    tableName = "collection",
    foreignKeys = [
        ForeignKey(
            entity = BookshelfEntity::class,
            parentColumns = [BookshelfEntity.ID],
            childColumns = [CollectionEntity.BookshelfId],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(CollectionEntity.BookshelfId)],
)
internal data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: CollectionId,
    val name: String,
    val type: Type,
    @ColumnInfo(BookshelfId) val bookshelfId: BookshelfId?,
    @Embedded val searchCondition: SearchConditionEntity?,
    @ColumnInfo("created_at", defaultValue = "CURRENT_TIMESTAMP") val createdAt: String,
    @ColumnInfo("updated_at", defaultValue = "CURRENT_TIMESTAMP") val updatedAt: String,
) {
    enum class Type {
        Smart,
        Basic,
    }

    fun toModel(count: Int): Collection = when (type) {
        Type.Smart -> SmartCollection(
            id = id,
            name = name,
            bookshelfId = bookshelfId,
            searchCondition = searchCondition?.toModel() ?: SearchCondition(),
            count = count,
            createdAt = parseSqliteTimestamp(createdAt),
            updatedAt = parseSqliteTimestamp(updatedAt),
        )

        Type.Basic -> BasicCollection(
            id = id,
            name = name,
            count = count,
            createdAt = parseSqliteTimestamp(createdAt),
            updatedAt = parseSqliteTimestamp(updatedAt),
        )
    }

    companion object {
        const val ID = "id"
        const val BookshelfId = "bookshelf_id"

        fun fromModel(model: Collection): CollectionEntity = when (model) {
            is BasicCollection -> CollectionEntity(
                id = model.id,
                name = model.name,
                type = Type.Basic,
                bookshelfId = null,
                searchCondition = null,
                createdAt = "",
                updatedAt = "",
            )

            is SmartCollection -> CollectionEntity(
                id = model.id,
                name = model.name,
                type = Type.Smart,
                bookshelfId = model.bookshelfId,
                searchCondition = SearchConditionEntity.fromModel(model.searchCondition),
                createdAt = "",
                updatedAt = "",
            )
        }

        // YYYY-MM-DD HH:MM:SS (SQLite CURRENT_TIMESTAMP is always UTC)
        private val SQLITE_DATETIME_FORMAT = LocalDateTime.Format {
            year()
            char('-')
            monthNumber()
            char('-')
            day()
            char(' ')
            hour()
            char(':')
            minute()
            char(':')
            second()
        }

        private fun parseSqliteTimestamp(value: String): Instant =
            LocalDateTime.parse(value, SQLITE_DATETIME_FORMAT).toInstant(UtcOffset.ZERO)
    }
}
