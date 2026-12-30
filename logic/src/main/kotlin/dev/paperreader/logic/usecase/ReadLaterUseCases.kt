package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.repository.AddToReadLaterResult
import dev.paperreader.logic.domain.repository.MoveReadLaterResult
import dev.paperreader.logic.domain.repository.ReadLaterDirection
import dev.paperreader.logic.domain.repository.ReadLaterRepository
import dev.paperreader.logic.domain.repository.RemoveFromReadLaterResult

class AddToReadLater(private val repository: ReadLaterRepository) {
    suspend fun await(workId: WorkId): AddToReadLaterResult = repository.add(workId)
}

class RemoveFromReadLater(private val repository: ReadLaterRepository) {
    suspend fun await(workId: WorkId): RemoveFromReadLaterResult = repository.remove(workId)
}

class MoveReadLater(private val repository: ReadLaterRepository) {
    suspend fun await(workId: WorkId, direction: ReadLaterDirection): MoveReadLaterResult =
        repository.move(workId, direction)
}
