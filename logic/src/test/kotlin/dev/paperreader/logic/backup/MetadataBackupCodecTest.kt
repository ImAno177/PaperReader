@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package dev.paperreader.logic.backup

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.protobuf.ProtoBuf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MetadataBackupCodecTest {
    @Test
    fun `backup round trips works collections reading state and annotations`() {
        val value = fixture()

        val decoded = MetadataBackupCodec.decode(MetadataBackupCodec.encode(value))

        assertEquals(DecodedBackup.Valid(value), decoded)
    }

    @Test
    fun `backup from a future schema or database version is rejected`() {
        assertEquals("schema_unsupported", rejectionCode(fixture().copy(schemaVersion = 99)))
        assertEquals("database_unsupported", rejectionCode(fixture().copy(databaseVersion = 99)))
    }

    @Test
    fun `truncated and oversized backups are rejected`() {
        val bytes = MetadataBackupCodec.encode(fixture())

        assertEquals(DecodedBackup.Invalid::class, MetadataBackupCodec.decode(bytes.copyOf(bytes.size / 2))::class)
        val oversized = MetadataBackupCodec.decode(ByteArray(MAX_METADATA_BACKUP_ARCHIVE_BYTES + 1))
        assertEquals("archive_too_large", (oversized as DecodedBackup.Invalid).error.code)
    }

    @Test
    fun `unsafe manifestation URLs are rejected on export and import`() {
        val manifestation = work().manifestations.single().copy(
            landingPageUrl = "javascript:alert(1)",
            pdfUrl = "file:///private/paper.pdf",
        )
        val value = fixture().copy(works = listOf(work().copy(manifestations = listOf(manifestation))))

        val exportFailure = assertThrows(MetadataBackupEncodingException::class.java) { MetadataBackupCodec.encode(value) }

        assertEquals("invalid_local_data", exportFailure.rejection.code)
        assertEquals("invalid_payload", rejectionCode(value))
    }

    private fun rejectionCode(value: MetadataBackupProto): String {
        val payload = ProtoBuf.encodeToByteArray(MetadataBackupProto.serializer(), value)
        val archive = ByteArrayOutputStream().use { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry(METADATA_BACKUP_ENTRY_NAME))
                zip.write(payload)
                zip.closeEntry()
            }
            output.toByteArray()
        }
        return (MetadataBackupCodec.decode(archive) as DecodedBackup.Invalid).error.code
    }

    private fun fixture() = MetadataBackupProto(
        formatMarker = FORMAT_MARKER,
        schemaVersion = METADATA_BACKUP_SCHEMA_VERSION,
        databaseVersion = METADATA_BACKUP_DATABASE_VERSION,
        createdAtEpochMillis = 1,
        works = listOf(work()),
        collections = listOf(BackupCollectionProto("Reading list", 0, 1, 1)),
        readingStates = listOf(
            BackupReadingStateProto("w", "m", HASH, characterOffset = 0, pageIndex = 0, progression = 0.25,
                status = "READING", updatedAtEpochMillis = 1),
        ),
        annotations = listOf(
            BackupAnnotationProto("annotation-1", "w", HASH, "page-0", 0, 4, "", "Text", "", 0, "Note",
                createdAtEpochMillis = 1, updatedAtEpochMillis = 1),
        ),
    )

    private fun work() = BackupWorkProto(
        sourceId = "w",
        title = "Paper",
        createdAtEpochMillis = 1,
        updatedAtEpochMillis = 1,
        paperNote = "Compare with section 4",
        readLaterPosition = 0,
        identifiers = listOf(BackupIdentifierProto("DOI", "10.1000/example")),
        manifestations = listOf(BackupManifestationProto("m", "PREPRINT", "arxiv", "1234.5678", updatedAtEpochMillis = 1)),
    )

    private companion object {
        val HASH = "a".repeat(64)
    }
}
