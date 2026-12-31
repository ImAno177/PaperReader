package dev.paperreader.logic.data

import dev.paperreader.logic.domain.ManifestationType
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.provider.RemoteManifestation
import dev.paperreader.logic.provider.RemotePaper
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryMappersTest {
    @Test
    fun `manifestations that share a key keep distinct ids across saves`() {
        val paper = RemotePaper(
            providerId = "example",
            providerRecordId = "record-1",
            title = "Paper",
            manifestations = listOf(
                RemoteManifestation(ManifestationType.OTHER, landingPageUrl = "https://example.org/a"),
                RemoteManifestation(ManifestationType.OTHER, landingPageUrl = "https://example.org/b"),
            ),
        )
        val first = paper.toEntities(WorkId("w1"), Instant.EPOCH, emptyList(), emptyList()).manifestations
        assertEquals(2, first.map { it.id }.toSet().size)

        val again = paper.toEntities(WorkId("w1"), Instant.EPOCH, emptyList(), first).manifestations
        assertEquals(first.map { it.id }.toSet(), again.map { it.id }.toSet())
    }
}
