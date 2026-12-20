package dev.paperreader.logic.data

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingDayDao {
    @Query(
        """
        INSERT INTO reading_days (epochDay, durationMillis)
        VALUES (:epochDay, :durationMillis)
        ON CONFLICT(epochDay) DO UPDATE SET
            durationMillis = durationMillis + :durationMillis
        """,
    )
    suspend fun addDuration(epochDay: Long, durationMillis: Long)

    @Query(
        """
        SELECT * FROM reading_days
        WHERE epochDay >= :fromEpochDay
        ORDER BY epochDay
        """,
    )
    fun observeDays(fromEpochDay: Long): Flow<List<ReadingDayEntity>>
}
