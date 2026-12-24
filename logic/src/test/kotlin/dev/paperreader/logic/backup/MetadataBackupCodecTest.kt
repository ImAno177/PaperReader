@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package dev.paperreader.logic.backup

import dev.paperreader.logic.data.SavedSearchRecordCodec
import dev.paperreader.logic.provider.RemotePaper
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.time.Instant
import kotlinx.serialization.protobuf.ProtoBuf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataBackupCodecTest {
    @Test
    fun `export suggests the documented backup file name`() {
        val summary = MetadataBackupSummary(0, 0, 0, 0, 0, 0, 0, 0, 0)
        assertEquals(
            "paper-reader-metadata.paperreader.backup",
            MetadataBackupExport(byteArrayOf(), summary, Instant.EPOCH).suggestedFileName,
        )
    }

    @Test
    fun `wire models preserve optional fields used by every backup section`() {
        val author = BackupAuthorProto(0, "Ada", "Ada", "Lovelace", "0000-0000")
        val identifier = BackupIdentifierProto("PROVIDER", "record", "source")
        val manifestation = BackupManifestationProto(
            sourceId = "m",
            type = "PREPRINT",
            sourceProvider = "arxiv",
            sourceRecordId = "1",
            version = "v1",
            landingPageUrl = "https://example.org/paper",
            pdfUrl = "https://example.org/paper.pdf",
            license = "CC-BY",
            publishedDateEpochDay = 1,
            updatedAtEpochMillis = 2,
        )
        val work = BackupWorkProto(
            sourceId = "w",
            title = "Paper",
            abstractText = "Abstract",
            subjects = listOf("cs"),
            publishedDateEpochDay = 1,
            createdAtEpochMillis = 1,
            updatedAtEpochMillis = 2,
            authors = listOf(author),
            identifiers = listOf(identifier),
            manifestations = listOf(manifestation),
        )
        val collection = BackupCollectionProto("Reading", 1, 1, 2)
        val membership = BackupMembershipProto("w", "Reading")
        val state = BackupReadingStateProto("w", "m", "a".repeat(64), "block", 3, 4, 0.5, "READING", 2)
        val history = BackupHistoryProto("w", 2, 3, 4)
        val bookmark = BackupBookmarkProto("w", "m", "a".repeat(64), 4, 2)
        val annotation = BackupAnnotationProto("a", "w", "a".repeat(64), "block", 0, 1, "p", "q", "s", 2, "n", "blue", 1, 2)
        val source = BackupSavedSearchSourceProto("arxiv", 2, 2, "RATE_LIMITED", 3)
        val hit = BackupSavedSearchHitProto("arxiv", "1", "a".repeat(64), "payload", "w", 2, 1, 2, true)
        val search = BackupSavedSearchProto("query", 1, listOf(source), listOf(hit))
        val value = MetadataBackupProto(
            FORMAT_MARKER,
            2,
            4,
            1,
            listOf(work),
            listOf(collection),
            listOf(membership),
            listOf(state),
            listOf(history),
            listOf(bookmark),
            listOf(annotation),
            listOf(search),
        )

        assertEquals(0, value.works.single().authors.single().position)
        assertEquals("CC-BY", value.works.single().manifestations.single().license)
        assertEquals(3, value.readingStates.single().characterOffset)
        assertTrue(value.savedSearches.single().hits.single().unread)
    }

    @Test
    fun `protobuf payload round trips in one entry zip`() {
        val value = fixture()

        val decoded = MetadataBackupCodec.decode(MetadataBackupCodec.encode(value))

        assertTrue(decoded is DecodedBackup.Valid)
        assertEquals(value, (decoded as DecodedBackup.Valid).value)
    }

    @Test
    fun `year precision survives backup and invalid date combinations are rejected`() {
        val value = fixture().let { it.copy(works = listOf(it.works.single().copy(publishedDateEpochDay = null, publicationYear = 2024))) }
        assertEquals(value, (MetadataBackupCodec.decode(MetadataBackupCodec.encode(value)) as DecodedBackup.Valid).value)
        val inconsistent = value.copy(works = listOf(value.works.single().copy(publishedDateEpochDay = 1)))
        assertThrows(MetadataBackupEncodingException::class.java) { MetadataBackupCodec.encode(inconsistent) }
    }

    @Test
    fun `multiline scientific text remains valid backup content`() {
        val work = fixture().works.single().copy(abstractText = "Line one\nLine two\twith a table")
        val annotation = annotation().copy(note = "First thought\nSecond thought", quoteExact = "A\nB")
        val value = fixture().copy(works = listOf(work), annotations = listOf(annotation))

        val decoded = MetadataBackupCodec.decode(MetadataBackupCodec.encode(value)) as DecodedBackup.Valid

        assertEquals(value, decoded.value)
    }

    @Test
    fun `older database version with current wire schema remains readable`() {
        val result = MetadataBackupCodec.decode(MetadataBackupCodec.encode(fixture().copy(databaseVersion = 1)))
        assertTrue(result is DecodedBackup.Valid)
    }

    @Test
    fun `schema one archives without saved searches remain readable`() {
        val result = MetadataBackupCodec.decode(
            MetadataBackupCodec.encode(fixture().copy(schemaVersion = 1, savedSearches = emptyList())),
        )

        assertTrue(result is DecodedBackup.Valid)
    }

    @Test
    fun `paper tags round trip and archives written before tags remain readable`() {
        val value = fixture().let { it.copy(works = listOf(it.works.single().copy(tags = listOf("Methods", "to read")))) }
        assertEquals(value, (MetadataBackupCodec.decode(MetadataBackupCodec.encode(value)) as DecodedBackup.Valid).value)

        val legacy = MetadataBackupCodec.decode(MetadataBackupCodec.encode(fixture().copy(schemaVersion = 1)))
        assertEquals(emptyList<String>(), (legacy as DecodedBackup.Valid).value.works.single().tags)
    }

    @Test
    fun `invalid and duplicate paper tags are rejected before restore`() {
        assertRejected(
            fixture().copy(works = listOf(fixtureWork().copy(tags = listOf("Methods", "methods")))),
            "duplicate_tag",
        )
        assertRejected(
            fixture().copy(works = listOf(fixtureWork().copy(tags = listOf(" padded ")))),
            "invalid_payload",
        )
        assertRejected(
            fixture().copy(works = listOf(fixtureWork().copy(tags = listOf("bad\tname")))),
            "invalid_payload",
        )
        assertRejected(
            fixture().copy(works = listOf(fixtureWork().copy(tags = (1..51).map { "tag-$it" }))),
            "invalid_payload",
        )
    }

    @Test
    fun `saved searches and bounded snapshots round trip`() {
        val value = fixture().copy(savedSearches = listOf(savedSearch()))

        val decoded = MetadataBackupCodec.decode(MetadataBackupCodec.encode(value)) as DecodedBackup.Valid

        assertEquals(value, decoded.value)
    }

    @Test
    fun `saved search wire data rejects unsupported schema dangling sources and changed snapshots`() {
        val savedSearch = savedSearch()
        assertRejected(fixture().copy(schemaVersion = 1, savedSearches = listOf(savedSearch)), "schema_feature_mismatch")
        assertRejected(
            fixture().copy(
                savedSearches = listOf(
                    savedSearch.copy(hits = listOf(savedSearch.hits.single().copy(providerId = "semanticscholar"))),
                ),
            ),
            "invalid_payload",
        )
        assertRejected(
            fixture().copy(
                savedSearches = listOf(
                    savedSearch.copy(hits = listOf(savedSearch.hits.single().copy(recordPayload = "changed"))),
                ),
            ),
            "invalid_payload",
        )
    }

    @Test
    fun `future schema and database versions are rejected before restore`() {
        assertRejected(fixture().copy(schemaVersion = 99), "schema_unsupported")
        assertRejected(fixture().copy(databaseVersion = 99), "database_unsupported")
    }

    @Test
    fun `truncated and oversized archives are rejected`() {
        val bytes = MetadataBackupCodec.encode(fixture())
        assertTrue(MetadataBackupCodec.decode(bytes.copyOf(bytes.size / 2)) is DecodedBackup.Invalid)
        assertEquals(
            "archive_too_large",
            (MetadataBackupCodec.decode(ByteArray(MAX_METADATA_BACKUP_ARCHIVE_BYTES + 1)) as DecodedBackup.Invalid)
                .error.code,
        )
    }

    @Test
    fun `archive envelope requires one non-directory metadata entry`() {
        assertEquals("missing_entry", (MetadataBackupCodec.decode(ByteArray(0)) as DecodedBackup.Invalid).error.code)
        assertEquals(
            "invalid_entry",
            (MetadataBackupCodec.decode(zipEntries("wrong", byteArrayOf(1))) as DecodedBackup.Invalid).error.code,
        )
        assertEquals(
            "empty_payload",
            (MetadataBackupCodec.decode(zipEntries(METADATA_BACKUP_ENTRY_NAME, byteArrayOf())) as DecodedBackup.Invalid).error.code,
        )
        assertEquals(
            "extra_entry",
            (MetadataBackupCodec.decode(
                zipEntries(
                    METADATA_BACKUP_ENTRY_NAME,
                    byteArrayOf(1),
                    "extra",
                    byteArrayOf(2),
                ),
            ) as DecodedBackup.Invalid).error.code,
        )
        assertEquals(
            "malformed_payload",
            (MetadataBackupCodec.decode(zipEntries(METADATA_BACKUP_ENTRY_NAME, byteArrayOf(1, 2, 3))) as DecodedBackup.Invalid)
                .error.code,
        )
    }

    @Test
    fun `identifierless work and dangling references are rejected`() {
        assertRejected(
            fixture().copy(works = listOf(fixtureWork().copy(identifiers = emptyList()))),
            "identifierless_work",
        )
        assertRejected(
            fixture().copy(
                collections = listOf(collection()),
                memberships = listOf(BackupMembershipProto("missing", "Reading list")),
            ),
            "invalid_payload",
        )
        assertRejected(
            fixture().copy(bookmarks = listOf(bookmark().copy(manifestationSourceId = "missing"))),
            "invalid_payload",
        )
        assertRejected(
            fixture().copy(annotations = listOf(annotation().copy(workSourceId = "missing"))),
            "invalid_payload",
        )
    }

    @Test
    fun `identifierless local PDF uses one exact SHA identity`() {
        val local = fixtureWork().copy(
            identifiers = emptyList(),
            manifestations = listOf(
                BackupManifestationProto(
                    sourceId = "m-local-${"a".repeat(64)}",
                    type = "OTHER",
                    sourceProvider = "local-pdf",
                    sourceRecordId = "a".repeat(64),
                    updatedAtEpochMillis = 1,
                ),
            ),
        )

        assertTrue(
            MetadataBackupCodec.decode(MetadataBackupCodec.encode(fixture().copy(works = listOf(local))))
                is DecodedBackup.Valid,
        )
        assertRejected(
            fixture().copy(
                works = listOf(
                    local,
                    local.copy(
                        sourceId = "w-second",
                        manifestations = local.manifestations.map { it.copy(sourceId = "m-second") },
                    ),
                ),
            ),
            "duplicate_alias",
        )
    }

    @Test
    fun `all document hashes must be canonical lowercase SHA-256`() {
        assertRejected(
            fixture().copy(readingStates = listOf(readingState().copy(documentSha256 = "bad"))),
            "invalid_payload",
        )
        assertRejected(
            fixture().copy(bookmarks = listOf(bookmark().copy(documentSha256 = "A".repeat(64)))),
            "invalid_payload",
        )
        assertRejected(
            fixture().copy(annotations = listOf(annotation().copy(documentSha256 = "A".repeat(64)))),
            "invalid_payload",
        )
    }

    @Test
    fun `duplicate relational records are rejected instead of collapsed by Room`() {
        val collection = collection()
        val membership = BackupMembershipProto("w-old", collection.name)
        assertRejected(
            fixture().copy(collections = listOf(collection), memberships = listOf(membership, membership)),
            "duplicate_membership",
        )
        val state = readingState()
        assertRejected(fixture().copy(readingStates = listOf(state, state)), "invalid_payload")
        val history = BackupHistoryProto("w-old", 1, 1, 1)
        assertRejected(fixture().copy(histories = listOf(history, history)), "invalid_payload")
        val bookmark = bookmark()
        assertRejected(fixture().copy(bookmarks = listOf(bookmark, bookmark)), "duplicate_bookmark")
        val annotation = annotation()
        assertRejected(fixture().copy(annotations = listOf(annotation, annotation)), "duplicate_annotation")
    }

    @Test
    fun `duplicate author positions and logical manifestations are rejected`() {
        val author = BackupAuthorProto(0, "Ada Lovelace")
        assertRejected(
            fixture().copy(works = listOf(fixtureWork().copy(authors = listOf(author, author)))),
            "invalid_payload",
        )
        val manifestation = fixtureWork().manifestations.single()
        assertRejected(
            fixture().copy(
                works = listOf(
                    fixtureWork().copy(
                        manifestations = listOf(manifestation, manifestation.copy(sourceId = "m-copy")),
                    ),
                ),
            ),
            "duplicate_manifestation",
        )
    }

    @Test
    fun `control characters cannot enter identity keys`() {
        assertRejected(
            fixture().copy(works = listOf(fixtureWork().copy(sourceId = "work\u001fother"))),
            "invalid_payload",
        )
        assertRejected(
            fixture().copy(
                works = listOf(
                    fixtureWork().copy(
                        manifestations = listOf(
                            fixtureWork().manifestations.single().copy(sourceRecordId = "record\u001fother"),
                        ),
                    ),
                ),
            ),
            "invalid_payload",
        )
    }

    @Test
    fun `timestamps outside supported Instant range are rejected`() {
        assertRejected(fixture().copy(createdAtEpochMillis = Long.MAX_VALUE), "invalid_time")
        assertRejected(
            fixture().copy(collections = listOf(collection().copy(updatedAtEpochMillis = Long.MAX_VALUE))),
            "invalid_payload",
        )
    }

    @Test
    fun `local save time may be newer than provider metadata update time`() {
        val work = fixtureWork().copy(
            createdAtEpochMillis = 2_000,
            updatedAtEpochMillis = 1_000,
        )

        val decoded = MetadataBackupCodec.decode(
            MetadataBackupCodec.encode(fixture().copy(works = listOf(work))),
        )

        assertTrue(decoded is DecodedBackup.Valid)
    }

    @Test
    fun `encoder reports a typed payload size failure`() {
        val largeText = "x".repeat(200_000)
        val works = (0 until 45).map { index ->
            fixtureWork().copy(
                sourceId = "work-$index",
                abstractText = largeText,
                identifiers = listOf(BackupIdentifierProto("DOI", "10.1000/large-$index")),
                manifestations = emptyList(),
            )
        }

        val failure = assertThrows(MetadataBackupEncodingException::class.java) {
            MetadataBackupCodec.encode(fixture().copy(works = works))
        }

        assertEquals("payload_too_large", failure.rejection.code)
    }

    @Test
    fun `encoder maps malformed local enums identifiers and timestamps to typed rejection`() {
        val invalidValues = listOf(
            fixture().copy(
                works = listOf(
                    fixtureWork().copy(
                        identifiers = listOf(BackupIdentifierProto("NOT_AN_IDENTIFIER_TYPE", "value")),
                    ),
                ),
            ),
            fixture().copy(
                works = listOf(
                    fixtureWork().copy(
                        identifiers = listOf(BackupIdentifierProto("DOI", "not-a-doi")),
                    ),
                ),
            ),
            fixture().copy(
                works = listOf(fixtureWork().copy(updatedAtEpochMillis = Long.MAX_VALUE)),
            ),
        )

        invalidValues.forEach { value ->
            val failure = assertThrows(MetadataBackupEncodingException::class.java) {
                MetadataBackupCodec.encode(value)
            }
            assertEquals("invalid_local_data", failure.rejection.code)
        }
    }

    @Test
    fun `unsafe manifestation URLs are rejected on export and import`() {
        val manifestation = fixtureWork().manifestations.single().copy(
            landingPageUrl = "javascript:alert(1)",
            pdfUrl = "file:///private/paper.pdf",
        )
        val value = fixture().copy(
            works = listOf(fixtureWork().copy(manifestations = listOf(manifestation))),
        )

        val exportFailure = assertThrows(MetadataBackupEncodingException::class.java) {
            MetadataBackupCodec.encode(value)
        }
        assertEquals("invalid_local_data", exportFailure.rejection.code)
        assertRejected(value, "invalid_payload")
    }

    private fun assertRejected(value: MetadataBackupProto, expectedCode: String) {
        val result = MetadataBackupCodec.decode(rawArchive(value))
        assertTrue("Expected invalid backup, got $result", result is DecodedBackup.Invalid)
        assertEquals(expectedCode, (result as DecodedBackup.Invalid).error.code)
    }

    private fun rawArchive(value: MetadataBackupProto): ByteArray {
        val payload = ProtoBuf.encodeToByteArray(MetadataBackupProto.serializer(), value)
        return ByteArrayOutputStream().use { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry(METADATA_BACKUP_ENTRY_NAME))
                zip.write(payload)
                zip.closeEntry()
            }
            output.toByteArray()
        }
    }

    private fun zipEntries(vararg entries: Any): ByteArray = ByteArrayOutputStream().use { output ->
        ZipOutputStream(output).use { zip ->
            entries.toList().chunked(2).forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name as String))
                zip.write(bytes as ByteArray)
                zip.closeEntry()
            }
        }
        output.toByteArray()
    }

    private fun fixture() = MetadataBackupProto(
        formatMarker = FORMAT_MARKER,
        schemaVersion = METADATA_BACKUP_SCHEMA_VERSION,
        databaseVersion = METADATA_BACKUP_DATABASE_VERSION,
        createdAtEpochMillis = 1,
        works = listOf(fixtureWork()),
    )

    private fun fixtureWork() = BackupWorkProto(
        sourceId = "w-old",
        title = "Paper",
        createdAtEpochMillis = 1,
        updatedAtEpochMillis = 1,
        identifiers = listOf(BackupIdentifierProto("DOI", "10.1000/example")),
        manifestations = listOf(
            BackupManifestationProto(
                sourceId = "m-old",
                type = "PREPRINT",
                sourceProvider = "arxiv",
                sourceRecordId = "1234.5678",
                updatedAtEpochMillis = 1,
            ),
        ),
    )

    private fun collection() = BackupCollectionProto("Reading list", 0, 1, 1)

    private fun readingState() = BackupReadingStateProto(
        workSourceId = "w-old",
        manifestationSourceId = "m-old",
        documentSha256 = "a".repeat(64),
        characterOffset = 0,
        pageIndex = 0,
        progression = 0.25,
        status = "READING",
        updatedAtEpochMillis = 1,
    )

    private fun bookmark() = BackupBookmarkProto(
        workSourceId = "w-old",
        manifestationSourceId = "m-old",
        documentSha256 = "a".repeat(64),
        pageIndex = 0,
        createdAtEpochMillis = 1,
    )

    private fun annotation() = BackupAnnotationProto(
        id = "annotation-1",
        workSourceId = "w-old",
        documentSha256 = "a".repeat(64),
        blockId = "page-0",
        startOffset = 0,
        endOffset = 4,
        quotePrefix = "",
        quoteExact = "Text",
        quoteSuffix = "",
        pageIndex = 0,
        note = "Note",
        createdAtEpochMillis = 1,
        updatedAtEpochMillis = 1,
    )

    private fun savedSearch(): BackupSavedSearchProto {
        val payload = SavedSearchRecordCodec.encode(
            RemotePaper(
                providerId = "arxiv",
                providerRecordId = "1234.5678",
                title = "Paper",
            ),
        )
        return BackupSavedSearchProto(
            queryText = "graph learning",
            createdAtEpochMillis = 1,
            sources = listOf(
                BackupSavedSearchSourceProto(
                    providerId = "arxiv",
                    lastCheckedAtEpochMillis = 2,
                    lastSuccessAtEpochMillis = 2,
                ),
            ),
            hits = listOf(
                BackupSavedSearchHitProto(
                    providerId = "arxiv",
                    providerRecordId = "1234.5678",
                    fingerprint = SavedSearchRecordCodec.fingerprint(payload),
                    recordPayload = payload,
                    linkedWorkSourceId = "w-old",
                    firstSeenAtEpochMillis = 2,
                    lastSeenAtEpochMillis = 2,
                    unread = true,
                ),
            ),
        )
    }
}
