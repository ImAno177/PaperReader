package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.CollectionId
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.LibraryPaper
import dev.paperreader.logic.domain.ManifestationId
import dev.paperreader.logic.domain.ManifestationType
import dev.paperreader.logic.domain.PaperAuthor
import dev.paperreader.logic.domain.PaperCollection
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.PaperManifestation
import dev.paperreader.logic.domain.PaperWork
import dev.paperreader.logic.domain.ReadingState
import dev.paperreader.logic.domain.WorkId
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.jetbrains.lincheck.Lincheck
import org.jetbrains.lincheck.LincheckSettings
import org.jetbrains.lincheck.scenario.ExecutionScenario
import org.jetbrains.lincheck.datastructures.Operation
import org.jetbrains.lincheck.datastructures.Validate
import org.jetbrains.lincheck.datastructures.scenario
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private val REPAIR_WORK_ID = WorkId("work-1")

class SavedPaperRepairRemovalLincheckTest {
    private val repository = SinglePaperRepository()
    private val lookupRelease = CompletableDeferred<Unit>()
    private val repairs = RepairSavedPaper(
        repository = repository,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        source = OpenAccessPdfSource {
            withContext(NonCancellable) { lookupRelease.await() }
            OpenAccessPdfLookup.Found(pdfMatch())
        },
    )
    private val removals = RemovePaper(
        repository = repository,
        exclusiveRemoval = { id, remove -> repairs.exclusively(id, remove) },
    )

    @Operation(cancellableOnSuspension = false)
    suspend fun repair() {
        try {
            repairs.await(REPAIR_WORK_ID)
        } catch (_: CancellationException) {
        }
    }

    @Operation(cancellableOnSuspension = false)
    suspend fun removePaper() {
        removals.await(REPAIR_WORK_ID)
    }

    @Operation
    fun finishLookup() {
        lookupRelease.complete(Unit)
    }

    @Validate
    fun validate() {
        assertEquals("a repair saved a pdf for an absent paper", 0, repository.savesWhileAbsent())
        assertEquals("an in-flight entry leaked", 0, repairs.inFlightCount())
    }

    @Test
    fun removalNeverResurrectsPaper() {
        Lincheck.runConcurrentTest(
            stressSettings(removalScenario()),
            this::class,
        )
    }

    private fun removalScenario() = scenario {
        parallel {
            thread { actor(::repair) }
            thread { actor(::removePaper) }
            thread { actor(::finishLookup) }
        }
    }
}

class SavedPaperRepairMissLincheckTest {
    private val repository = SinglePaperRepository()
    private val lookupRelease = CompletableDeferred<Unit>()
    private val lookups = AtomicInteger()
    private val repairs = RepairSavedPaper(
        repository = repository,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        source = OpenAccessPdfSource {
            lookups.incrementAndGet()
            withContext(NonCancellable) { lookupRelease.await() }
            OpenAccessPdfLookup.NotFound
        },
    )
    private val removals = RemovePaper(
        repository = repository,
        exclusiveRemoval = { id, remove -> repairs.exclusively(id, remove) },
    )

    @Operation(cancellableOnSuspension = false)
    suspend fun repair() {
        try {
            repairs.await(REPAIR_WORK_ID)
        } catch (_: CancellationException) {
        }
    }

    @Operation(cancellableOnSuspension = false)
    suspend fun removePaper() {
        removals.await(REPAIR_WORK_ID)
    }

    @Operation
    fun restorePaper() {
        repository.restore()
    }

    @Operation
    fun finishLookup() {
        lookupRelease.complete(Unit)
    }

    @Validate
    fun validate() {
        assertTrue(
            "a settled miss was retried without a removal to clear it",
            lookups.get() <= 1 + repository.removals(),
        )
        assertEquals("an in-flight entry leaked", 0, repairs.inFlightCount())
    }

    @Test
    fun settledMissIsNotRetriedUntilCleared() {
        Lincheck.runConcurrentTest(
            stressSettings(sharedLookupScenario(), clearedMissScenario()),
            this::class,
        )
    }

    private fun sharedLookupScenario() = scenario {
        parallel {
            thread {
                actor(::repair)
                actor(::repair)
            }
            thread { actor(::finishLookup) }
        }
    }

    private fun clearedMissScenario() = scenario {
        parallel {
            thread {
                actor(::repair)
                actor(::removePaper)
                actor(::restorePaper)
                actor(::repair)
            }
            thread { actor(::finishLookup) }
        }
    }
}

private fun stressSettings(vararg scenarios: ExecutionScenario) = LincheckSettings().apply {
    stress()
    scenarioGeneration {
        randomScenarios(0)
        scenarios.forEach { addCustomScenario(it) }
    }
}

private fun RepairSavedPaper.inFlightCount(): Int {
    val field = RepairSavedPaper::class.java.getDeclaredField("inFlight")
    field.isAccessible = true
    return (field.get(this) as Map<*, *>).size
}

private class SinglePaperRepository : LibraryRepository {
    private val lock = Any()
    private var paper: LibraryPaper? = identifierOnlyPaper()
    private var removed = 0
    private var savedWhileAbsent = 0

    fun restore() = synchronized(lock) {
        if (paper == null) paper = identifierOnlyPaper()
    }

    fun removals(): Int = synchronized(lock) { removed }

    fun savesWhileAbsent(): Int = synchronized(lock) { savedWhileAbsent }

    override val library: Flow<List<LibraryPaper>> = MutableStateFlow(emptyList())
    override val collections: Flow<List<PaperCollection>> = MutableStateFlow(emptyList())

    override suspend fun save(remote: RemotePaper): WorkId = synchronized(lock) {
        val current = paper
        if (current == null) {
            savedWhileAbsent += 1
        } else {
            remote.manifestations.firstNotNullOfOrNull { it.pdfUrl }?.let { pdfUrl ->
                paper = current.copy(manifestations = listOf(savedPdfManifestation(pdfUrl)))
            }
        }
        REPAIR_WORK_ID
    }

    override suspend fun get(workId: WorkId): LibraryPaper? = synchronized(lock) {
        paper?.takeIf { it.work.id == workId }
    }

    override suspend fun remove(workId: WorkId): RemovePaperResult = synchronized(lock) {
        if (paper?.work?.id == workId) {
            paper = null
            removed += 1
            RemovePaperResult.Removed
        } else {
            RemovePaperResult.NotFound
        }
    }

    override suspend fun updateReadingState(state: ReadingState) = Unit

    override suspend fun createCollection(name: String): CreateCollectionResult = CreateCollectionResult.NameTaken

    override suspend fun renameCollection(id: CollectionId, name: String): RenameCollectionResult =
        RenameCollectionResult.NotFound

    override suspend fun deleteCollection(id: CollectionId): DeleteCollectionResult = DeleteCollectionResult.NotFound

    override suspend fun setPaperCollections(
        workId: WorkId,
        collectionIds: Set<CollectionId>,
    ): SetPaperCollectionsResult = SetPaperCollectionsResult.PaperNotFound
}

private fun identifierOnlyPaper() = LibraryPaper(
    work = PaperWork(
        id = REPAIR_WORK_ID,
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

private fun pdfMatch() = RemotePaper(
    providerId = "openalex",
    providerRecordId = "W11",
    title = "Attention Is All You Need",
    identifiers = setOf(PaperIdentifier(IdentifierType.ARXIV, "1706.03762")),
    manifestations = listOf(RemoteManifestation(type = ManifestationType.PREPRINT, pdfUrl = "https://example.org/a.pdf")),
)

private fun savedPdfManifestation(pdfUrl: String) = PaperManifestation(
    id = ManifestationId("manifestation-saved"),
    workId = REPAIR_WORK_ID,
    type = ManifestationType.PREPRINT,
    sourceProvider = "openalex",
    sourceRecordId = "W11",
    landingPageUrl = "https://arxiv.org/abs/1706.03762",
    pdfUrl = pdfUrl,
    updatedAt = Instant.EPOCH,
)
