package dev.paperreader.logic.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface ReadLaterDao {
    @Query("SELECT * FROM read_later_entries ORDER BY position, workId")
    suspend fun getAll(): List<ReadLaterEntity>

    @Query("SELECT COUNT(*) FROM read_later_entries WHERE workId = :workId")
    suspend fun countFor(workId: String): Int

    @Query("SELECT COALESCE(MAX(position), -1) FROM read_later_entries")
    suspend fun maxPosition(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: ReadLaterEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(entry: ReadLaterEntity): Long

    @Upsert
    suspend fun upsertAll(entries: List<ReadLaterEntity>)

    @Query("DELETE FROM read_later_entries WHERE workId = :workId")
    suspend fun delete(workId: String): Int
}
