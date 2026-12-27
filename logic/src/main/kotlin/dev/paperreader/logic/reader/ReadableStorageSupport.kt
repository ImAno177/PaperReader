package dev.paperreader.logic.reader

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.OpenOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import java.util.Locale

internal fun String.normalizedMediaType(): String = substringBefore(';').trim().lowercase(Locale.ROOT)

private val cacheReadOptions = setOf<OpenOption>(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)

internal fun Path.readCacheFile(maximumBytes: Long, expectedBytes: Long? = null): ByteArray? {
    val info = Files.readAttributes(this, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
    val size = info.size()
    if (!info.isRegularFile || size > maximumBytes || size > Int.MAX_VALUE) return null
    if (expectedBytes != null && size != expectedBytes) return null
    val bytes = ByteArray(size.toInt())
    Files.newByteChannel(this, cacheReadOptions).use { channel ->
        val target = ByteBuffer.wrap(bytes)
        while (target.hasRemaining()) {
            if (channel.read(target) <= 0) return null
        }
        val extra = if (bytes.isEmpty()) ByteBuffer.allocate(1) else ByteBuffer.wrap(bytes, 0, 1)
        if (channel.read(extra) != -1) return null
    }
    return bytes
}

internal class ReadableContractIndex(private val directory: Path) {
    private var indexedAt: FileTime? = null
    private var contracts: Set<String> = emptySet()
    private var canProjectAllKeys = false

    fun current(requireAllKeys: Boolean = false): Set<String>? {
        if (requireAllKeys && !canProjectAllKeys) return null
        val snapshot = indexedAt ?: return null
        return contracts.takeIf { lastChange() == snapshot }
    }

    fun invalidate() {
        indexedAt = null
    }

    fun record(versions: Set<String>, startedAt: FileTime?, canProjectAllKeys: Boolean = false) {
        invalidate()
        if (startedAt == null || startedAt != lastChange()) return
        if (versions.size > 64 || versions.any { it.isBlank() || it.length > 64 }) return
        contracts = versions.toSet()
        this.canProjectAllKeys = canProjectAllKeys
        indexedAt = startedAt
    }

    fun lastChange(): FileTime? = try {
        Files.getLastModifiedTime(directory)
    } catch (_: IOException) {
        null
    }
}
