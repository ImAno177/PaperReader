package dev.paperreader.logic.data.repository

import androidx.room.withTransaction
import dev.paperreader.logic.data.LibraryDatabase
import dev.paperreader.logic.data.PaperNoteEntity
import dev.paperreader.logic.domain.MAX_PAPER_NOTE_LENGTH
import dev.paperreader.logic.domain.PaperNote
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.normalizePaperNote
import dev.paperreader.logic.domain.paperNoteLength
import dev.paperreader.logic.domain.repository.PaperNoteRepository
import dev.paperreader.logic.domain.repository.SetPaperNoteResult
import java.time.Clock
import java.time.Instant

internal class RoomPaperNoteRepository(
    private val database: LibraryDatabase,
    private val clock: Clock = Clock.systemUTC(),
) : PaperNoteRepository {
    private val dao = database.paperNoteDao()
    private val libraryDao = database.libraryDao()

    override suspend fun setNote(workId: WorkId, text: String): SetPaperNoteResult {
        val normalized = normalizePaperNote(text)
        if (normalized != null && paperNoteLength(normalized) > MAX_PAPER_NOTE_LENGTH) {
            return SetPaperNoteResult.TooLong
        }
        return database.withTransaction {
            if (libraryDao.getWork(workId.value) == null) return@withTransaction SetPaperNoteResult.PaperNotFound
            if (normalized == null) {
                dao.delete(workId.value)
                SetPaperNoteResult.Cleared(workId)
            } else {
                val now = clock.millis()
                dao.upsert(PaperNoteEntity(workId.value, normalized, now))
                SetPaperNoteResult.Saved(PaperNote(workId, normalized, Instant.ofEpochMilli(now)))
            }
        }
    }
}
