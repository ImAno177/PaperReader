package dev.paperreader.logic.reader

import java.io.DataInputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import java.util.Locale

internal fun String.normalizedMediaType(): String = substringBefore(';').trim().lowercase(Locale.ROOT)

internal fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
    .digest(bytes)
    .toHexString()

internal fun moveAtomically(source: Path, destination: Path) {
    try {
        Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } catch (_: AtomicMoveNotSupportedException) {
        Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING)
    }
}

internal fun Path.readCacheFile(maximumBytes: Long, expectedBytes: Long? = null): ByteArray? {
    val info = Files.readAttributes(this, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
    val size = info.size()
    if (!info.isRegularFile || size > maximumBytes || size > Int.MAX_VALUE) return null
    if (expectedBytes != null && size != expectedBytes) return null
    val bytes = ByteArray(size.toInt())
    Files.newInputStream(this, LinkOption.NOFOLLOW_LINKS).use { input ->
        DataInputStream(input).readFully(bytes)
        if (input.read() != -1) return null
    }
    return bytes
}

internal class ReadableContractIndex(private val directory: Path) {
    private var indexedAt: FileTime? = null
    private var contracts: Set<String> = emptySet()

    fun current(): Set<String>? {
        val snapshot = indexedAt ?: return null
        return contracts.takeIf { lastChange() == snapshot }
    }

    fun invalidate() {
        indexedAt = null
    }

    fun record(versions: Set<String>, startedAt: FileTime?) {
        invalidate()
        if (startedAt == null || startedAt != lastChange()) return
        if (versions.size > 64 || versions.any { it.isBlank() || it.length > 64 }) return
        contracts = versions.toSet()
        indexedAt = startedAt
    }

    fun lastChange(): FileTime? = try {
        Files.getLastModifiedTime(directory)
    } catch (_: IOException) {
        null
    }
}
