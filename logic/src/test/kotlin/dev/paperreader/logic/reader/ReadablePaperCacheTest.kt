package dev.paperreader.logic.reader

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import java.time.Instant
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ReadablePaperCacheTest {
    @Test
    fun `identity inspection checks sizes without touching or cleaning cache files`() {
        val directory = Files.createTempDirectory("paper-cache-inspect")
        val cache = ReadablePaperCache(directory)
        val rendererVersion = READABLE_RENDERER_CONTRACT_VERSION
        val contractVersion = "readable-v1"
        val identity = ReadablePaperCacheIdentity("provider-1", "record-1", "v1")
        val key = ReadablePaperCache.keyFor(
            identity.providerId,
            identity.providerRecordId,
            identity.sourceVersion,
            contractVersion,
            rendererVersion,
        )
        fun paper(label: String) = record(label).copy(
            sourceProvider = identity.providerId,
            sourceRecordId = identity.providerRecordId,
            sourceVersion = identity.sourceVersion,
            readableContractVersion = contractVersion,
            rendererContractVersion = rendererVersion,
        )
        val original = paper("inspect")
        cache.write(key, original)

        val oldTimestamp = FileTime.fromMillis(1_000L)
        val body = directory.resolve("$key.body.html")
        val manifest = directory.resolve("$key.manifest")
        Files.setLastModifiedTime(body, oldTimestamp)
        Files.setLastModifiedTime(manifest, oldTimestamp)
        val invalidOfflineMarker = directory.resolve("$key.offline")
        Files.write(invalidOfflineMarker, "invalid".toByteArray())
        val staleBodyPart = directory.resolve(".stale.body.part")
        val staleManifestPart = directory.resolve(".stale.manifest.part")
        Files.write(staleBodyPart, byteArrayOf(1))
        Files.write(staleManifestPart, byteArrayOf(1))

        val inspected = cache.inspectForIdentity(identity, rendererVersion)

        assertNotNull(inspected)
        assertFalse(inspected?.keptForOffline ?: true)
        assertEquals(oldTimestamp, Files.getLastModifiedTime(body))
        assertEquals(oldTimestamp, Files.getLastModifiedTime(manifest))
        assertTrue(Files.exists(invalidOfflineMarker))
        assertTrue(Files.exists(staleBodyPart))
        assertTrue(Files.exists(staleManifestPart))

        assertEquals(original.documentSha256, cache.readForIdentity(identity, rendererVersion)?.paper?.documentSha256)
        assertNull(cache.readForIdentity(identity, "other-renderer"))
        val fields = Files.readAllLines(manifest)
        Files.write(manifest, fields.filterNot { it.startsWith("source_record_id=") })
        assertNull(cache.inspectForIdentity(identity, rendererVersion))
        assertTrue(Files.exists(body))
        Files.write(manifest, fields)
        assertNotNull(cache.inspectForIdentity(identity, rendererVersion))

        val replacement = paper("replacement")
        cache.write(key, replacement)
        assertNull(cache.readForIdentity(identity, rendererVersion, original.documentSha256))
        assertEquals(replacement.bodyHtml, cache.readForIdentity(identity, rendererVersion)?.paper?.bodyHtml)

        write(body, "<article>tampered</article>")
        assertNotNull(cache.inspectForIdentity(identity, rendererVersion))
        assertTrue(Files.exists(body))
        assertTrue(Files.exists(manifest))
        assertNull(cache.readForIdentity(identity, rendererVersion))
        assertFalse(Files.exists(body))
        assertFalse(Files.exists(manifest))
    }

    @Test
    fun `cold and reconciled lookups validate exact identities across contract changes`() {
        val directory = Files.createTempDirectory("reader-contracts")
        val cache = ReadablePaperCache(directory)
        val renderer = READABLE_RENDERER_CONTRACT_VERSION
        val first = ReadablePaperCacheIdentity("provider", "first", "v1")
        val second = first.copy(providerRecordId = "second")
        val third = first.copy(providerRecordId = "third")
        fun store(target: ReadablePaperCache, identity: ReadablePaperCacheIdentity, contract: String): CachedReadablePaper {
            val paper = record(identity.providerRecordId).copy(
                sourceProvider = identity.providerId,
                sourceRecordId = identity.providerRecordId,
                sourceVersion = identity.sourceVersion,
                readableContractVersion = contract,
            )
            val key = ReadablePaperCache.keyFor(
                identity.providerId, identity.providerRecordId, identity.sourceVersion, contract, renderer,
            )
            target.write(key, paper)
            return paper
        }

        store(cache, first, "v1-html")
        val other = store(cache, second, "v2-html")
        val cold = ReadablePaperCache(directory)
        assertNotNull(cold.inspectForIdentity(first, renderer))
        assertNotNull(cold.inspectForIdentity(second, renderer))
        assertNull(cold.inspectForIdentity(first.copy(providerId = "other"), renderer))
        assertNull(cold.readForIdentity(first, renderer, other.documentSha256))
        val firstKey = ReadablePaperCache.keyFor("provider", "first", "v1", "v1-html", renderer)
        val bodyPath = directory.resolve("$firstKey.body.html")
        val manifestPath = directory.resolve("$firstKey.manifest")
        val lastRead = FileTime.fromMillis(456_000)
        Files.setLastModifiedTime(bodyPath, lastRead)
        Files.setLastModifiedTime(manifestPath, lastRead)
        assertEquals(0, cache.reconcileIdentities(setOf(first, second)))
        assertEquals(lastRead, Files.getLastModifiedTime(bodyPath))
        assertEquals(lastRead, Files.getLastModifiedTime(manifestPath))
        assertNull(cache.inspectForIdentity(third, renderer))
        assertNull(cache.inspectForIdentity(first, "obsolete-renderer"))
        val added = store(cache, third, "v3-html")
        assertNotNull(cache.inspectForIdentity(third, renderer))
        val fourth = first.copy(providerRecordId = "fourth")
        val external = store(cold, fourth, "v4-html")
        Files.setLastModifiedTime(directory, FileTime.fromMillis(123_000))
        assertEquals(external, cache.readForIdentity(fourth, renderer)?.paper)
        assertEquals(3, cache.reconcileIdentities(setOf(second)))
        assertNull(cache.readForIdentity(first, renderer))
        assertEquals(other, cache.readForIdentity(second, renderer)?.paper)
    }

    @Test
    fun `incomplete contract snapshots never rule out later cache hits`() {
        val directory = Files.createTempDirectory("reader-index")
        val index = ReadableContractIndex(directory)
        val before = index.lastChange()
        Files.setLastModifiedTime(directory, FileTime.fromMillis(123_000))
        index.record(setOf("original"), before)
        assertNull(index.current())
        val current = index.lastChange()
        index.record(setOf("new"), current)
        assertEquals(setOf("new"), index.current())
        Files.setLastModifiedTime(directory, FileTime.fromMillis(456_000))
        assertNull(index.current())
        index.record(setOf("updated"), index.lastChange())
        assertEquals(setOf("updated"), index.current())
    }

    @Test
    fun `key is deterministic and changes with every cache contract input`() {
        val first = ReadablePaperCache.keyFor("provider-1", "record-1", "v1", "contract-1", "renderer-1")

        assertEquals(first, ReadablePaperCache.keyFor("provider-1", "record-1", "v1", "contract-1", "renderer-1"))
        assertFalse(first == ReadablePaperCache.keyFor("provider-2", "record-1", "v1", "contract-1", "renderer-1"))
        assertFalse(first == ReadablePaperCache.keyFor("provider-1", "record-2", "v1", "contract-1", "renderer-1"))
        assertFalse(first == ReadablePaperCache.keyFor("provider-1", "record-1", "v2", "contract-1", "renderer-1"))
        assertFalse(first == ReadablePaperCache.keyFor("provider-1", "record-1", "v1", "contract-2", "renderer-1"))
        assertFalse(first == ReadablePaperCache.keyFor("provider-1", "record-1", "v1", "contract-1", "renderer-2"))
        assertTrue(first.matches(Regex("[0-9a-f]{64}")))
    }

    @Test
    fun `read rejects invalid keys without touching valid entries`() {
        val directory = Files.createTempDirectory("paper-cache-key")
        val cache = ReadablePaperCache(directory)
        val key = "a".repeat(64)
        cache.write(key, record("kept"))

        assertNull(cache.read("../not-a-key"))
        assertTrue(Files.exists(directory.resolve("$key.body.html")))
    }

    @Test
    fun `read and identity open delete malformed headers, missing fields, and tampered bodies`() {
        val directory = Files.createTempDirectory("paper-cache-corrupt")
        val cache = ReadablePaperCache(directory)
        val key = "b".repeat(64)
        val body = directory.resolve("$key.body.html")
        val manifest = directory.resolve("$key.manifest")

        write(body, "<article>bad</article>")
        write(manifest, "WRONG-HEADER\n")
        assertNull(cache.read(key))
        assertFalse(Files.exists(body))
        assertFalse(Files.exists(manifest))

        write(body, "<article>bad</article>")
        write(manifest, "PAPERREADER-READABLE-CACHE-2\nsource_url=***\n")
        assertNull(cache.read(key))
        assertFalse(Files.exists(body))
        assertFalse(Files.exists(manifest))

        write(body, "<article>bad</article>")
        write(
            manifest,
            "PAPERREADER-READABLE-CACHE-2\n" +
                "source_url=aHR0cHM6Ly9leGFtcGxlLm9yZw\n" +
                "source_sha256=${"a".repeat(64)}\n" +
                "document_sha256=${"c".repeat(64)}\n" +
                "retrieved_at=2026-08-12T00:00:00Z\n",
        )
        assertNull(cache.read(key))
        assertFalse(Files.exists(body))
        assertFalse(Files.exists(manifest))

        val identity = ReadablePaperCacheIdentity("provider", "tampered", "v1")
        val paper = record("tampered").copy(
            sourceProvider = identity.providerId,
            sourceRecordId = identity.providerRecordId,
            sourceVersion = identity.sourceVersion,
            readableContractVersion = "v1-html",
        )
        val tamperedKey = ReadablePaperCache.keyFor(
            identity.providerId,
            identity.providerRecordId,
            identity.sourceVersion,
            "v1-html",
            READABLE_RENDERER_CONTRACT_VERSION,
        )
        cache.write(tamperedKey, paper)
        val tamperedBody = directory.resolve("$tamperedKey.body.html")
        val tamperedManifest = directory.resolve("$tamperedKey.manifest")
        write(tamperedBody, "<article>changed</article>")
        assertNull(ReadablePaperCache(directory).readForIdentity(identity, READABLE_RENDERER_CONTRACT_VERSION))
        assertFalse(Files.exists(tamperedBody))
        assertFalse(Files.exists(tamperedManifest))
    }

    @Test
    fun `read tolerates unknown warning and malformed section records`() {
        val directory = Files.createTempDirectory("paper-cache-fields")
        val cache = ReadablePaperCache(directory)
        val key = "c".repeat(64)
        cache.write(key, record("fields"))
        val manifest = directory.resolve("$key.manifest")
        val encodedSections = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("bad\nYW5jaG9y\tdGl0bGU\t2".toByteArray())
        val encodedWarnings = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("FIGURE_UNAVAILABLE\nUNKNOWN_WARNING".toByteArray())
        write(
            manifest,
            String(Files.readAllBytes(manifest))
                .replace(Regex("sections=.*"), "sections=$encodedSections")
                .replace(Regex("warnings=.*"), "warnings=$encodedWarnings"),
        )

        val result = cache.read(key)

        assertEquals(listOf(ReadablePaperSection("anchor", "title", 2)), result?.sections)
        assertEquals(setOf(ReadablePaperWarning.FIGURE_UNAVAILABLE), result?.warnings)
    }

    @Test
    fun `read treats an undecodable section payload as an empty section list`() {
        val directory = Files.createTempDirectory("paper-cache-sections")
        val cache = ReadablePaperCache(directory)
        val key = "7".repeat(64)
        cache.write(key, record("sections"))
        val manifest = directory.resolve("$key.manifest")

        write(
            manifest,
            String(Files.readAllBytes(manifest))
                .replace(Regex("sections=.*"), "sections=not-base64%%"),
        )

        val result = cache.read(key)

        assertEquals(emptyList<ReadablePaperSection>(), result?.sections)
        assertTrue(Files.exists(directory.resolve("$key.body.html")))
    }

    @Test
    fun `round trip preserves source license and document mapping`() {
        val directory = Files.createTempDirectory("paper-cache-roundtrip")
        val cache = ReadablePaperCache(directory)
        val key = "d".repeat(64)
        val written = record("round-trip").copy(
            sourceLicense = "CC-BY-4.0",
            sections = listOf(ReadablePaperSection("S1", "Intro", 1)),
            warnings = setOf(ReadablePaperWarning.TABLE_OF_CONTENTS_MISSING),
        )
        cache.write(key, written)

        val read = checkNotNull(cache.read(key))
        val document = read.toDocument(
            title = "Paper",
            sourceProvider = "provider-1",
            sourceVersion = "v1",
            license = null,
            servedFromCache = true,
        )

        assertEquals(written, read)
        assertEquals("CC-BY-4.0", document.license)
        assertTrue(document.servedFromCache)
        assertEquals(listOf(ReadablePaperSection("S1", "Intro", 1)), document.sections)
    }

    @Test
    fun `write rejects invalid key body and total budgets`() {
        val directory = Files.createTempDirectory("paper-cache-limits")
        val cache = ReadablePaperCache(directory, maximumCachedBodyBytes = 8, maximumTotalCacheBytes = 64)

        assertThrowsIllegalArgument { cache.write("not-a-key", record("x")) }
        assertThrowsIllegalArgument { cache.write("e".repeat(64), record("123456789")) }
        assertThrowsIllegalArgument {
            cache.write("f".repeat(64), record("12345678").copy(sourceUrl = "https://example.org/${"x".repeat(100)}"))
        }
    }

    @Test
    fun `pruning removes orphan oversized and temporary entries`() {
        val directory = Files.createTempDirectory("paper-cache-prune")
        val cache = ReadablePaperCache(directory, maximumCachedBodyBytes = 1_024, maximumTotalCacheBytes = 2_000)
        val orphanBody = directory.resolve("${"1".repeat(64)}.body.html")
        val oversizedBody = directory.resolve("${"2".repeat(64)}.body.html")
        val oversizedManifest = directory.resolve("${"2".repeat(64)}.manifest")
        Files.write(orphanBody, ByteArray(10))
        Files.write(oversizedBody, ByteArray(2_000))
        Files.write(oversizedManifest, ByteArray(1))
        Files.write(directory.resolve(".stale.body.part"), ByteArray(1))
        Files.write(directory.resolve(".stale.manifest.part"), ByteArray(1))

        cache.write("3".repeat(64), record("usable"))

        assertFalse(Files.exists(orphanBody))
        assertFalse(Files.exists(oversizedBody))
        assertFalse(Files.exists(oversizedManifest))
        assertFalse(Files.exists(directory.resolve(".stale.body.part")))
        assertFalse(Files.exists(directory.resolve(".stale.manifest.part")))
        assertEquals("usable", cache.read("3".repeat(64))?.bodyHtml?.removePrefix("<article>")?.removeSuffix("</article>"))
    }

    @Test
    fun `verified asset reuse holds until its size or modification time changes`() {
        val directory = Files.createTempDirectory("readable-asset-memo")
        val groupKey = sha256("group")
        val bytes = "figure-one".toByteArray()
        val asset = ReadablePaperAsset(sha256("figure"), "image/png", sha256("figure-one"), bytes.size.toLong())
        val cache = ReadablePaperCache(directory).assetCache
        cache.write(groupKey, asset, bytes)
        val path = assetPath(directory, groupKey, asset)

        assertEquals("figure-one", cache.open(groupKey, asset).readText())
        val verifiedModified = Files.getLastModifiedTime(path)

        Files.write(path, "figure-two".toByteArray())
        Files.setLastModifiedTime(path, verifiedModified)
        assertEquals("figure-two", cache.open(groupKey, asset).readText())

        Files.setLastModifiedTime(path, FileTime.fromMillis(verifiedModified.toMillis() + 60_000L))
        assertNull(cache.open(groupKey, asset))

        Files.write(path, bytes)
        Files.setLastModifiedTime(path, FileTime.fromMillis(verifiedModified.toMillis() + 120_000L))
        assertEquals("figure-one", cache.open(groupKey, asset).readText())
    }

    @Test
    fun `asset open verifies content on first use in every new session`() {
        val directory = Files.createTempDirectory("readable-asset-first-open")
        val groupKey = sha256("group")
        val bytes = "figure-one".toByteArray()
        val asset = ReadablePaperAsset(sha256("figure"), "image/png", sha256("figure-one"), bytes.size.toLong())
        ReadablePaperCache(directory).assetCache.write(groupKey, asset, bytes)
        Files.write(assetPath(directory, groupKey, asset), "figure-two".toByteArray())

        assertNull(ReadablePaperCache(directory).assetCache.open(groupKey, asset))
    }

    private fun assetPath(directory: Path, groupKey: String, asset: ReadablePaperAsset) =
        directory.resolveSibling("${directory.fileName}-assets").resolve(groupKey).resolve("${asset.id}.asset")

    private fun ReadablePaperAssetContent?.readText(): String? =
        this?.inputStream?.use { it.readBytes().decodeToString() }

    @Test
    fun `identity read propagates cancellation during asset verification and keeps the entry`() {
        val directory = Files.createTempDirectory("paper-cache-cancel")
        val cache = ReadablePaperCache(directory)
        val renderer = READABLE_RENDERER_CONTRACT_VERSION
        val identity = ReadablePaperCacheIdentity("provider-1", "record-1", "v1")
        val contract = "readable-v1"
        val key = ReadablePaperCache.keyFor(
            identity.providerId,
            identity.providerRecordId,
            identity.sourceVersion,
            contract,
            renderer,
        )
        val bytes = byteArrayOf(1, 2, 3, 4)
        val asset = ReadablePaperAsset(
            id = "%064x".format(1),
            mediaType = "image/png",
            sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) },
            byteLength = bytes.size.toLong(),
        )
        cache.assetCache.write(key, asset, bytes)
        cache.write(
            key,
            record("assets").copy(
                sourceProvider = identity.providerId,
                sourceRecordId = identity.providerRecordId,
                sourceVersion = identity.sourceVersion,
                readableContractVersion = contract,
                rendererContractVersion = renderer,
                assetGroupKey = key,
                assets = listOf(asset),
            ),
        )

        try {
            cache.readForIdentity(identity, renderer, checkActive = { throw CancellationException("cancelled") })
            fail("Cancellation was swallowed")
        } catch (_: CancellationException) {
        }

        assertTrue(Files.exists(directory.resolve("$key.body.html")))
        assertEquals("<article>assets</article>", cache.readForIdentity(identity, renderer)?.paper?.bodyHtml)
    }

    private fun record(label: String): CachedReadablePaper {
        val body = "<article>$label</article>"
        return CachedReadablePaper(
            bodyHtml = body,
            sourceUrl = "https://example.org/papers/$label",
            sourceSha256 = "a".repeat(64),
            documentSha256 = sha256(body),
            retrievedAt = Instant.parse("2026-08-12T00:00:00Z"),
            sourceLicense = null,
            sections = emptyList(),
            warnings = emptySet(),
        )
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private fun write(path: java.nio.file.Path, value: String) {
        Files.write(path, value.toByteArray())
    }

    private fun assertThrowsIllegalArgument(block: () -> Unit) {
        try {
            block()
        } catch (_: IllegalArgumentException) {
            return
        }
        throw AssertionError("Expected IllegalArgumentException")
    }
}
