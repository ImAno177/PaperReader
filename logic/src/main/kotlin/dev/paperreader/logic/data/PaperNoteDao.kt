package dev.paperreader.logic.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface PaperNoteDao {
    @Query("SELECT * FROM paper_notes")
    suspend fun getAll(): List<PaperNoteEntity>

    @Upsert
    suspend fun upsert(note: PaperNoteEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(note: PaperNoteEntity): Long

    @Query("DELETE FROM paper_notes WHERE workId = :workId")
    suspend fun delete(workId: String): Int
}
