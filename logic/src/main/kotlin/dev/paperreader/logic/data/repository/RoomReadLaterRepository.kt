package dev.paperreader.logic.data.repository

import androidx.room.withTransaction
import dev.paperreader.logic.data.LibraryDatabase
import dev.paperreader.logic.data.ReadLaterEntity
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.repository.AddToReadLaterResult
import dev.paperreader.logic.domain.repository.MoveReadLaterResult
import dev.paperreader.logic.domain.repository.ReadLaterDirection
import dev.paperreader.logic.domain.repository.ReadLaterRepository
import dev.paperreader.logic.domain.repository.RemoveFromReadLaterResult
import java.time.Clock

internal class RoomReadLaterRepository(
    private val database: LibraryDatabase,
    private val clock: Clock = Clock.systemUTC(),
) : ReadLaterRepository {
    private val dao = database.readLaterDao()
    private val libraryDao = database.libraryDao()

    override suspend fun add(workId: WorkId): AddToReadLaterResult = database.withTransaction {
        when {
            libraryDao.getWork(workId.value) == null -> AddToReadLaterResult.PaperNotFound
            dao.countFor(workId.value) > 0 -> AddToReadLaterResult.AlreadyQueued
            else -> {
                dao.insert(ReadLaterEntity(workId.value, dao.maxPosition() + 1, clock.millis()))
                AddToReadLaterResult.Added
            }
        }
    }

    override suspend fun remove(workId: WorkId): RemoveFromReadLaterResult = database.withTransaction {
        if (dao.delete(workId.value) == 1) RemoveFromReadLaterResult.Removed else RemoveFromReadLaterResult.NotQueued
    }

    override suspend fun move(workId: WorkId, direction: ReadLaterDirection): MoveReadLaterResult =
        database.withTransaction {
            val queue = dao.getAll().toMutableList()
            val index = queue.indexOfFirst { it.workId == workId.value }
            if (index < 0) return@withTransaction MoveReadLaterResult.NotQueued
            val target = if (direction == ReadLaterDirection.UP) index - 1 else index + 1
            if (target !in queue.indices) return@withTransaction MoveReadLaterResult.AtEdge
            java.util.Collections.swap(queue, index, target)
            dao.upsertAll(queue.mapIndexed { position, entry -> entry.copy(position = position) })
            MoveReadLaterResult.Moved
        }
}
