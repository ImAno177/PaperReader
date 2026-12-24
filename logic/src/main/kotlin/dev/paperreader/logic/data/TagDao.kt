package dev.paperreader.logic.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class TagSummaryRow(
    val id: Long,
    val name: String,
    val createdAtEpochMillis: Long,
    val paperCount: Int,
)

data class WorkTagRow(
    val workId: String,
    val name: String,
)

@Dao
interface TagDao {
    @Query(
        """
        SELECT tags.id AS id, tags.name AS name, tags.createdAtEpochMillis AS createdAtEpochMillis,
               COUNT(work_tags.workId) AS paperCount
        FROM tags
        LEFT JOIN work_tags ON work_tags.tagId = tags.id
        GROUP BY tags.id
        ORDER BY tags.nameKey, tags.id
        """,
    )
    fun observeTagSummaries(): Flow<List<TagSummaryRow>>

    @Query(
        "SELECT * FROM tags WHERE id IN (SELECT tagId FROM work_tags WHERE workId = :workId) ORDER BY nameKey, id",
    )
    fun observePaperTags(workId: String): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags WHERE id = :id LIMIT 1")
    suspend fun getTag(id: Long): TagEntity?

    @Query("SELECT * FROM tags WHERE nameKey = :nameKey LIMIT 1")
    suspend fun findTagByKey(nameKey: String): TagEntity?

    @Query("SELECT COUNT(*) FROM work_tags WHERE workId = :workId")
    suspend fun countTagsForWork(workId: String): Int

    @Query("SELECT COUNT(*) FROM work_tags WHERE workId = :workId AND tagId = :tagId")
    suspend fun countWorkTag(workId: String, tagId: Long): Int

    @Query("SELECT * FROM tags WHERE id IN (SELECT tagId FROM work_tags WHERE workId = :workId) ORDER BY nameKey, id")
    suspend fun getTagsForWork(workId: String): List<TagEntity>

    @Query(
        "SELECT work_tags.workId AS workId, tags.name AS name FROM work_tags " +
            "INNER JOIN tags ON tags.id = work_tags.tagId ORDER BY work_tags.workId, tags.nameKey",
    )
    suspend fun getAllWorkTags(): List<WorkTagRow>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTag(tag: TagEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertWorkTags(links: List<WorkTagEntity>)

    @Query("DELETE FROM work_tags WHERE workId = :workId AND tagId = :tagId")
    suspend fun deleteWorkTag(workId: String, tagId: Long): Int

    @Query("UPDATE tags SET name = :name, nameKey = :nameKey WHERE id = :id")
    suspend fun renameTag(id: Long, name: String, nameKey: String): Int

    @Query(
        "INSERT OR IGNORE INTO work_tags (workId, tagId) " +
            "SELECT workId, :targetId FROM work_tags WHERE tagId = :sourceId",
    )
    suspend fun moveWorkTags(sourceId: Long, targetId: Long)

    @Query("DELETE FROM tags WHERE id = :id")
    suspend fun deleteTag(id: Long): Int
}
