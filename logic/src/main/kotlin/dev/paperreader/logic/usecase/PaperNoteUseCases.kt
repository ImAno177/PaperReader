package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.repository.PaperNoteRepository
import dev.paperreader.logic.domain.repository.SetPaperNoteResult

class SetPaperNote(private val repository: PaperNoteRepository) {
    suspend fun await(workId: WorkId, text: String): SetPaperNoteResult = repository.setNote(workId, text)
}
