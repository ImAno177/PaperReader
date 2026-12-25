package dev.paperreader.logic.reader

import dev.paperreader.logic.domain.SHA256_HEX
import dev.paperreader.logic.storage.moveAtomically
import dev.paperreader.logic.storage.sha256Hex
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import kotlinx.coroutines.CancellationException

internal class ReadablePaperAssetCache(
    private val directory: Path,
    private val maximumAssetBytes: Long = DEFAULT_MAXIMUM_ASSET_BYTES,
    private val maximumTotalCacheBytes: Long = DEFAULT_MAXIMUM_TOTAL_CACHE_BYTES,
    private val maximumRetainedBytes: Long = maximumTotalCacheBytes * 3L / 4L,
) {
    private val verifiedFiles = object : LinkedHashMap<String, VerifiedFile>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, VerifiedFile>?): Boolean =
            size > MAXIMUM_VERIFIED_FILES
    }

    init {
        require(maximumAssetBytes > 0)
        require(maximumTotalCacheBytes > maximumAssetBytes)
        require(maximumRetainedBytes > 0)
        require(maximumRetainedBytes <= maximumTotalCacheBytes)
    }

    @Synchronized
    fun write(groupKey: String, asset: ReadablePaperAsset, bytes: ByteArray, prune: Boolean = true) {
        val group = groupDirectory(groupKey)
        require(bytes.isNotEmpty() && bytes.size.toLong() <= maximumAssetBytes)
        if (
            Files.exists(group, LinkOption.NOFOLLOW_LINKS) &&
            !Files.isDirectory(group, LinkOption.NOFOLLOW_LINKS)
        ) {
            throw IOException("Readable asset group is not a directory")
        }
        require(sha256Hex(bytes) == asset.sha256)
        Files.createDirectories(group)
        val destination = assetPath(group, asset.id)
        val temporary = Files.createTempFile(group, ".${asset.id}-", TEMPORARY_SUFFIX)
        try {
            Files.newOutputStream(temporary).use { output -> output.write(bytes) }
            moveAtomically(temporary, destination)
            if (prune) pruneToBudget(protectedGroupKey = groupKey)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    @Synchronized
    internal fun prune(protectedGroupKey: String) = pruneToBudget(protectedGroupKey)

    @Synchronized
    fun open(groupKey: String?, asset: ReadablePaperAsset): ReadablePaperAssetContent? {
        if (groupKey == null || !isValidAssetId(asset.id)) return null
        val group = runCatching { groupDirectory(groupKey) }.getOrNull() ?: return null
        if (!Files.isDirectory(group, LinkOption.NOFOLLOW_LINKS)) return null
        val path = assetPath(group, asset.id)
        if (!isVerifiedFile(path, asset)) return null
        touch(path, group)
        rememberTouchedFile(path)
        return runCatching {
            ReadablePaperAssetContent(
                mediaType = asset.mediaType,
                inputStream = Files.newInputStream(path),
            )
        }.getOrNull()
    }

    @Synchronized
    fun readBytes(groupKey: String?, asset: ReadablePaperAsset): ByteArray? {
        if (groupKey == null || !isValidAssetId(asset.id)) return null
        val group = runCatching { groupDirectory(groupKey) }.getOrNull() ?: return null
        if (!Files.isDirectory(group, LinkOption.NOFOLLOW_LINKS)) return null
        val path = assetPath(group, asset.id)
        return runCatching {
            val bytes = path.readCacheFile(maximumAssetBytes, asset.byteLength) ?: return@runCatching null
            if (sha256Hex(bytes) != asset.sha256) return@runCatching null
            touch(path, group)
            bytes
        }.getOrNull()
    }

    @Synchronized
    fun remove(groupKey: String, assetId: String): Boolean {
        if (!isValidGroupKey(groupKey) || !isValidAssetId(assetId)) return false
        val group = groupDirectory(groupKey)
        if (!Files.exists(group, LinkOption.NOFOLLOW_LINKS)) return true
        if (!Files.isDirectory(group, LinkOption.NOFOLLOW_LINKS)) return false
        val path = assetPath(group, assetId)
        return runCatching { Files.deleteIfExists(path) }.getOrDefault(false) || !Files.exists(path)
    }

    @Synchronized
    fun allPresent(
        groupKey: String?,
        assets: List<ReadablePaperAsset>,
        touch: Boolean = true,
        verifyContent: Boolean = true,
        checkActive: () -> Unit = {},
    ): Boolean {
        if (assets.isEmpty()) return true
        if (groupKey == null || !isValidGroupKey(groupKey)) return false
        val group = runCatching { groupDirectory(groupKey) }.getOrNull() ?: return false
        if (!Files.isDirectory(group, LinkOption.NOFOLLOW_LINKS)) return false
        val present = assets.distinctBy(ReadablePaperAsset::id).all { asset ->
            checkActive()
            isValidFile(assetPath(group, asset.id), asset, verifyContent, checkActive)
        }
        if (present && touch) touch(group = group)
        return present
    }

    @Synchronized
    fun keepForOffline(groupKey: String?, assets: List<ReadablePaperAsset>): Boolean {
        if (assets.isEmpty()) return true
        if (!allPresent(groupKey, assets)) return false
        val key = checkNotNull(groupKey)
        if (hasValidOfflineMarker(key)) return true
        val groupBytes = groupBytes(key) ?: return false
        val retainedBytes = runCatching {
            groups()
                .asSequence()
                .filter(::hasValidOfflineMarker)
                .filter { it != key }
                .mapNotNull(::groupBytes)
                .sum()
        }.getOrNull() ?: return false
        if (retainedBytes + groupBytes > maximumRetainedBytes) {
            runCatching { pruneToBudget(protectedGroupKey = null) }
            return false
        }
        val group = groupDirectory(key)
        return runCatching {
            Files.createDirectories(group)
            Files.newBufferedWriter(group.resolve(OFFLINE_MARKER), Charsets.UTF_8).use { it.write(OFFLINE_HEADER) }
            pruneToBudget(protectedGroupKey = key)
            true
        }.getOrDefault(false)
    }

    @Synchronized
    fun isKeptForOffline(
        groupKey: String?,
        assets: List<ReadablePaperAsset>,
        touch: Boolean = true,
        deleteInvalidMarker: Boolean = true,
        verifyContent: Boolean = true,
    ): Boolean {
        if (assets.isEmpty()) return true
        return groupKey != null && hasValidOfflineMarker(groupKey, deleteInvalidMarker) &&
            allPresent(groupKey, assets, touch, verifyContent)
    }

    @Synchronized
    fun removeGroup(groupKey: String): Boolean {
        if (!isValidGroupKey(groupKey)) return false
        val root = directory.toAbsolutePath().normalize()
        val group = root.resolve(groupKey).normalize()
        if (!group.startsWith(root)) return false
        if (Files.isSymbolicLink(group)) return runCatching { Files.deleteIfExists(group) }.getOrDefault(false)
        if (!Files.isDirectory(group, LinkOption.NOFOLLOW_LINKS)) {
            return !Files.exists(group, LinkOption.NOFOLLOW_LINKS)
        }
        var complete = true
        runCatching {
            Files.newDirectoryStream(group).use { paths ->
                paths.forEach { path ->
                    if (Files.isSymbolicLink(path) || Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                        try {
                            Files.deleteIfExists(path)
                        } catch (_: IOException) {
                            complete = false
                        }
                    }
                }
            }
            if (complete && Files.exists(group, LinkOption.NOFOLLOW_LINKS)) {
                complete = Files.deleteIfExists(group)
            }
        }.onFailure { complete = false }
        return complete
    }

    @Synchronized
    fun removeGroupsNotIn(groupKeys: Set<String>): Int {
        if (!Files.isDirectory(directory)) return 0
        var removed = 0
        groups().forEach { key ->
            if (key !in groupKeys && removeGroup(key)) removed += 1
        }
        return removed
    }

    private fun isVerifiedFile(path: Path, asset: ReadablePaperAsset): Boolean {
        if (asset.byteLength > maximumAssetBytes) return false
        val key = path.toString()
        val attributes = runCatching {
            Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        }.getOrNull()
        if (attributes == null || !attributes.isRegularFile || attributes.size() != asset.byteLength) {
            verifiedFiles.remove(key)
            return false
        }
        val fingerprint = VerifiedFile(asset.sha256, attributes.size(), attributes.lastModifiedTime())
        if (verifiedFiles[key] == fingerprint) return true
        verifiedFiles.remove(key)
        if (!isValidFile(path, asset, verifyContent = true)) return false
        verifiedFiles[key] = fingerprint
        return true
    }

    private fun rememberTouchedFile(path: Path) {
        val key = path.toString()
        val verified = verifiedFiles[key] ?: return
        val lastModified = runCatching { Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS) }
            .getOrNull() ?: return
        verifiedFiles[key] = verified.copy(lastModified = lastModified)
    }

    private fun isValidFile(
        path: Path,
        asset: ReadablePaperAsset,
        verifyContent: Boolean,
        checkActive: () -> Unit = {},
    ): Boolean {
        if (asset.byteLength > maximumAssetBytes) return false
        val sized = runCatching {
            Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) && Files.size(path) == asset.byteLength
        }.getOrDefault(false)
        if (!sized || !verifyContent) return sized
        val digest = runCatching { Files.newInputStream(path).use { it.sha256Hex(checkActive) } }
            .onFailure { if (it is CancellationException) throw it }
            .getOrNull()
        return digest == asset.sha256
    }

    private fun groupDirectory(groupKey: String): Path {
        require(isValidGroupKey(groupKey))
        val root = directory.toAbsolutePath().normalize()
        val group = root.resolve(groupKey).normalize()
        require(group.startsWith(root))
        return group
    }

    private fun assetPath(group: Path, assetId: String): Path {
        require(isValidAssetId(assetId))
        val path = group.resolve("$assetId$ASSET_SUFFIX").normalize()
        require(path.parent == group)
        return path
    }

    private fun groups(): List<String> {
        if (!Files.isDirectory(directory)) return emptyList()
        return Files.newDirectoryStream(directory).use { paths ->
            paths.mapNotNull { path ->
                path.fileName.toString().takeIf {
                    Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) && isValidGroupKey(it)
                }
            }.toList()
        }
    }

    private fun groupBytes(groupKey: String): Long? {
        val group = runCatching { groupDirectory(groupKey) }.getOrNull() ?: return null
        if (!Files.isDirectory(group, LinkOption.NOFOLLOW_LINKS)) return null
        return runCatching {
            Files.newDirectoryStream(group).use { paths ->
                paths.filter { it.fileName.toString().endsWith(ASSET_SUFFIX) }
                    .filter { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }
                    .map(Files::size)
                    .sum()
            }
        }.getOrNull()
    }

    private fun hasValidOfflineMarker(groupKey: String, deleteInvalid: Boolean = true): Boolean {
        if (!isValidGroupKey(groupKey)) return false
        val group = groupDirectory(groupKey)
        if (!Files.isDirectory(group, LinkOption.NOFOLLOW_LINKS)) return false
        val marker = group.resolve(OFFLINE_MARKER)
        val valid = runCatching {
            Files.isRegularFile(marker) &&
                Files.size(marker) <= MAXIMUM_MARKER_BYTES &&
                Files.newBufferedReader(marker, Charsets.UTF_8).use { it.readText() } == OFFLINE_HEADER
        }.getOrDefault(false)
        if (!valid && deleteInvalid) runCatching { Files.deleteIfExists(marker) }
        return valid
    }

    private fun pruneToBudget(protectedGroupKey: String?) {
        if (!Files.isDirectory(directory)) return
        val entries = groups().mapNotNull { key ->
            val group = groupDirectory(key)
            val bytes = groupBytes(key) ?: return@mapNotNull null
            runCatching {
                AssetGroupEntry(
                    key = key,
                    bytes = bytes,
                    lastUsedMillis = Files.newDirectoryStream(group).use { paths ->
                        paths.map { Files.getLastModifiedTime(it).toMillis() }.maxOrNull() ?: 0L
                    },
                    keptForOffline = hasValidOfflineMarker(key),
                )
            }.getOrNull()
        }
        var totalBytes = entries.sumOf(AssetGroupEntry::bytes)
        entries.sortedBy(AssetGroupEntry::lastUsedMillis).forEach { entry ->
            if (totalBytes <= maximumTotalCacheBytes) return
            if (entry.key == protectedGroupKey || entry.keptForOffline) return@forEach
            if (removeGroup(entry.key)) totalBytes -= entry.bytes
        }
    }

    private fun touch(path: Path? = null, group: Path) {
        runCatching {
            val now = FileTime.fromMillis(System.currentTimeMillis())
            path?.let { Files.setLastModifiedTime(it, now) }
            Files.setLastModifiedTime(group, now)
        }
    }

    private data class AssetGroupEntry(
        val key: String,
        val bytes: Long,
        val lastUsedMillis: Long,
        val keptForOffline: Boolean,
    )

    private data class VerifiedFile(
        val sha256: String,
        val byteLength: Long,
        val lastModified: FileTime,
    )

    companion object {
        private const val MAXIMUM_VERIFIED_FILES = 512
        private const val DEFAULT_MAXIMUM_ASSET_BYTES = MAXIMUM_READABLE_ASSET_BYTES
        private const val DEFAULT_MAXIMUM_TOTAL_CACHE_BYTES = 160L * 1024L * 1024L
        private const val MAXIMUM_MARKER_BYTES = 64L
        private const val OFFLINE_MARKER = ".offline"
        private const val OFFLINE_HEADER = "PAPERREADER-READABLE-ASSETS-OFFLINE-1\n"
        private const val ASSET_SUFFIX = ".asset"
        private const val TEMPORARY_SUFFIX = ".part"

        private fun isValidGroupKey(value: String): Boolean = value.matches(SHA256_HEX)
        private fun isValidAssetId(value: String): Boolean = value.matches(SHA256_HEX)
    }
}
