package dev.paperreader.logic.storage

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileStorageSupportTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `sha256Hex of a file stream matches the known SHA-256 of its bytes`() {
        val file = tempFolder.root.toPath().resolve("abc.pdf")
        Files.writeString(file, "abc")

        val hex = Files.newInputStream(file).use { it.sha256Hex() }

        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hex)
    }

    @Test
    fun `sha256Hex of an empty file is the SHA-256 of no bytes`() {
        val file = tempFolder.root.toPath().resolve("empty.pdf")
        Files.write(file, ByteArray(0))

        val hex = Files.newInputStream(file).use { it.sha256Hex() }

        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", hex)
    }

    @Test
    fun `sha256Hex hashes across buffer boundaries and reports every chunk`() {
        val bytes = ByteArray(STREAM_BUFFER_BYTES * 2 + 5) { (it * 31).toByte() }
        var reported = 0L

        val hex = ByteArrayInputStream(bytes).sha256Hex { _, length -> reported += length }

        assertEquals(bytes.size.toLong(), reported)
        assertEquals(sha256Hex(bytes), hex)
    }

    @Test
    fun `sha256Hex rejects a stream that returns zero bytes instead of spinning`() {
        val stalled = object : InputStream() {
            override fun read(): Int = 0
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = 0
        }

        assertThrows(EmptyStreamReadException::class.java) { stalled.sha256Hex() }
    }

    @Test
    fun `sha256Hex stops between chunks once its coroutine is cancelled`() {
        var reads = 0
        val endless = object : InputStream() {
            override fun read(): Int = 0x61
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                reads += 1
                buffer.fill(0x61, offset, offset + length)
                return length
            }
        }

        assertThrows(CancellationException::class.java) {
            runBlocking {
                val job = checkNotNull(coroutineContext[Job])
                endless.sha256Hex(checkActive = { currentCoroutineContext().ensureActive() }) { _, _ ->
                    if (reads == 2) job.cancel()
                }
            }
        }

        assertEquals(2, reads)
    }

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
