package dev.paperreader.logic.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "paper_notes",
    foreignKeys = [
        ForeignKey(
            entity = WorkEntity::class,
            parentColumns = ["id"],
            childColumns = ["workId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class PaperNoteEntity(
    @PrimaryKey val workId: String,
    val body: String,
    val updatedAtEpochMillis: Long,
)

@Entity(
    tableName = "read_later_entries",
    foreignKeys = [
        ForeignKey(
            entity = WorkEntity::class,
            parentColumns = ["id"],
            childColumns = ["workId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["position"])],
)
data class ReadLaterEntity(
    @PrimaryKey val workId: String,
    val position: Int,
    val addedAtEpochMillis: Long,
)
