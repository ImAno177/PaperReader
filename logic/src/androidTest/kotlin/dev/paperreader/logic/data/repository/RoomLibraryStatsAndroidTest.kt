package dev.paperreader.logic.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.paperreader.logic.data.AnnotationEntity
import dev.paperreader.logic.data.FileEntity
import dev.paperreader.logic.data.LibraryDatabase
import dev.paperreader.logic.data.TaskEntity
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.LibraryStats
import dev.paperreader.logic.domain.ManifestationType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.ReadingState
import dev.paperreader.logic.domain.ReadingStatus
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.provider.RemoteManifestation
import dev.paperreader.logic.provider.RemotePaper
import dev.paperreader.logic.task.TaskKind
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomLibraryStatsAndroidTest {
    private lateinit var database: LibraryDatabase
    private lateinit var library: RoomLibraryRepository
    private lateinit var history: RoomReadingHistoryRepository
    private lateinit var savedSearches: RoomSavedSearchRepository
    private lateinit var stats: RoomLibraryStatsRepository
    private val now = Instant.parse("2026-08-20T10:00:00Z")

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val clock = Clock.fixed(now, ZoneOffset.UTC)
        library = RoomLibraryRepository(database, clock)
        history = RoomReadingHistoryRepository(database)
        savedSearches = RoomSavedSearchRepository(database, clock)
        stats = RoomLibraryStatsRepository(database)
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun emptyDatabaseReportsZeroForEveryFigure() = runBlocking {
        assertEquals(
            LibraryStats(0, 0, 0, 0, 0, 0, 0, 0, Duration.ZERO, 0, 0),
            stats.observeStats().first(),
        )
    }

    @Test
    fun aggregatesMatchTheSavedLibraryAndSearchState() = runBlocking {
        val finished = library.save(paper("stats-1", "2501.00001", withPdf = true))
        val reading = library.save(paper("stats-2", "2501.00002", withPdf = false))
        val noState = library.save(paper("stats-3", "2501.00003", withPdf = true))
        val explicitUnread = library.save(paper("stats-4", "2501.00004", withPdf = false))

        library.updateReadingState(ReadingState(finished, status = ReadingStatus.FINISHED, updatedAt = now))
        library.updateReadingState(ReadingState(reading, status = ReadingStatus.READING, updatedAt = now))
        library.updateReadingState(ReadingState(explicitUnread, status = ReadingStatus.UNREAD, updatedAt = now))

        database.libraryDao().upsertFile(
            FileEntity(
                id = "file-finished",
                manifestationId = library.get(finished)!!.manifestations.single().id.value,
                localPath = "papers/finished.pdf",
                sha256 = "a".repeat(64),
                byteLength = 4_096L,
                mimeType = "application/pdf",
                extractionStatus = "NONE",
                extractionManifestPath = null,
                updatedAtEpochMillis = now.toEpochMilli(),
            ),
        )
        database.libraryDao().upsertFile(
            FileEntity(
                id = "file-no-hash",
                manifestationId = library.get(noState)!!.manifestations.single().id.value,
                localPath = "papers/no-hash.pdf",
                sha256 = null,
                byteLength = 4_096L,
                mimeType = "application/pdf",
                extractionStatus = "NONE",
                extractionManifestPath = null,
                updatedAtEpochMillis = now.toEpochMilli(),
            ),
        )

        database.libraryDao().upsertAnnotations(
            listOf(
                annotation("note-1", finished),
                annotation("note-2", finished),
                annotation("note-3", finished),
                annotation("note-4", reading),
            ),
        )
        library.createCollection("Methods")
        library.createCollection("Reviews")

        history.record(finished, now, Duration.ofMillis(90_000))
        history.record(reading, now, Duration.ofMillis(45_000))

        database.taskDao().insertTask(task("task-queued", "QUEUED", finished))
        database.taskDao().insertTask(task("task-running", "RUNNING", reading))
        database.taskDao().insertTask(task("task-done", "SUCCEEDED", finished))

        savedSearches.create("quantum error correction", setOf("arxiv"))
        savedSearches.create("graph neural networks", setOf("arxiv"))

        assertEquals(
            LibraryStats(
                paperCount = 4,
                readingCount = 1,
                finishedCount = 1,
                unreadCount = 2,
                localDocumentCount = 1,
                annotationCount = 4,
                collectionCount = 2,
                historyEntryCount = 2,
                totalReadDuration = Duration.ofMillis(135_000),
                pendingTaskCount = 2,
                savedSearchCount = 2,
            ),
            stats.observeStats().first(),
        )
    }

    private fun paper(recordId: String, arxivId: String, withPdf: Boolean) = RemotePaper(
        providerId = "arxiv",
        providerRecordId = recordId,
        title = "Stats paper $recordId",
        identifiers = setOf(PaperIdentifier(IdentifierType.ARXIV, arxivId)),
        manifestations = if (withPdf) {
            listOf(RemoteManifestation(type = ManifestationType.PREPRINT, pdfUrl = "https://example.org/$recordId.pdf"))
        } else {
            emptyList()
        },
    )

    private fun annotation(id: String, workId: WorkId) = AnnotationEntity(
        id = id,
        workId = workId.value,
        documentSha256 = "b".repeat(64),
        blockId = "block-1",
        startOffset = 0,
        endOffset = 4,
        quotePrefix = "",
        quoteExact = "text",
        quoteSuffix = "",
        pageIndex = null,
        note = null,
        color = null,
        createdAtEpochMillis = now.toEpochMilli(),
        updatedAtEpochMillis = now.toEpochMilli(),
    )

    private fun task(id: String, state: String, workId: WorkId) = TaskEntity(
        id = id,
        kind = TaskKind.DOWNLOAD.name,
        workId = workId.value,
        targetKey = "target-$id",
        state = state,
        progress = 0.0,
        attempt = 0,
        failureCode = null,
        createdAtEpochMillis = now.toEpochMilli(),
        updatedAtEpochMillis = now.toEpochMilli(),
    )
}
