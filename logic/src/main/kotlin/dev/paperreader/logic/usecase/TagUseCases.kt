package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.PaperTag
import dev.paperreader.logic.domain.TagId
import dev.paperreader.logic.domain.TagSummary
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.repository.AddPaperTagResult
import dev.paperreader.logic.domain.repository.DeleteTagResult
import dev.paperreader.logic.domain.repository.RemovePaperTagResult
import dev.paperreader.logic.domain.repository.RenameTagResult
import dev.paperreader.logic.domain.repository.TagRepository
import kotlinx.coroutines.flow.Flow

class ObserveTags(private val repository: TagRepository) {
    fun subscribe(): Flow<List<TagSummary>> = repository.summaries

    fun subscribe(workId: WorkId): Flow<List<PaperTag>> = repository.observePaperTags(workId)
}

class AddPaperTag(private val repository: TagRepository) {
    suspend fun await(workId: WorkId, name: String): AddPaperTagResult = repository.addToPaper(workId, name)
}

class RemovePaperTag(private val repository: TagRepository) {
    suspend fun await(workId: WorkId, tagId: TagId): RemovePaperTagResult = repository.removeFromPaper(workId, tagId)
}

class RenameTag(private val repository: TagRepository) {
    suspend fun await(id: TagId, name: String): RenameTagResult = repository.rename(id, name)
}

class DeleteTag(private val repository: TagRepository) {
    suspend fun await(id: TagId): DeleteTagResult = repository.delete(id)
}
