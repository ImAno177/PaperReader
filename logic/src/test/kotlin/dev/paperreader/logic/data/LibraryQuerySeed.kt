package dev.paperreader.logic.data

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.ManifestationType
import dev.paperreader.logic.domain.ReadingStatus
import kotlinx.coroutines.runBlocking
import java.util.Random

internal const val LIBRARY_QUERY_SEED = 20260101L
internal const val LIBRARY_QUERY_PAPERS = 5_000
internal const val LIBRARY_QUERY_ANNOTATIONS = 20_000

private const val SEED_EPOCH_MILLIS = 1_767_225_600_000L
private const val SEED_DOCUMENT_SHA256 = "a"

internal fun openSeededLibraryDatabase(): LibraryDatabase {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val database = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    seedLibraryDatabase(database)
    return database
}

private fun seedLibraryDatabase(database: LibraryDatabase) {
    val random = Random(LIBRARY_QUERY_SEED)
    val dao = database.libraryDao()
    val works = List(LIBRARY_QUERY_PAPERS) { i ->
        WorkEntity(
            id = "w-%05d".format(i),
            title = sentence(random, 4 + random.nextInt(7)),
            abstractText = if (i % 3 == 0) null else sentence(random, 60),
            subjects = if (i % 2 == 0) "Machine Learning" else "",
            publishedDateEpochDay = null,
            createdAtEpochMillis = SEED_EPOCH_MILLIS + random.nextInt(500) * 1_000L,
            updatedAtEpochMillis = SEED_EPOCH_MILLIS + i,
            publicationYear = 1995 + random.nextInt(32),
        )
    }
    val annotations = List(LIBRARY_QUERY_ANNOTATIONS) { i ->
        AnnotationEntity(
            id = "a-%06d".format(i),
            workId = works[random.nextInt(LIBRARY_QUERY_PAPERS)].id,
            documentSha256 = SEED_DOCUMENT_SHA256.repeat(64),
            blockId = "block-${i % 40}",
            startOffset = i % 500,
            endOffset = i % 500 + 20,
            quotePrefix = "",
            quoteExact = sentence(random, 12 + random.nextInt(20)),
            quoteSuffix = "",
            pageIndex = null,
            note = if (random.nextInt(4) == 0) sentence(random, 5 + random.nextInt(10)) else null,
            color = null,
            createdAtEpochMillis = SEED_EPOCH_MILLIS + random.nextInt(2_000) * 1_000L,
            updatedAtEpochMillis = SEED_EPOCH_MILLIS,
        )
    }
    runBlocking {
        database.withTransaction {
            works.forEach { dao.upsertWork(it) }
            dao.upsertAuthors(
                works.flatMap { work ->
                    listOf(
                        AuthorEntity(work.id, 0, "Ada Lovelace", "Ada", "Lovelace", null),
                        AuthorEntity(work.id, 1, "Alan Turing", null, "Turing", null),
                    )
                },
            )
            dao.upsertIdentifiers(
                works.map { IdentifierEntity(it.id, IdentifierType.ARXIV.name, "2401.%s".format(it.id.takeLast(5)), "") },
            )
            dao.upsertManifestations(
                works.map {
                    ManifestationEntity(
                        id = "m-" + it.id.takeLast(5),
                        workId = it.id,
                        type = ManifestationType.PREPRINT.name,
                        sourceProvider = "arxiv",
                        sourceRecordId = "2401.%s".format(it.id.takeLast(5)),
                        version = null,
                        landingPageUrl = null,
                        pdfUrl = null,
                        license = null,
                        publishedDateEpochDay = null,
                        updatedAtEpochMillis = SEED_EPOCH_MILLIS,
                    )
                },
            )
            dao.upsertReadingStates(
                works.filterIndexed { index, _ -> index % 5 != 0 }.map { work ->
                    ReadingStateEntity(
                        workId = work.id,
                        manifestationId = "m-" + work.id.takeLast(5),
                        documentSha256 = SEED_DOCUMENT_SHA256.repeat(64),
                        blockId = "block-0",
                        characterOffset = random.nextInt(5_000),
                        pageIndex = random.nextInt(30),
                        progression = random.nextDouble(),
                        status = ReadingStatus.entries[random.nextInt(ReadingStatus.entries.size)].name,
                        updatedAtEpochMillis = SEED_EPOCH_MILLIS + random.nextInt(100_000) * 1_000L,
                    )
                },
            )
            dao.upsertAnnotations(annotations)
        }
    }
}

private fun sentence(random: Random, words: Int): String =
    List(words) { VOCABULARY[random.nextInt(VOCABULARY.size)] }.joinToString(" ")

private val VOCABULARY = listOf(
    "neural", "network", "learning", "deep", "model", "graph", "attention", "transformer", "retrieval",
    "language", "vision", "data", "the", "of", "and", "we", "propose", "results", "method", "training",
    "học", "sâu", "nghiên", "cứu", "dữ", "liệu", "mạng", "thị", "giác", "kết", "quả",
)
