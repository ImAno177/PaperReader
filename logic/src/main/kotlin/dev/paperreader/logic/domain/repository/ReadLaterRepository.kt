package dev.paperreader.logic.domain.repository

import dev.paperreader.logic.domain.WorkId

sealed interface AddToReadLaterResult {
    data object Added : AddToReadLaterResult
    data object AlreadyQueued : AddToReadLaterResult
    data object PaperNotFound : AddToReadLaterResult
}

sealed interface RemoveFromReadLaterResult {
    data object Removed : RemoveFromReadLaterResult
    data object NotQueued : RemoveFromReadLaterResult
}

enum class ReadLaterDirection { UP, DOWN }

sealed interface MoveReadLaterResult {
    data object Moved : MoveReadLaterResult
    data object AtEdge : MoveReadLaterResult
    data object NotQueued : MoveReadLaterResult
}

interface ReadLaterRepository {
    suspend fun add(workId: WorkId): AddToReadLaterResult

    suspend fun remove(workId: WorkId): RemoveFromReadLaterResult

    suspend fun move(workId: WorkId, direction: ReadLaterDirection): MoveReadLaterResult
}
