package dev.paperreader.app.ui.screen

import dev.paperreader.app.ui.model.LibraryTransferFailure
import dev.paperreader.logic.backup.LibraryArchiveException
import dev.paperreader.logic.backup.LibraryArchiveFailure
import dev.paperreader.logic.interop.MAX_BIBLIOGRAPHY_INPUT_BYTES
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LibraryTransferMappingTest {
    @Test
    fun `failures map to the reason the user sees`() {
        val fallback = LibraryTransferFailure.EXPORT_FAILED
        assertEquals(LibraryTransferFailure.FILE_TOO_LARGE, mapTransferFailure(BibliographyInputTooLargeException(), fallback))
        assertEquals(
            LibraryTransferFailure.INCOMPLETE_FILE_MAY_REMAIN,
            mapTransferFailure(IncompleteFileWriteException(IOException("disk full")), fallback),
        )
        assertEquals(LibraryTransferFailure.FILE_UNAVAILABLE, mapTransferFailure(IOException("gone"), fallback))
        assertEquals(
            LibraryTransferFailure.FILE_TOO_LARGE,
            mapTransferFailure(IllegalArgumentException("Input exceeds its Size Limit"), fallback),
        )
        assertEquals(fallback, mapTransferFailure(IllegalArgumentException("bad header"), fallback))
        assertEquals(fallback, mapTransferFailure(IllegalStateException("closed"), fallback))
    }

    @Test
    fun `archive failures keep their own reason`() {
        val expected = mapOf(
            LibraryArchiveFailure.LIMIT_EXCEEDED to LibraryTransferFailure.FILE_TOO_LARGE,
            LibraryArchiveFailure.FILE_UNAVAILABLE to LibraryTransferFailure.FILE_UNAVAILABLE,
            LibraryArchiveFailure.INVALID_ARCHIVE to LibraryTransferFailure.INVALID_OR_UNSUPPORTED,
            LibraryArchiveFailure.EXPORT_FAILED to LibraryTransferFailure.EXPORT_FAILED,
            LibraryArchiveFailure.RESTORE_FAILED to LibraryTransferFailure.RESTORE_FAILED,
        )
        assertEquals(LibraryArchiveFailure.entries.toSet(), expected.keys)
        expected.forEach { (reason, failure) ->
            assertEquals(failure, mapTransferFailure(LibraryArchiveException(reason), LibraryTransferFailure.IMPORT_FAILED))
        }
    }

    @Test
    fun `bibliography reads stop at the input limit`() = runBlocking {
        val small = "@article{a, title={A}}".toByteArray()
        assertArrayEquals(small, readBibliographyBounded(ByteArrayInputStream(small)))
        val limit = ByteArray(MAX_BIBLIOGRAPHY_INPUT_BYTES)
        assertEquals(MAX_BIBLIOGRAPHY_INPUT_BYTES, readBibliographyBounded(ByteArrayInputStream(limit)).size)
        assertThrows(BibliographyInputTooLargeException::class.java) {
            runBlocking { readBibliographyBounded(ByteArrayInputStream(ByteArray(MAX_BIBLIOGRAPHY_INPUT_BYTES + 1))) }
        }
        val stalled = object : InputStream() {
            override fun read(): Int = 0
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = 0
        }
        assertThrows(IOException::class.java) { runBlocking { readBibliographyBounded(stalled) } }
        Unit
    }
}
