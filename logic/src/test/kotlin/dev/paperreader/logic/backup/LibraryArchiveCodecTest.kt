package dev.paperreader.logic.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryArchiveCodecTest {
    @Test
    fun `archive round trips metadata and documents`() = runBlocking {
        val pdf = "%PDF-1.7\npaper".toByteArray()
        val document = archiveDocument(pdf)
        val manifest = LibraryArchiveManifest(createdAtEpochMillis = 123, documents = listOf(document))
        val output = ByteArrayOutputStream()
        val metadata = "metadata backup".toByteArray()

        LibraryArchiveCodec.write(metadata, manifest, output) { ByteArrayInputStream(pdf) }

        val destination = Files.createTempDirectory("library-archive-round-trip")
        try {
            val decoded = LibraryArchiveCodec.read(ByteArrayInputStream(output.toByteArray()), destination)
            assertEquals(manifest, decoded.manifest)
            assertArrayEquals(metadata, decoded.metadata)
            assertEquals(setOf(document), decoded.documents.keys)
            assertArrayEquals(pdf, Files.readAllBytes(requireNotNull(decoded.documents[document])))
        } finally {
            deleteTree(destination)
        }
    }

    @Test
    fun `invalid archives are rejected and leave no extracted files`() {
        val pdf = "%PDF-1.7\npaper".toByteArray()
        val empty = LibraryArchiveManifest(createdAtEpochMillis = 1)
        val valid = archiveBytes(empty, byteArrayOf(1), emptyList())
        val invalidArchives = listOf(
            valid.copyOf(valid.size - 8),
            archiveBytes(empty, byteArrayOf(1), listOf("unexpected.bin" to byteArrayOf(2))),
            oneDocument(archiveDocument(pdf, entryName = "../paper.pdf"), pdf),
            oneDocument(archiveDocument(pdf).copy(sha256 = "0".repeat(64), entryName = "documents/0-${"0".repeat(64)}.pdf"), pdf),
            oneDocument(archiveDocument(pdf).copy(byteLength = pdf.size.toLong() + 1), pdf),
            "not a pdf".toByteArray().let { oneDocument(archiveDocument(it), it) },
        )
        val destination = Files.createTempDirectory("library-archive-invalid")
        try {
            invalidArchives.forEach { archive ->
                val failure = assertThrowsArchive { LibraryArchiveCodec.read(ByteArrayInputStream(archive), destination) }
                assertEquals(LibraryArchiveFailure.INVALID_ARCHIVE, failure.reason)
                assertTrue(directoryIsEmpty(destination))
            }
        } finally {
            deleteTree(destination)
        }
    }

    private fun oneDocument(document: ArchiveDocument, bytes: ByteArray) = archiveBytes(
        LibraryArchiveManifest(createdAtEpochMillis = 1, documents = listOf(document)),
        byteArrayOf(1),
        listOf(document.entryName to bytes),
    )

    private fun archiveDocument(
        bytes: ByteArray,
        entryName: String = "documents/0-${bytes.sha256()}.pdf",
    ) = ArchiveDocument(
        workSourceId = "work:1",
        manifestationSourceId = "manifestation:1",
        sha256 = bytes.sha256(),
        byteLength = bytes.size.toLong(),
        entryName = entryName,
    )

    private fun archiveBytes(
        manifest: LibraryArchiveManifest,
        metadata: ByteArray,
        documents: List<Pair<String, ByteArray>>,
    ): ByteArray = ByteArrayOutputStream().also { output ->
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("library.json"))
            zip.write(TEST_JSON.encodeToString(LibraryArchiveManifest.serializer(), manifest).toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("metadata.backup"))
            zip.write(metadata)
            zip.closeEntry()
            for ((name, bytes) in documents) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }.toByteArray()

    private fun assertThrowsArchive(block: suspend () -> Unit): LibraryArchiveException {
        val failure = runCatching { runBlocking { block() } }.exceptionOrNull()
        assertNotNull("expected archive rejection", failure)
        assertTrue("expected LibraryArchiveException, got $failure", failure is LibraryArchiveException)
        return failure as LibraryArchiveException
    }

    private fun directoryIsEmpty(directory: Path): Boolean =
        Files.newDirectoryStream(directory).use { !it.iterator().hasNext() }

    private fun deleteTree(path: Path) {
        if (!Files.exists(path)) return
        Files.walk(path).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists) }
    }

    private fun ByteArray.sha256(): String =
        java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(this))

    private companion object {
        val TEST_JSON = Json { encodeDefaults = true }
    }
}
