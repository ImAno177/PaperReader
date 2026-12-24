package dev.paperreader.logic.domain.repository

import dev.paperreader.logic.domain.PaperTag
import dev.paperreader.logic.domain.TagId
import dev.paperreader.logic.domain.TagSummary
import dev.paperreader.logic.domain.WorkId
import kotlinx.coroutines.flow.Flow

sealed interface AddPaperTagResult {
    data class Added(val tag: PaperTag) : AddPaperTagResult
    data class AlreadyAttached(val tag: PaperTag) : AddPaperTagResult
    data object PaperNotFound : AddPaperTagResult
    data object InvalidName : AddPaperTagResult
    data object LimitReached : AddPaperTagResult
}

sealed interface RemovePaperTagResult {
    data object Removed : RemovePaperTagResult
    data object NotFound : RemovePaperTagResult
}

sealed interface RenameTagResult {
    data class Renamed(val tag: PaperTag) : RenameTagResult
    data class Merged(val tag: PaperTag) : RenameTagResult
    data object NotFound : RenameTagResult
    data object InvalidName : RenameTagResult
}

sealed interface DeleteTagResult {
    data object Deleted : DeleteTagResult
    data object NotFound : DeleteTagResult
}

interface TagRepository {
    val summaries: Flow<List<TagSummary>>

    fun observePaperTags(workId: WorkId): Flow<List<PaperTag>>

    suspend fun addToPaper(workId: WorkId, name: String): AddPaperTagResult

    suspend fun removeFromPaper(workId: WorkId, tagId: TagId): RemovePaperTagResult

    suspend fun rename(id: TagId, name: String): RenameTagResult

    suspend fun delete(id: TagId): DeleteTagResult
}
