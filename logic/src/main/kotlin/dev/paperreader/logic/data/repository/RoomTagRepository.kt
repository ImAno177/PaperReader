package dev.paperreader.logic.data.repository

import androidx.room.withTransaction
import dev.paperreader.logic.data.LibraryDatabase
import dev.paperreader.logic.data.TagEntity
import dev.paperreader.logic.data.WorkTagEntity
import dev.paperreader.logic.data.toDomain
import dev.paperreader.logic.domain.MAX_TAGS_PER_PAPER
import dev.paperreader.logic.domain.PaperTag
import dev.paperreader.logic.domain.TagId
import dev.paperreader.logic.domain.TagSummary
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.normalizeTagName
import dev.paperreader.logic.domain.repository.AddPaperTagResult
import dev.paperreader.logic.domain.repository.DeleteTagResult
import dev.paperreader.logic.domain.repository.RemovePaperTagResult
import dev.paperreader.logic.domain.repository.RenameTagResult
import dev.paperreader.logic.domain.repository.TagRepository
import dev.paperreader.logic.domain.tagNameKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant

internal class RoomTagRepository(
    private val database: LibraryDatabase,
    private val clock: Clock = Clock.systemUTC(),
) : TagRepository {
    private val dao = database.tagDao()
    private val libraryDao = database.libraryDao()

    override val summaries: Flow<List<TagSummary>> =
        dao.observeTagSummaries()
            .map { rows ->
                rows.map { row ->
                    TagSummary(
                        tag = PaperTag(
                            id = TagId(row.id),
                            name = row.name,
                            createdAt = Instant.ofEpochMilli(row.createdAtEpochMillis),
                        ),
                        paperCount = row.paperCount,
                    )
                }
            }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)

    override fun observePaperTags(workId: WorkId): Flow<List<PaperTag>> =
        dao.observePaperTags(workId.value)
            .map { rows -> rows.map(TagEntity::toDomain) }
            .distinctUntilChanged()

    override suspend fun addToPaper(workId: WorkId, name: String): AddPaperTagResult {
        val normalized = normalizeTagName(name) ?: return AddPaperTagResult.InvalidName
        val key = tagNameKey(normalized)
        return database.withTransaction {
            if (libraryDao.getWork(workId.value) == null) return@withTransaction AddPaperTagResult.PaperNotFound
            val existing = dao.findTagByKey(key)
            if (existing != null && dao.countWorkTag(workId.value, existing.id) > 0) {
                return@withTransaction AddPaperTagResult.AlreadyAttached(existing.toDomain())
            }
            if (dao.countTagsForWork(workId.value) >= MAX_TAGS_PER_PAPER) {
                return@withTransaction AddPaperTagResult.LimitReached
            }
            val tag = existing ?: run {
                val entity = TagEntity(
                    name = normalized,
                    nameKey = key,
                    createdAtEpochMillis = clock.millis(),
                )
                entity.copy(id = dao.insertTag(entity))
            }
            dao.insertWorkTags(listOf(WorkTagEntity(workId.value, tag.id)))
            AddPaperTagResult.Added(tag.toDomain())
        }
    }

    override suspend fun removeFromPaper(workId: WorkId, tagId: TagId): RemovePaperTagResult =
        database.withTransaction {
            if (dao.deleteWorkTag(workId.value, tagId.value) == 1) {
                RemovePaperTagResult.Removed
            } else {
                RemovePaperTagResult.NotFound
            }
        }

    override suspend fun rename(id: TagId, name: String): RenameTagResult {
        val normalized = normalizeTagName(name) ?: return RenameTagResult.InvalidName
        val key = tagNameKey(normalized)
        return database.withTransaction {
            val current = dao.getTag(id.value) ?: return@withTransaction RenameTagResult.NotFound
            val duplicate = dao.findTagByKey(key)
            if (duplicate != null && duplicate.id != current.id) {
                dao.moveWorkTags(sourceId = current.id, targetId = duplicate.id)
                check(dao.deleteTag(current.id) == 1) { "Tag disappeared during merge" }
                check(dao.renameTag(duplicate.id, normalized, key) == 1) { "Tag disappeared during merge" }
                RenameTagResult.Merged(duplicate.copy(name = normalized, nameKey = key).toDomain())
            } else {
                check(dao.renameTag(current.id, normalized, key) == 1) { "Tag disappeared during rename" }
                RenameTagResult.Renamed(current.copy(name = normalized, nameKey = key).toDomain())
            }
        }
    }

    override suspend fun delete(id: TagId): DeleteTagResult = database.withTransaction {
        if (dao.deleteTag(id.value) == 1) DeleteTagResult.Deleted else DeleteTagResult.NotFound
    }
}
