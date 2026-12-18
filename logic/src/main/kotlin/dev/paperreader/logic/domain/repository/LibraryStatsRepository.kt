package dev.paperreader.logic.domain.repository

import dev.paperreader.logic.domain.LibraryStats
import kotlinx.coroutines.flow.Flow

interface LibraryStatsRepository {
    fun observeStats(): Flow<LibraryStats>
}
