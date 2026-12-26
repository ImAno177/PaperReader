package dev.paperreader.logic.storage

import java.io.IOException
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal const val STREAM_BUFFER_BYTES = 64 * 1024

internal class EmptyStreamReadException : IOException("Stream returned an empty read")

private val HEX_DIGITS = "0123456789abcdef".toCharArray()

internal fun ByteArray.toLowerHex(): String {
    val chars = CharArray(size * 2)
    for (index in indices) {
        val value = this[index].toInt() and 0xff
        chars[index * 2] = HEX_DIGITS[value ushr 4]
        chars[index * 2 + 1] = HEX_DIGITS[value and 0x0f]
    }
    return String(chars)
}

internal fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).toLowerHex()

internal inline fun InputStream.sha256Hex(
    checkActive: () -> Unit = {},
    buffer: ByteArray = ByteArray(STREAM_BUFFER_BYTES),
    onChunk: (buffer: ByteArray, length: Int) -> Unit = { _, _ -> },
): String {
    val digest = MessageDigest.getInstance("SHA-256")
    while (true) {
        checkActive()
        val read = read(buffer)
        if (read < 0) break
        if (read == 0) throw EmptyStreamReadException()
        digest.update(buffer, 0, read)
        onChunk(buffer, read)
    }
    return digest.digest().toLowerHex()
}

internal fun sha256Hex(value: String): String =
    sha256Hex(value.toByteArray(Charsets.UTF_8))

internal fun moveAtomically(source: Path, destination: Path, replaceExisting: Boolean = true) {
    if (!replaceExisting && Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
        throw FileAlreadyExistsException(destination.toString())
    }
    try {
        if (replaceExisting) {
            Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } else {
            Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE)
        }
    } catch (_: AtomicMoveNotSupportedException) {
        if (replaceExisting) {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING)
        } else {
            Files.move(source, destination)
        }
    }
}
