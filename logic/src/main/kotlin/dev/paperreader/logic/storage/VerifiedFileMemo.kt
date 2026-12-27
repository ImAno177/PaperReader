package dev.paperreader.logic.storage

import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime

internal class VerifiedFileMemo(private val capacity: Int) {
    private data class Stamp(
        val sha256: String,
        val byteLength: Long,
        val lastModified: FileTime,
        val fileKey: Any?,
    )

    private val stamps = object : LinkedHashMap<String, Stamp>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Stamp>?): Boolean = size > capacity
    }

    inline fun matches(path: Path, sha256: String, byteLength: Long, digest: () -> String): Boolean {
        val attributes = Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        if (!attributes.isRegularFile || attributes.size() != byteLength) {
            forget(path)
            return false
        }
        if (isRemembered(path, sha256, attributes)) return true
        forget(path)
        if (!digest().equals(sha256, ignoreCase = true)) return false
        remember(path, sha256, attributes)
        return true
    }

    @Synchronized
    fun isRemembered(path: Path, sha256: String, attributes: BasicFileAttributes): Boolean =
        stamps[path.toString()] == stampOf(sha256, attributes)

    @Synchronized
    fun remember(path: Path, sha256: String, attributes: BasicFileAttributes) {
        stamps[path.toString()] = stampOf(sha256, attributes)
    }

    @Synchronized
    fun refresh(path: Path) {
        val key = path.toString()
        val stamp = stamps[key] ?: return
        val attributes = runCatching {
            Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        }.getOrNull()
        if (attributes == null || attributes.size() != stamp.byteLength) {
            stamps.remove(key)
            return
        }
        stamps[key] = stampOf(stamp.sha256, attributes)
    }

    @Synchronized
    fun forget(path: Path) {
        stamps.remove(path.toString())
    }

    private fun stampOf(sha256: String, attributes: BasicFileAttributes) =
        Stamp(sha256.lowercase(), attributes.size(), attributes.lastModifiedTime(), attributes.fileKey())
}
