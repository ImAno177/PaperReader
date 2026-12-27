package dev.paperreader.logic.reader

import dev.paperreader.logic.domain.SHA256_HEX
import dev.paperreader.logic.storage.moveAtomically
import dev.paperreader.logic.storage.sha256Hex
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.time.Instant
import java.util.Base64

internal class ReadablePaperCache(
    private val directory: Path,
    private val maximumCachedBodyBytes: Long = 20L * 1024L * 1024L,
    private val maximumTotalCacheBytes: Long = 160L * 1024L * 1024L,
    private val maximumRetainedBytes: Long = maximumTotalCacheBytes * 3L / 4L,
) {
    private val contracts = ReadableContractIndex(directory)
    private var lastManifest: CacheIdentityMetadata? = null
    private val recentKeys = LinkedHashMap<ReadablePaperCacheIdentity, String>(16, 0.75f, true)
    internal val assetCache = ReadablePaperAssetCache(
        directory = directory.resolveSibling(
            "${directory.fileName?.toString() ?: "readable-cache"}-assets",
        ),
    )

    init {
        require(maximumCachedBodyBytes > 0)
        require(maximumTotalCacheBytes > maximumCachedBodyBytes)
        require(maximumRetainedBytes > 0)
        require(maximumRetainedBytes <= maximumTotalCacheBytes)
    }

    @Synchronized
    fun read(key: String): CachedReadablePaper? = readInternal(key, prune = true)

    @Synchronized
    fun readForIdentity(
        identity: ReadablePaperCacheIdentity,
        rendererContractVersion: String,
        documentSha256: String? = null,
        checkActive: () -> Unit = {},
    ): CachedReadablePaperEntry? = findForIdentity(
        identity,
        rendererContractVersion,
        remember = documentSha256 == null,
    ) { key, metadata ->
        val paper = readInternal(key, prune = false, metadata = metadata)
            ?: return@findForIdentity null
        if (documentSha256 != null && paper.documentSha256 != documentSha256) return@findForIdentity null
        if (!paper.keptForOffline && !assetCache.allPresent(paper.assetGroupKey, paper.assets, checkActive = checkActive)) {
            return@findForIdentity null
        }
        if (!bodyReferencesKnownAssets(paper.bodyHtml, paper.assets)) return@findForIdentity null
        CachedReadablePaperEntry(key, paper)
    }

    @Synchronized
    fun inspectForIdentity(
        identity: ReadablePaperCacheIdentity,
        rendererContractVersion: String,
    ): CachedReadablePaperProbe? = findForIdentity(identity, rendererContractVersion, remember = true) { key, metadata ->
        probeEntry(key, metadata)
    }

    private fun <T : Any> findForIdentity(
        identity: ReadablePaperCacheIdentity,
        rendererContractVersion: String,
        remember: Boolean,
        accept: (key: String, metadata: CacheIdentityMetadata) -> T?,
    ): T? {
        fun match(key: String, metadata: CacheIdentityMetadata?): T? {
            if (metadata == null || metadata.identity != identity ||
                metadata.rendererContractVersion != rendererContractVersion ||
                metadata.key != key
            ) return null
            val found = accept(key, metadata) ?: return null
            if (remember) {
                lastManifest = metadata
                rememberKey(identity, key)
            }
            return found
        }

        val hint = recentKeys[identity]
        if (hint != null) match(hint, readIdentityMetadata(hint))?.let { return it }
        contracts.current()?.let { versions ->
            for (version in versions) {
                val key = identity.key(version, rendererContractVersion)
                if (key != hint) match(key, readIdentityMetadata(key))?.let { return it }
            }
            return null
        }
        if (!Files.isDirectory(directory)) return null
        var startedAt = contracts.lastChange()
        val tried = hashSetOf<String>()
        var canProjectAllKeys = true
        Files.newDirectoryStream(directory).use { paths ->
            for (path in paths) {
                val key = manifestKey(path) ?: continue
                val metadata = readIdentityMetadata(key, path)
                if (metadata == null) {
                    startedAt = null
                    continue
                }
                val contract = metadata.readableContractVersion
                canProjectAllKeys = canProjectAllKeys &&
                    metadata.rendererContractVersion == READABLE_RENDERER_CONTRACT_VERSION && metadata.key == key
                if (!tried.add(contract)) continue
                val candidate = identity.key(contract, rendererContractVersion)
                if (candidate == hint) continue
                val projected = if (candidate == key) metadata else readIdentityMetadata(candidate)
                match(candidate, projected)?.let { return it }
            }
        }
        contracts.record(tried, startedAt, canProjectAllKeys)
        return null
    }

    private fun probeEntry(key: String, metadata: CacheIdentityMetadata): CachedReadablePaperProbe? = runCatching {
        val values = metadata.values
        val documentSha = values["document_sha256"] ?: return@runCatching null
        val sourceSha = values["source_sha256"] ?: return@runCatching null
        if (!documentSha.matches(SHA256_HEX) || !sourceSha.matches(SHA256_HEX)) return@runCatching null
        val assetGroupKey = values["asset_group"]?.takeIf { it.matches(SHA256_HEX) }
        val assets = decodeAssets(values["assets"].orEmpty())
        if (assets.isNotEmpty() && assetGroupKey != key) return@runCatching null
        val bodyPath = directory.resolve("$key$BODY_SUFFIX")
        if (!Files.isRegularFile(bodyPath) || Files.size(bodyPath) !in 1L..maximumCachedBodyBytes) return@runCatching null
        if (!assetCache.allPresent(assetGroupKey, assets, touch = false, verifyContent = false)) return@runCatching null
        val kept = hasValidOfflineMarker(key, deleteInvalid = false) && assetCache.isKeptForOffline(
            assetGroupKey.orEmpty(), assets, touch = false, deleteInvalidMarker = false, verifyContent = false,
        )
        CachedReadablePaperProbe(keptForOffline = kept)
    }.getOrNull()

    private fun rememberKey(identity: ReadablePaperCacheIdentity, key: String) {
        recentKeys[identity] = key
        if (recentKeys.size > MAXIMUM_RECENT_KEYS) recentKeys.remove(recentKeys.keys.first())
    }

    @Synchronized
    fun removeByIdentity(identity: ReadablePaperCacheIdentity, exceptKey: String? = null): Int {
        recentKeys.remove(identity)
        var removed = 0
        val versions = if (exceptKey != null) contracts.current(requireAllKeys = true) else null
        val candidates = versions?.map { identity.key(it, READABLE_RENDERER_CONTRACT_VERSION) } ?: storedKeys()
        candidates.forEach { key ->
            if (key == exceptKey) return@forEach
            val metadata = readIdentityMetadata(key) ?: return@forEach
            if (metadata.identity != identity) return@forEach
            val entry = readInternal(key, prune = false, metadata = metadata)
            if (entry?.identity() == identity && deleteEntry(key)) removed += 1
        }
        return removed
    }

    @Synchronized
    fun reconcileIdentities(identities: Set<ReadablePaperCacheIdentity>): Int {
        var removed = 0
        val retainedKeys = linkedSetOf<String>()
        val startedAt = contracts.lastChange()
        val versions = mutableSetOf<String>()
        var canProjectAllKeys = true
        storedKeys().forEach { key ->
            val entry = readInternal(key, prune = false, touch = false)
            if (entry == null) {
                canProjectAllKeys = false
                return@forEach
            }
            val identity = entry.identity()
            if (identity in identities) {
                canProjectAllKeys = canProjectAllKeys && identity.hasCurrentKey(
                    key, entry.readableContractVersion, entry.rendererContractVersion,
                )
                retainedKeys += key
                versions += entry.readableContractVersion
                if (identity !in recentKeys) rememberKey(identity, key)
            } else {
                canProjectAllKeys = false
                if (deleteEntry(key)) removed += 1
            }
        }
        contracts.record(versions, startedAt, canProjectAllKeys)
        runCatching { assetCache.removeGroupsNotIn(retainedKeys) }
        return removed
    }

    private fun readInternal(
        key: String,
        prune: Boolean,
        metadata: CacheIdentityMetadata? = null,
        touch: Boolean = true,
    ): CachedReadablePaper? {
        if (!key.matches(SHA256_HEX)) return null
        if (prune) {
            try {
                pruneToBudget(protectedKey = key)
            } catch (_: IOException) {
            }
        }
        val manifestPath = directory.resolve("$key$MANIFEST_SUFFIX")
        val bodyPath = directory.resolve("$key$BODY_SUFFIX")
        val record = runCatching {
            val header = metadata ?: readIdentityMetadata(key) ?: return@runCatching null
            val values = header.values
            val documentSha = values.getValue("document_sha256")
            val sourceSha = values.getValue("source_sha256")
            if (!documentSha.matches(SHA256_HEX) || !sourceSha.matches(SHA256_HEX)) {
                return@runCatching null
            }
            val assetGroupKey = values["asset_group"]
                ?.takeIf { it.matches(SHA256_HEX) }
            val assets = decodeAssets(values["assets"].orEmpty())
            if (assets.isNotEmpty() && assetGroupKey != key) return@runCatching null
            val bytes = bodyPath.readCacheFile(maximumCachedBodyBytes) ?: return@runCatching null
            if (sha256Hex(bytes) != documentSha) return@runCatching null
            val body = bytes.strictUtf8()
            CachedReadablePaper(
                bodyHtml = body,
                sourceUrl = decode(values.getValue("source_url")),
                sourceSha256 = sourceSha,
                documentSha256 = documentSha,
                retrievedAt = header.retrievedAt,
                sourceLicense = values["source_license"]
                    ?.takeIf(String::isNotBlank)
                    ?.let(::decode)
                    ?.takeIf(String::isNotBlank),
                assetGroupKey = assetGroupKey,
                assets = assets,
                sections = decodeSections(values["sections"].orEmpty()),
                warnings = values["warnings"]?.takeIf(String::isNotEmpty)?.let { encoded ->
                    decode(encoded).lineSequence().filter(String::isNotBlank)
                        .mapNotNull { runCatching { ReadablePaperWarning.valueOf(it) }.getOrNull() }.toSet()
                }.orEmpty(),
                keptForOffline = hasValidOfflineMarker(key) &&
                    assetCache.isKeptForOffline(assetGroupKey.orEmpty(), assets, touch = touch),
                sourceProvider = header.identity.providerId,
                sourceRecordId = header.identity.providerRecordId,
                sourceVersion = header.identity.sourceVersion,
                readableContractVersion = header.readableContractVersion,
                rendererContractVersion = header.rendererContractVersion,
            )
        }.getOrNull()
        if (record == null) {
            deleteEntry(key)
            return null
        }
        if (touch) {
            runCatching {
                val now = java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis())
                Files.setLastModifiedTime(bodyPath, now)
                Files.setLastModifiedTime(manifestPath, now)
            }
        }
        return record
    }

    private fun readIdentityMetadata(
        key: String,
        path: Path = directory.resolve("$key$MANIFEST_SUFFIX"),
    ): CacheIdentityMetadata? = runCatching {
        val bytes = path.readCacheFile(MAXIMUM_MANIFEST_BYTES) ?: return@runCatching null
        lastManifest?.let { if (it.key == key && bytes.contentEquals(it.bytes)) return@runCatching it }
        val text = bytes.strictUtf8().replace('\r', '\n')
        if (text != CACHE_HEADER && !text.startsWith("$CACHE_HEADER\n")) return@runCatching null
        CacheIdentityMetadata(bytes, text)
    }.getOrNull()

    @Synchronized
    fun keepForOffline(key: String, verified: CachedReadablePaper): Boolean {
        if (!key.matches(SHA256_HEX) || !verified.documentSha256.matches(SHA256_HEX)) return false
        if (!matchesVerifiedEntry(key, verified)) return false
        if (verified.keptForOffline) return true
        if (!assetCache.keepForOffline(verified.assetGroupKey ?: key, verified.assets)) return false
        return keepVerifiedForOffline(key)
    }

    private fun matchesVerifiedEntry(key: String, verified: CachedReadablePaper): Boolean = runCatching {
        val bodyPath = directory.resolve("$key$BODY_SUFFIX")
        if (!Files.isRegularFile(bodyPath) || Files.size(bodyPath) > maximumCachedBodyBytes) return@runCatching false
        val metadata = readIdentityMetadata(key) ?: return@runCatching false
        val values = metadata.values
        if (verified.assets.isNotEmpty() && verified.assetGroupKey != key) return@runCatching false
        values["document_sha256"] == verified.documentSha256 &&
            values["source_sha256"] == verified.sourceSha256 &&
            values["source_url"]?.let(::decode) == verified.sourceUrl &&
            metadata.identity == verified.identity() &&
            metadata.readableContractVersion == verified.readableContractVersion &&
            metadata.rendererContractVersion == verified.rendererContractVersion &&
            values["asset_group"].orEmpty() == verified.assetGroupKey.orEmpty() &&
            decodeAssets(values["assets"].orEmpty()) == verified.assets &&
            Files.size(bodyPath) == verified.bodyHtml.toByteArray(Charsets.UTF_8).size.toLong()
    }.getOrDefault(false)

    private fun keepVerifiedForOffline(key: String): Boolean {
        val entryBytes = entryBytes(key) ?: return false
        val retainedBytes = try {
            storedKeys()
                .asSequence()
                .filter { it != key && hasValidOfflineMarker(it) }
                .mapNotNull(::entryBytes)
                .sum()
        } catch (_: IOException) {
            return false
        }
        val markerBytes = OFFLINE_HEADER.toByteArray(Charsets.UTF_8).size
        if (retainedBytes + entryBytes + markerBytes > maximumRetainedBytes) {
            runCatching { pruneToBudget(protectedKey = null) }
            return false
        }
        return runCatching {
            Files.newBufferedWriter(directory.resolve("$key$OFFLINE_SUFFIX"), Charsets.UTF_8).use {
                it.write(OFFLINE_HEADER)
            }
            runCatching { pruneToBudget(protectedKey = key) }
            true
        }.getOrDefault(false)
    }

    @Synchronized
    fun write(key: String, record: CachedReadablePaper) {
        require(key.matches(SHA256_HEX))
        require(record.assets.isEmpty() || record.assetGroupKey == key)
        val bodyBytes = record.bodyHtml.toByteArray(Charsets.UTF_8)
        require(bodyBytes.size <= maximumCachedBodyBytes)
        val manifest = listOf(
            CACHE_HEADER,
            "source_url=${encode(record.sourceUrl)}",
            "source_provider=${encode(record.sourceProvider)}",
            "source_record_id=${encode(record.sourceRecordId)}",
            "source_version=${encode(record.sourceVersion)}",
            "readable_contract_version=${encode(record.readableContractVersion)}",
            "renderer_contract_version=${encode(record.rendererContractVersion)}",
            "source_sha256=${record.sourceSha256}",
            "document_sha256=${record.documentSha256}",
            "retrieved_at=${record.retrievedAt}",
            "source_license=${record.sourceLicense?.let(::encode).orEmpty()}",
            "asset_group=${record.assetGroupKey.orEmpty()}",
            "assets=${encodeAssets(record.assets)}",
            "sections=${encodeSections(record.sections)}",
            "warnings=${encode(record.warnings.sortedBy { it.name }.joinToString("\n") { it.name })}",
        ).joinToString("\n", postfix = "\n")
        val manifestBytes = manifest.toByteArray(Charsets.UTF_8)
        require(manifestBytes.size <= MAXIMUM_MANIFEST_BYTES)
        require(bodyBytes.size.toLong() + manifestBytes.size <= maximumTotalCacheBytes)
        Files.createDirectories(directory)
        val bodyPath = directory.resolve("$key$BODY_SUFFIX")
        val manifestPath = directory.resolve("$key$MANIFEST_SUFFIX")
        contracts.invalidate()
        if (lastManifest?.key == key) lastManifest = null
        val bodyTemporary = Files.createTempFile(directory, ".$key-", BODY_TEMP_SUFFIX)
        val manifestTemporary = Files.createTempFile(directory, ".$key-", MANIFEST_TEMP_SUFFIX)
        try {
            Files.write(bodyTemporary, bodyBytes)
            Files.write(manifestTemporary, manifestBytes)
            recentKeys.remove(record.identity())
            moveAtomically(bodyTemporary, bodyPath)
            moveAtomically(manifestTemporary, manifestPath)
            try {
                pruneToBudget(protectedKey = key)
            } catch (_: IOException) {
            }
        } finally {
            Files.deleteIfExists(bodyTemporary)
            Files.deleteIfExists(manifestTemporary)
        }
    }

    private fun pruneToBudget(protectedKey: String?) {
        val keys = linkedSetOf<String>()
        Files.newDirectoryStream(directory).use { paths ->
            paths.forEach { path ->
                val name = path.fileName.toString()
                if (name.endsWith(BODY_TEMP_SUFFIX) || name.endsWith(MANIFEST_TEMP_SUFFIX)) {
                    runCatching { Files.deleteIfExists(path) }
                    return@forEach
                }
                val key = when {
                    name.endsWith(BODY_SUFFIX) -> name.removeSuffix(BODY_SUFFIX)
                    name.endsWith(MANIFEST_SUFFIX) -> name.removeSuffix(MANIFEST_SUFFIX)
                    name.endsWith(OFFLINE_SUFFIX) -> name.removeSuffix(OFFLINE_SUFFIX)
                    else -> null
                }
                if (key != null && key.matches(SHA256_HEX)) keys += key
            }
        }
        val entries = keys.mapNotNull { key ->
            val body = directory.resolve("$key$BODY_SUFFIX")
            val manifest = directory.resolve("$key$MANIFEST_SUFFIX")
            val offline = directory.resolve("$key$OFFLINE_SUFFIX")
            runCatching {
                val bodyInfo = Files.readAttributes(body, BasicFileAttributes::class.java)
                val manifestInfo = Files.readAttributes(manifest, BasicFileAttributes::class.java)
                if (!bodyInfo.isRegularFile || !manifestInfo.isRegularFile ||
                    bodyInfo.size() > maximumCachedBodyBytes || manifestInfo.size() > MAXIMUM_MANIFEST_BYTES
                ) {
                    deleteEntry(key)
                    return@mapNotNull null
                }
                CacheEntry(
                    key = key,
                    bytes = bodyInfo.size() + manifestInfo.size() + runCatching {
                        if (Files.isRegularFile(offline)) Files.size(offline) else 0L
                    }.getOrDefault(0L),
                    lastUsedMillis = maxOf(bodyInfo.lastModifiedTime(), manifestInfo.lastModifiedTime()).toMillis(),
                    keptForOffline = hasValidOfflineMarker(key),
                )
            }.getOrElse {
                deleteEntry(key)
                null
            }
        }
        var totalBytes = entries.sumOf(CacheEntry::bytes)
        if (totalBytes <= maximumTotalCacheBytes) return
        entries.sortedBy(CacheEntry::lastUsedMillis).forEach { entry ->
            if (totalBytes <= maximumTotalCacheBytes) return
            if (entry.key == protectedKey || entry.keptForOffline) return@forEach
            deleteEntry(entry.key)
            totalBytes -= entry.bytes
        }
    }

    private fun manifestKey(path: Path): String? = path.fileName.toString()
        .takeIf { it.endsWith(MANIFEST_SUFFIX) }
        ?.removeSuffix(MANIFEST_SUFFIX)
        ?.takeIf { it.matches(SHA256_HEX) }

    private fun storedKeys(): List<String> {
        if (!Files.isDirectory(directory)) return emptyList()
        return Files.newDirectoryStream(directory).use { paths -> paths.mapNotNull(::manifestKey) }
    }

    private fun entryBytes(key: String): Long? = runCatching {
        val body = directory.resolve("$key$BODY_SUFFIX")
        val manifest = directory.resolve("$key$MANIFEST_SUFFIX")
        if (!Files.isRegularFile(body) || !Files.isRegularFile(manifest)) return@runCatching null
        Files.size(body) + Files.size(manifest) + directory.resolve("$key$OFFLINE_SUFFIX").let { marker ->
            if (Files.isRegularFile(marker)) Files.size(marker) else 0L
        }
    }.getOrNull()

    private fun hasValidOfflineMarker(key: String, deleteInvalid: Boolean = true): Boolean {
        val marker = directory.resolve("$key$OFFLINE_SUFFIX")
        if (!Files.isRegularFile(marker)) return false
        val valid = runCatching {
            Files.size(marker) <= MAXIMUM_OFFLINE_MARKER_BYTES &&
                Files.newBufferedReader(marker, Charsets.UTF_8).use { it.readText() } == OFFLINE_HEADER
        }.getOrDefault(false)
        if (!valid && deleteInvalid) runCatching { Files.deleteIfExists(marker) }
        return valid
    }

    private fun deleteEntry(key: String): Boolean {
        contracts.invalidate()
        if (lastManifest?.key == key) lastManifest = null
        var complete = true
        listOf(BODY_SUFFIX, MANIFEST_SUFFIX, OFFLINE_SUFFIX).forEach { suffix ->
            try {
                Files.deleteIfExists(directory.resolve("$key$suffix"))
            } catch (_: IOException) {
                complete = false
            }
        }
        if (!assetCache.removeGroup(key)) complete = false
        return complete
    }

    private fun bodyReferencesKnownAssets(bodyHtml: String, assets: List<ReadablePaperAsset>): Boolean {
        if ("paperreader-asset://" !in bodyHtml) return true
        val known = assets.mapTo(hashSetOf(), ReadablePaperAsset::id)
        return READABLE_ASSET_REFERENCE.findAll(bodyHtml)
            .all { it.groupValues[1] in known }
    }

    private data class CacheEntry(
        val key: String,
        val bytes: Long,
        val lastUsedMillis: Long,
        val keptForOffline: Boolean,
    )

    private class CacheIdentityMetadata(val bytes: ByteArray, private val text: String) {
        val identity = ReadablePaperCacheIdentity(
            decodedField("\nsource_provider="),
            decodedField("\nsource_record_id="),
            decodedField("\nsource_version="),
        )
        val readableContractVersion = decodedField("\nreadable_contract_version=").ifBlank { "legacy" }
        val rendererContractVersion = decodedField("\nrenderer_contract_version=").ifBlank { READABLE_RENDERER_CONTRACT_VERSION }
        val key by lazy(LazyThreadSafetyMode.NONE) { identity.key(readableContractVersion, rendererContractVersion) }
        val retrievedAt by lazy(LazyThreadSafetyMode.NONE) { Instant.parse(values.getValue("retrieved_at")) }
        val values by lazy(LazyThreadSafetyMode.NONE) {
            buildMap {
                for (line in text.lineSequence()) {
                    val separator = line.indexOf('=')
                    if (separator > 0) put(line.substring(0, separator), line.substring(separator + 1))
                }
            }
        }

        private fun decodedField(prefix: String): String {
            var index = text.indexOf(prefix)
            if (index < 0) return ""
            while (true) {
                val next = text.indexOf(prefix, index + prefix.length)
                if (next < 0) break
                index = next
            }
            val start = index + prefix.length
            val end = text.indexOf('\n', start).takeIf { it >= 0 } ?: text.length
            return decode(text.substring(start, end))
        }
    }

    companion object {
        private const val MAXIMUM_RECENT_KEYS = 2048
        private const val CACHE_HEADER = "PAPERREADER-READABLE-CACHE-3"
        private const val OFFLINE_HEADER = "PAPERREADER-READABLE-OFFLINE-1\n"
        private const val MAXIMUM_MANIFEST_BYTES = 256L * 1024L
        private const val MAXIMUM_OFFLINE_MARKER_BYTES = 64L
        private const val BODY_SUFFIX = ".body.html"
        private const val MANIFEST_SUFFIX = ".manifest"
        private const val OFFLINE_SUFFIX = ".offline"
        private const val BODY_TEMP_SUFFIX = ".body.part"
        private const val MANIFEST_TEMP_SUFFIX = ".manifest.part"

        fun keyFor(
            providerId: String,
            providerRecordId: String,
            sourceVersion: String,
            readableContractVersion: String,
            rendererContractVersion: String,
        ): String = sha256Hex("$providerId\n$providerRecordId\n$sourceVersion\n$readableContractVersion\n$rendererContractVersion")

        private fun ByteArray.strictUtf8(): String {
            val decoded = decodeToString()
            return if ('\uFFFD' in decoded) decodeToString(throwOnInvalidSequence = true) else decoded
        }

        private fun encode(value: String): String = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(value.toByteArray(Charsets.UTF_8))

        private fun decode(value: String): String = String(
            Base64.getUrlDecoder().decode(value),
            Charsets.UTF_8,
        )

        private fun encodeSections(sections: List<ReadablePaperSection>): String = encode(
            sections.joinToString("\n") { section ->
                "${encode(section.anchor)}\t${encode(section.title)}\t${section.level}"
            },
        )

        private fun encodeAssets(assets: List<ReadablePaperAsset>): String = encode(
            assets.joinToString("\n") { asset ->
                listOf(
                    asset.id,
                    asset.mediaType,
                    asset.sha256,
                    asset.byteLength.toString(),
                ).joinToString("\t")
            },
        )

        private fun decodeAssets(value: String): List<ReadablePaperAsset> = if (value.isEmpty()) emptyList() else runCatching {
            decode(value).lineSequence()
                .filter(String::isNotBlank)
                .mapNotNull { line ->
                    val parts = line.split('\t')
                    if (parts.size != 4) return@mapNotNull null
                    runCatching {
                        ReadablePaperAsset(
                            id = parts[0],
                            mediaType = parts[1],
                            sha256 = parts[2],
                            byteLength = parts[3].toLong(),
                        )
                    }.getOrNull()
                }
                .distinctBy(ReadablePaperAsset::id)
                .toList()
        }.getOrDefault(emptyList())

        private fun decodeSections(value: String): List<ReadablePaperSection> = if (value.isEmpty()) emptyList() else runCatching {
            decode(value).lineSequence().filter(String::isNotBlank).mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size != 3) return@mapNotNull null
                runCatching {
                    ReadablePaperSection(
                        anchor = decode(parts[0]),
                        title = decode(parts[1]),
                        level = parts[2].toInt(),
                    )
                }.getOrNull()
            }.toList()
        }.getOrDefault(emptyList())
    }
}
