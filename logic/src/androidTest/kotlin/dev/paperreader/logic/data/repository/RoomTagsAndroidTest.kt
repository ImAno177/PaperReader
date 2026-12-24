package dev.paperreader.logic.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.paperreader.logic.data.LibraryDatabase
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.PaperTag
import dev.paperreader.logic.domain.TagId
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.repository.AddPaperTagResult
import dev.paperreader.logic.domain.repository.DeleteTagResult
import dev.paperreader.logic.domain.repository.RemovePaperResult
import dev.paperreader.logic.domain.repository.RemovePaperTagResult
import dev.paperreader.logic.domain.repository.RenameTagResult
import dev.paperreader.logic.provider.RemotePaper
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomTagsAndroidTest {
    private lateinit var database: LibraryDatabase
    private lateinit var library: RoomLibraryRepository
    private lateinit var tags: RoomTagRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        library = RoomLibraryRepository(database, FIXED_CLOCK)
        tags = RoomTagRepository(database, FIXED_CLOCK)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun tagNamesAreUniqueCaseInsensitivelyAfterTrimming() = runBlocking {
        val workId = library.save(remotePaper("paper-1", "10.1000/tags-1"))
        val other = library.save(remotePaper("paper-2", "10.1000/tags-2"))
        val created = tags.addToPaper(workId, "  Methods  ") as AddPaperTagResult.Added

        assertEquals("Methods", created.tag.name)
        assertEquals(
            AddPaperTagResult.AlreadyAttached(created.tag),
            tags.addToPaper(workId, "METHODS"),
        )
        val attachedToOther = tags.addToPaper(other, "methods") as AddPaperTagResult.Added
        assertEquals(created.tag.id, attachedToOther.tag.id)
        assertEquals(AddPaperTagResult.InvalidName, tags.addToPaper(workId, "   "))
        assertEquals(AddPaperTagResult.InvalidName, tags.addToPaper(workId, "x".repeat(65)))
        assertEquals(AddPaperTagResult.InvalidName, tags.addToPaper(workId, "bad\nname"))

        val summaries = tags.summaries.first()
        assertEquals(listOf("Methods"), summaries.map { it.tag.name })
        assertEquals(listOf(2), summaries.map { it.paperCount })
    }

    @Test
    fun renameToExistingNameMergesPapersIntoTheExistingTag() = runBlocking {
        val first = library.save(remotePaper("paper-1", "10.1000/merge-1"))
        val second = library.save(remotePaper("paper-2", "10.1000/merge-2"))
        val draft = (tags.addToPaper(first, "draft") as AddPaperTagResult.Added).tag
        val review = (tags.addToPaper(first, "review") as AddPaperTagResult.Added).tag
        tags.addToPaper(second, "draft")

        val merged = tags.rename(draft.id, "Review") as RenameTagResult.Merged

        assertEquals(review.id, merged.tag.id)
        assertEquals(listOf("Review"), tags.summaries.first().map { it.tag.name })
        assertEquals(listOf(2), tags.summaries.first().map { it.paperCount })
        assertEquals(listOf("Review"), library.get(first)?.tags?.map(PaperTag::name))
        assertEquals(listOf("Review"), library.get(second)?.tags?.map(PaperTag::name))
    }

    @Test
    fun composedAndDecomposedTagNamesResolveToOneTag() = runBlocking {
        val first = library.save(remotePaper("paper-1", "10.1000/nfc-1"))
        val second = library.save(remotePaper("paper-2", "10.1000/nfc-2"))
        val composed = "Nguy\u1ec5n"
        val decomposed = "Nguye\u0302\u0303n"

        val created = tags.addToPaper(first, decomposed) as AddPaperTagResult.Added
        assertEquals(composed, created.tag.name)
        assertEquals(AddPaperTagResult.AlreadyAttached(created.tag), tags.addToPaper(first, composed))
        assertEquals(created.tag.id, (tags.addToPaper(second, composed) as AddPaperTagResult.Added).tag.id)
        assertEquals(listOf(composed), tags.summaries.first().map { it.tag.name })
        assertEquals(listOf(2), tags.summaries.first().map { it.paperCount })
    }

    @Test
    fun renameWithoutCollisionKeepsIdentityAndChangesCase() = runBlocking {
        val workId = library.save(remotePaper("paper-1", "10.1000/rename-1"))
        val tag = (tags.addToPaper(workId, "ml") as AddPaperTagResult.Added).tag

        val renamed = tags.rename(tag.id, "ML") as RenameTagResult.Renamed

        assertEquals(tag.id, renamed.tag.id)
        assertEquals("ML", renamed.tag.name)
        assertEquals(tag.createdAt, renamed.tag.createdAt)
        assertEquals(RenameTagResult.NotFound, tags.rename(TagId(tag.id.value + 100), "other"))
        assertEquals(RenameTagResult.InvalidName, tags.rename(tag.id, " "))
    }

    @Test
    fun deletingPaperCascadesItsTagLinksAndKeepsTheTagForOthers() = runBlocking {
        val workId = library.save(remotePaper("paper-1", "10.1000/cascade-1"))
        val other = library.save(remotePaper("paper-2", "10.1000/cascade-2"))
        val shared = (tags.addToPaper(workId, "shared") as AddPaperTagResult.Added).tag
        tags.addToPaper(other, "shared")

        assertEquals(RemovePaperResult.Removed, library.remove(workId))

        assertEquals(listOf(1), tags.summaries.first().map { it.paperCount })
        assertEquals(listOf(shared.name), library.get(other)?.tags?.map(PaperTag::name))
        assertEquals(RemovePaperTagResult.NotFound, tags.removeFromPaper(workId, shared.id))
    }

    @Test
    fun removingAndDeletingTagsUpdatesPapers() = runBlocking {
        val workId = library.save(remotePaper("paper-1", "10.1000/delete-1"))
        val keep = (tags.addToPaper(workId, "keep") as AddPaperTagResult.Added).tag
        val drop = (tags.addToPaper(workId, "drop") as AddPaperTagResult.Added).tag

        assertEquals(RemovePaperTagResult.Removed, tags.removeFromPaper(workId, drop.id))
        assertEquals(listOf(keep.name), library.get(workId)?.tags?.map(PaperTag::name))
        assertEquals(DeleteTagResult.Deleted, tags.delete(keep.id))
        assertEquals(DeleteTagResult.NotFound, tags.delete(keep.id))
        assertEquals(emptyList<PaperTag>(), library.get(workId)?.tags)
        assertEquals(emptyList<PaperTag>(), tags.observePaperTags(workId).first())
    }

    @Test
    fun paperTagCapRejectsNewTagsButNotExistingOnes() = runBlocking {
        val workId = library.save(remotePaper("paper-1", "10.1000/cap-1"))
        val attached = (1..50).map { index ->
            (tags.addToPaper(workId, "tag-%02d".format(index)) as AddPaperTagResult.Added).tag
        }

        assertEquals(AddPaperTagResult.LimitReached, tags.addToPaper(workId, "one-too-many"))
        assertEquals(
            AddPaperTagResult.AlreadyAttached(attached.first()),
            tags.addToPaper(workId, "TAG-01"),
        )
        assertEquals(50, library.get(workId)?.tags?.size)
    }

    @Test
    fun unknownPaperIsReportedWithoutCreatingTag() = runBlocking {
        assertEquals(
            AddPaperTagResult.PaperNotFound,
            tags.addToPaper(WorkId("missing-work"), "orphan"),
        )
        assertEquals(emptyList<PaperTag>(), tags.summaries.first().map { it.tag })
        assertNull(library.get(WorkId("missing-work")))
    }

    private fun remotePaper(recordId: String, doi: String) = RemotePaper(
        providerId = "fixture",
        providerRecordId = recordId,
        title = "Tagged paper $recordId",
        identifiers = setOf(PaperIdentifier(IdentifierType.DOI, doi)),
    )

    private companion object {
        val FIXED_CLOCK: Clock = Clock.fixed(
            Instant.parse("2026-08-12T00:00:00Z"),
            ZoneOffset.UTC,
        )
    }
}
