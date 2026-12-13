package dev.paperreader.logic.storage

import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileStorageSupportTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `toLowerHex converts every byte value to padded lowercase hex`() {
        val bytes = byteArrayOf(0x00, 0x0f, 0x10, 0x7f, 0x80.toByte(), 0xff.toByte())
        assertEquals("000f107f80ff", bytes.toLowerHex())
        assertEquals("", byteArrayOf().toLowerHex())
    }

    @Test
    fun `sha256Hex matches known SHA-256 vectors for bytes and UTF-8 strings`() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            sha256Hex(byteArrayOf()),
        )
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            sha256Hex("abc"),
        )
        assertEquals(
            sha256Hex("paperreader".toByteArray(Charsets.UTF_8)),
            sha256Hex("paperreader"),
        )
    }

    @Test
    fun `moveAtomically honors replaceExisting true and false`() {
        val dir = tempFolder.root.toPath()
        val firstSource = dir.resolve("first.tmp")
        val target = dir.resolve("target.bin")
        Files.writeString(firstSource, "first")
        Files.writeString(target, "previous")

        moveAtomically(firstSource, target, replaceExisting = true)
        assertEquals("first", Files.readString(target))

        val secondSource = dir.resolve("second.tmp")
        Files.writeString(secondSource, "second")
        assertThrows(FileAlreadyExistsException::class.java) {
            moveAtomically(secondSource, target, replaceExisting = false)
        }
        assertEquals("first", Files.readString(target))
    }
}
