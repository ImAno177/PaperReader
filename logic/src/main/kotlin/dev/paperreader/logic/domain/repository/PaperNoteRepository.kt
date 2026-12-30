package dev.paperreader.logic.domain.repository

import dev.paperreader.logic.domain.PaperNote
import dev.paperreader.logic.domain.WorkId

sealed interface SetPaperNoteResult {
    data class Saved(val note: PaperNote) : SetPaperNoteResult
    data class Cleared(val workId: WorkId) : SetPaperNoteResult
    data object PaperNotFound : SetPaperNoteResult
    data object TooLong : SetPaperNoteResult
}

interface PaperNoteRepository {
    suspend fun setNote(workId: WorkId, text: String): SetPaperNoteResult
}
