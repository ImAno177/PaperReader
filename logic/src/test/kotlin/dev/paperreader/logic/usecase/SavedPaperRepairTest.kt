package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.CollectionId
import dev.paperreader.logic.domain.LibraryPaper
import dev.paperreader.logic.domain.ManifestationId
import dev.paperreader.logic.domain.ManifestationType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.PaperWork
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.LOCAL_PDF_SOURCE_ID
import dev.paperreader.logic.domain.PaperAuthor
import dev.paperreader.logic.domain.PaperCollection
import dev.paperreader.logic.domain.ReadingState
import dev.paperreader.logic.domain.repository.CreateCollectionResult
import dev.paperreader.logic.domain.repository.DeleteCollectionResult
import dev.paperreader.logic.domain.repository.LibraryRepository
import dev.paperreader.logic.domain.repository.RemovePaperResult
import dev.paperreader.logic.domain.repository.RenameCollectionResult
import dev.paperreader.logic.domain.repository.SetPaperCollectionsResult
import dev.paperreader.logic.provider.RemoteManifestation
import dev.paperreader.logic.provider.RemotePaper
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedPaperRepairTest {
    @Test
    fun `identifier-only record is repaired with a readable candidate`() = runTest {
        val repository = FakeLibraryRepository(identifierOnlyPaper())
        var requested: RemotePaper? = null
        val resolved = RemotePaper(
            providerId = "arxiv",
            providerRecordId = "1706.03762v2",
            title = "Attention Is All You Need",
            identifiers = setOf(PaperIdentifier(IdentifierType.ARXIV, "1706.03762")),
            manifestations = listOf(
                RemoteManifestation(
                    type = ManifestationType.PREPRINT,
                    version = "v2",
                    landingPageUrl = "https://arxiv.org/abs/1706.03762",
                ),
            ),
        )
        val repair = RepairSavedPaper(repository) { paper ->
            requested = paper
            OpenAccessPdfLookup.Found(resolved)
        }

        repair.await(WorkId("work-1"))

        assertEquals("1706.03762", requested?.identifiers?.single { it.type == IdentifierType.ARXIV }?.value)
        assertEquals(listOf(resolved), repository.saved)
    }

    @Test
    fun `landing page only paper is repaired with an open-access pdf`() = runTest {
        val existing = identifierOnlyPaper().copy(manifestations = listOf(manifestation(pdfUrl = null)))
        val repository = FakeLibraryRepository(existing)
        val resolved = RemotePaper(
            providerId = "openalex",
            providerRecordId = "W1",
            title = "Attention Is All You Need",
            identifiers = setOf(PaperIdentifier(IdentifierType.ARXIV, "1706.03762")),
            manifestations = listOf(RemoteManifestation(type = ManifestationType.PREPRINT, pdfUrl = "https://example.org/a.pdf")),
        )
        var requested: RemotePaper? = null

        RepairSavedPaper(repository) { paper ->
            requested = paper
            OpenAccessPdfLookup.Found(resolved)
        }.await(WorkId("work-1"))

        assertEquals(listOf(resolved.identifiers.single()), requested?.identifiers?.filterNot { it.type == IdentifierType.PROVIDER })
        assertEquals(listOf(resolved), repository.saved)
    }

    @Test
    fun `repeated repair of the same unchanged provider paper looks up once`() = runTest {
        val repository = FakeLibraryRepository(identifierOnlyPaper())
        var calls = 0
        val repair = RepairSavedPaper(repository) {
            calls += 1
            OpenAccessPdfLookup.NotFound
        }

        repair.await(WorkId("work-1"))
        assertEquals(1, calls)

        repair.await(WorkId("work-1"))
        assertEquals(1, calls)
    }

    @Test
    fun `offline repair is retried on the next open and saves the found pdf`() = runTest {
        val repository = FakeLibraryRepository(identifierOnlyPaper())
        val match = pdfMatch()
        val answers = ArrayDeque(
            listOf<OpenAccessPdfLookup>(
                OpenAccessPdfLookup.Failed(OpenAccessPdfFailure.OFFLINE),
                OpenAccessPdfLookup.Found(match),
            ),
        )
        var calls = 0
        val repair = RepairSavedPaper(repository) {
            calls += 1
            answers.removeFirst()
        }

        repair.await(WorkId("work-1"))
        assertEquals(1, calls)
        assertTrue(repository.saved.isEmpty())

        repair.await(WorkId("work-1"))
        assertEquals(2, calls)
        assertEquals(listOf(match), repository.saved)
    }

    @Test
    fun `bibliography import with a doi is never looked up`() = runTest {
        val existing = identifierOnlyPaper().copy(
            work = identifierOnlyPaper().work.copy(
                identifiers = setOf(
                    PaperIdentifier(IdentifierType.DOI, "10.1000/xyz123"),
                    PaperIdentifier(IdentifierType.PROVIDER, "bib-1", BIBLIOGRAPHY_IMPORT_PROVIDER),
                ),
            ),
        )
        var calls = 0

        val result = RepairSavedPaper(FakeLibraryRepository(existing)) {
            calls += 1
            OpenAccessPdfLookup.NotFound
        }.await(WorkId("work-1"))

        assertEquals(0, calls)
        assertEquals(existing, result)
    }

    @Test
    fun `locally imported pdf is never looked up`() = runTest {
        val existing = LibraryPaper(
            work = identifierOnlyPaper().work.copy(identifiers = emptySet()),
            manifestations = listOf(manifestation(pdfUrl = null).copy(sourceProvider = LOCAL_PDF_SOURCE_ID)),
        )
        var calls = 0

        val result = RepairSavedPaper(FakeLibraryRepository(existing)) {
            calls += 1
            OpenAccessPdfLookup.NotFound
        }.await(WorkId("work-1"))

        assertEquals(0, calls)
        assertEquals(existing, result)
    }

    @Test
    fun `paper with only an http pdf is still repaired`() = runTest {
        val existing = identifierOnlyPaper().copy(
            manifestations = listOf(manifestation(pdfUrl = "http://example.org/a.pdf")),
        )
        var calls = 0

        RepairSavedPaper(FakeLibraryRepository(existing)) {
            calls += 1
            OpenAccessPdfLookup.NotFound
        }.await(WorkId("work-1"))

        assertEquals(1, calls)
    }

    @Test
    fun `paper with a safe https pdf is not queried or rewritten`() = runTest {
        val existing = identifierOnlyPaper().copy(
            manifestations = listOf(manifestation(pdfUrl = "https://example.org/a.pdf")),
        )
        val repository = FakeLibraryRepository(existing)
        var calls = 0
        val result = RepairSavedPaper(repository) {
            calls += 1
            error("should not query")
        }.await(WorkId("work-1"))

        assertEquals(existing, result)
        assertEquals(0, calls)
        assertTrue(repository.saved.isEmpty())
    }

    @Test
    fun `explicit lookup saves a found pdf for a landing page only paper`() = runTest {
        val repository = FakeLibraryRepository(identifierOnlyPaper().copy(manifestations = listOf(manifestation(pdfUrl = null))))
        val match = pdfMatch()

        val result = FindOpenAccessPdf(repository) { OpenAccessPdfLookup.Found(match) }.await(WorkId("work-1"))

        assertEquals(OpenAccessPdfResult.Found, result)
        assertEquals(listOf(match), repository.saved)
    }

    @Test
    fun `explicit lookup skips a paper that already has a safe pdf`() = runTest {
        val repository = FakeLibraryRepository(identifierOnlyPaper().copy(manifestations = listOf(manifestation("https://example.org/a.pdf"))))
        var calls = 0

        val result = FindOpenAccessPdf(repository) {
            calls++
            OpenAccessPdfLookup.NotFound
        }.await(WorkId("work-1"))

        assertEquals(OpenAccessPdfResult.AlreadyAvailable, result)
        assertEquals(0, calls)
        assertTrue(repository.saved.isEmpty())
    }

    @Test
    fun `explicit lookup that finds nothing saves nothing`() = runTest {
        val repository = FakeLibraryRepository(identifierOnlyPaper().copy(manifestations = listOf(manifestation(null))))

        val result = FindOpenAccessPdf(repository) { OpenAccessPdfLookup.NotFound }.await(WorkId("work-1"))

        assertEquals(OpenAccessPdfResult.NotFound, result)
        assertTrue(repository.saved.isEmpty())
    }

    @Test
    fun `explicit lookup passes through no source and typed failures`() = runTest {
        val repository = FakeLibraryRepository(identifierOnlyPaper())

        assertEquals(
            OpenAccessPdfResult.NoSource,
            FindOpenAccessPdf(repository) { OpenAccessPdfLookup.NoSource }.await(WorkId("work-1")),
        )
        assertEquals(
            OpenAccessPdfResult.Failed(OpenAccessPdfFailure.OFFLINE),
            FindOpenAccessPdf(repository) { OpenAccessPdfLookup.Failed(OpenAccessPdfFailure.OFFLINE) }.await(WorkId("work-1")),
        )
    }

    @Test
    fun `settled misses stay bounded and evict the least recently used paper`() = runTest {
        val capacity = 2048
        val repository = FakeLibraryRepository((0..capacity).map { paperWithId("work-$it") })
        var calls = 0
        val repair = RepairSavedPaper(
            repository = repository,
            source = {
                calls += 1
                OpenAccessPdfLookup.NotFound
            },
            scope = backgroundScope,
        )

        for (index in 0..capacity) repair.await(WorkId("work-$index"))
        assertEquals(capacity + 1, calls)

        repair.await(WorkId("work-$capacity"))
        assertEquals(capacity + 1, calls)

        repair.await(WorkId("work-0"))
        assertEquals(capacity + 2, calls)
    }

    @Test
    fun `cancelled lookup is not cached as a miss`() = runTest {
        val repository = FakeLibraryRepository(identifierOnlyPaper())
        var calls = 0
        val repair = RepairSavedPaper(
            repository = repository,
            source = {
                calls += 1
                if (calls == 1) throw CancellationException("provider cancelled")
                OpenAccessPdfLookup.NotFound
            },
            scope = backgroundScope,
        )

        val first = runCatching { repair.await(WorkId("work-1")) }
        assertTrue(first.exceptionOrNull() is CancellationException)

        repair.await(WorkId("work-1"))
        assertEquals(2, calls)
    }

    @Test
    fun `concurrent repairs of one paper share a single provider lookup`() = runTest {
        val repository = FakeLibraryRepository(identifierOnlyPaper())
        val gate = CompletableDeferred<Unit>()
        val match = pdfMatch()
        var calls = 0
        val repair = RepairSavedPaper(
            repository = repository,
            source = {
                calls += 1
                gate.await()
                OpenAccessPdfLookup.Found(match)
            },
            scope = backgroundScope,
        )

        val callers = List(4) { async { repair.await(WorkId("work-1")) } }
        runCurrent()
        callers.first().cancel()
        gate.complete(Unit)

        assertEquals(3, callers.drop(1).awaitAll().size)
        assertEquals(1, calls)
        assertEquals(listOf(match), repository.saved)
    }

    @Test
    fun `fifty concurrent callers share one found lookup across two hundred rounds`() = runBlocking(Dispatchers.Default) {
        val match = pdfMatch()
        repeat(200) {
            val repository = FakeLibraryRepository(identifierOnlyPaper())
            val calls = AtomicInteger()
            val repair = RepairSavedPaper(
                repository = repository,
                source = {
                    calls.incrementAndGet()
                    OpenAccessPdfLookup.Found(match)
                },
            )

            coroutineScope {
                repeat(50) { launch(Dispatchers.Default) { repair.await(WorkId("work-1")) } }
            }

            assertEquals(1, calls.get())
            assertEquals(listOf(match), repository.saved)
        }
    }

    @Test
    fun `removing a paper forgets its settled miss`() = runTest {
        val repository = FakeLibraryRepository(identifierOnlyPaper())
        var calls = 0
        val repair = RepairSavedPaper(
            repository = repository,
            source = {
                calls += 1
                OpenAccessPdfLookup.NotFound
            },
            scope = backgroundScope,
        )

        repair.await(WorkId("work-1"))
        RemovePaper(repository, exclusiveRemoval = { id, remove -> repair.exclusively(id, remove) })
            .await(WorkId("work-1"))
        repository.restore(identifierOnlyPaper())
        repair.await(WorkId("work-1"))

        assertEquals(2, calls)
    }

    @Test
    fun `found lookup that finishes after removal does not resurrect the paper`() = runTest {
        val repository = FakeLibraryRepository(identifierOnlyPaper())
        val gate = CompletableDeferred<Unit>()
        val match = pdfMatch()
        var calls = 0
        val repair = RepairSavedPaper(
            repository = repository,
            source = {
                calls += 1
                withContext(NonCancellable) { gate.await() }
                OpenAccessPdfLookup.Found(match)
            },
            scope = backgroundScope,
        )

        val caller = async { repair.await(WorkId("work-1")) }
        runCurrent()
        RemovePaper(repository, exclusiveRemoval = { id, remove -> repair.exclusively(id, remove) })
            .await(WorkId("work-1"))
        gate.complete(Unit)
        caller.join()

        assertNull(repository.get(WorkId("work-1")))
        assertTrue(repository.saved.isEmpty())
        assertEquals(1, calls)
    }

    @Test
    fun `not found lookup that finishes after removal leaves no settled entry`() = runTest {
        val repository = FakeLibraryRepository(identifierOnlyPaper())
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val repair = RepairSavedPaper(
            repository = repository,
            source = {
                calls += 1
                withContext(NonCancellable) { gate.await() }
                OpenAccessPdfLookup.NotFound
            },
            scope = backgroundScope,
        )

        val caller = async { repair.await(WorkId("work-1")) }
        runCurrent()
        RemovePaper(repository, exclusiveRemoval = { id, remove -> repair.exclusively(id, remove) })
            .await(WorkId("work-1"))
        gate.complete(Unit)
        caller.join()

        repository.restore(identifierOnlyPaper())
        repair.await(WorkId("work-1"))

        assertEquals(2, calls)
    }

    private fun pdfMatch() = RemotePaper(
        providerId = "openalex",
        providerRecordId = "W11",
        title = "Attention Is All You Need",
        identifiers = setOf(PaperIdentifier(IdentifierType.ARXIV, "1706.03762")),
        manifestations = listOf(RemoteManifestation(type = ManifestationType.PREPRINT, pdfUrl = "https://example.org/a.pdf")),
    )

    private fun paperWithId(id: String): LibraryPaper = identifierOnlyPaper().let {
        it.copy(work = it.work.copy(id = WorkId(id)))
    }

    private fun manifestation(pdfUrl: String?) = dev.paperreader.logic.domain.PaperManifestation(
        id = ManifestationId("manifestation-1"),
        workId = WorkId("work-1"),
        type = ManifestationType.PREPRINT,
        sourceProvider = "arxiv",
        sourceRecordId = "1706.03762v2",
        landingPageUrl = "https://arxiv.org/abs/1706.03762",
        pdfUrl = pdfUrl,
        updatedAt = Instant.EPOCH,
    )

    private fun identifierOnlyPaper() = LibraryPaper(
        work = PaperWork(
            id = WorkId("work-1"),
            title = "Attention Is All You Need",
            abstractText = "Abstract",
            authors = listOf(PaperAuthor("A. Author")),
            identifiers = setOf(
                PaperIdentifier(IdentifierType.ARXIV, "1706.03762"),
                PaperIdentifier(IdentifierType.PROVIDER, "1706.03762v2", "arxiv"),
            ),
            createdAt = Instant.EPOCH,
            updatedAt = Instant.EPOCH,
        ),
        manifestations = emptyList(),
    )

    private class FakeLibraryRepository(initial: List<LibraryPaper>) : LibraryRepository {
        constructor(current: LibraryPaper) : this(listOf(current))

        private val lock = Any()
        private val papers = initial.toMutableList()
        override val library: Flow<List<LibraryPaper>> = MutableStateFlow(initial)
        override val collections: Flow<List<PaperCollection>> = MutableStateFlow(emptyList())
        val saved = mutableListOf<RemotePaper>()

        fun restore(paper: LibraryPaper) = synchronized(lock) {
            papers += paper
        }

        override suspend fun save(remote: RemotePaper): WorkId = synchronized(lock) {
            saved += remote
            val target = papers.first()
            val pdfUrl = remote.manifestations.firstNotNullOfOrNull { it.pdfUrl }
            if (pdfUrl != null) {
                papers[0] = target.copy(manifestations = listOf(savedPdfManifestation(target.work.id, pdfUrl)))
            }
            target.work.id
        }

        override suspend fun get(workId: WorkId): LibraryPaper? = synchronized(lock) {
            papers.firstOrNull { it.work.id == workId }
        }

        override suspend fun remove(workId: WorkId): RemovePaperResult = synchronized(lock) {
            if (papers.removeAll { it.work.id == workId }) RemovePaperResult.Removed else RemovePaperResult.NotFound
        }

        override suspend fun updateReadingState(state: ReadingState) = Unit
        override suspend fun createCollection(name: String): CreateCollectionResult =
            CreateCollectionResult.NameTaken
        override suspend fun renameCollection(id: CollectionId, name: String): RenameCollectionResult =
            RenameCollectionResult.NotFound
        override suspend fun deleteCollection(id: CollectionId): DeleteCollectionResult =
            DeleteCollectionResult.NotFound
        override suspend fun setPaperCollections(
            workId: WorkId,
            collectionIds: Set<CollectionId>,
        ): SetPaperCollectionsResult = SetPaperCollectionsResult.PaperNotFound
    }
}

private fun savedPdfManifestation(workId: WorkId, pdfUrl: String) = dev.paperreader.logic.domain.PaperManifestation(
    id = ManifestationId("manifestation-saved"),
    workId = workId,
    type = ManifestationType.PREPRINT,
    sourceProvider = "openalex",
    sourceRecordId = "W11",
    landingPageUrl = "https://arxiv.org/abs/1706.03762",
    pdfUrl = pdfUrl,
    updatedAt = Instant.EPOCH,
)
