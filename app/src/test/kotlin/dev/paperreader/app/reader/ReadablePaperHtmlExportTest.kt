package dev.paperreader.app.reader

import dev.paperreader.logic.reader.ReadablePaperAsset
import dev.paperreader.logic.reader.ReadablePaperDocument
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadablePaperHtmlExportTest {
    @Test
    fun `export keeps sanitized anchors and records immutable provenance`() {
        val document = document(
            title = "Attention <All> You Need / v2",
            bodyHtml = "<article><h1>Paper</h1><p><a href=\"#bib.bib1\">[1]</a></p></article>",
        )

        val html = renderReadablePaperExportHtml(document)

        assertTrue(html.contains("href=\"#bib.bib1\""))
        assertFalse(html.contains("paperreader-citation://"))
        assertTrue(html.contains("name=\"paperreader-source-url\""))
        assertTrue(html.contains("https://arxiv.org/html/1706.03762v2"))
        assertTrue(html.contains("name=\"paperreader-document-sha256\""))
        assertTrue(html.contains("arxiv-html-sanitizer-10"))
        assertTrue(html.contains("mobile-html-7"))
        assertTrue(html.contains("Paper Reader HTML export"))
        assertTrue(html.contains("padding: 24px var(--reader-side-margin) 112px"))
        assertFalse(html.contains("<script", ignoreCase = true))
    }

    @Test
    fun `export escapes metadata and creates a safe deterministic filename`() {
        val document = document(
            title = "A \"quoted\" paper: <safe>?",
            sourceVersion = "v2/unsafe",
            sourceUrl = "https://arxiv.org/html/1706.03762v2?q=1&x=2",
            license = "CC BY <3",
        )

        val html = renderReadablePaperExportHtml(document)

        assertTrue(html.contains("A &quot;quoted&quot; paper"))
        assertTrue(html.contains("CC BY &lt;3"))
        assertTrue(html.contains("q=1&amp;x=2"))
        assertTrue(readablePaperHtmlFileName(document).matches(Regex("[\\p{L}\\p{N}._-]+-[\\p{L}\\p{N}._-]+\\.html")))
        assertFalse(readablePaperHtmlFileName(document).contains('/'))
        assertFalse(readablePaperHtmlFileName(document).contains('\\'))
    }

    @Test
    fun `streamed export preserves Unicode whitespace and repeated images and flushes once`() = runBlocking {
        val assets = listOf(1, 2, 3, 65_537).mapIndexed { index, size ->
            ReadablePaperAsset(index.toString().repeat(64), "image/png", "a".repeat(64), size.toLong())
        }
        val bytes = assets.associate { asset -> asset.id to ByteArray(asset.byteLength.toInt()) { it.toByte() } }
        val pre = "<pre>α + β\n    研究 🔬\n  x = 2</pre>"
        val images = (assets + assets.first()).joinToString("") { "<img src='paperreader-asset://${it.id}'>" }
        val prefix = "<article>".padEnd(16_383, ' ') + "🔬"
        val paper = document(bodyHtml = "$prefix$pre$images<p>Fin ✨</p></article>").copy(assets = assets)
        val output = object : ByteArrayOutputStream() {
            var flushes = 0
            override fun flush() { flushes++ }
            override fun close() = error("The caller owns the output stream")
        }

        writeReadablePaperExportHtml(paper, { bytes[it.id] }, output)

        val expected = renderReadablePaperExportHtml(paper, bytes)
        assertTrue(expected.contains(pre))
        assertArrayEquals(expected.toByteArray(), output.toByteArray())
        assertEquals(1, output.flushes)
    }

    @Test
    fun `streamed export rejects missing and inconsistent images`() {
        val asset = ReadablePaperAsset("1".repeat(64), "image/png", "a".repeat(64), 2L)
        val paper = document(bodyHtml = "<img src=\"paperreader-asset://${asset.id}\">")
        fun export(assets: List<ReadablePaperAsset>, bytes: ByteArray?) = runBlocking {
            writeReadablePaperExportHtml(paper.copy(assets = assets), { bytes }, ByteArrayOutputStream())
        }

        assertThrows(IllegalArgumentException::class.java) { export(emptyList(), ByteArray(2)) }
        assertThrows(IllegalArgumentException::class.java) { export(listOf(asset, asset), ByteArray(2)) }
        assertThrows(IllegalStateException::class.java) { export(listOf(asset), null) }
        assertThrows(IllegalArgumentException::class.java) { export(listOf(asset), ByteArray(1)) }
    }

    @Test
    fun `streamed export counts base64 expansion against the output limit`() {
        val bytes = ByteArray(1024 * 1024)
        val asset = ReadablePaperAsset("1".repeat(64), "image/png", "a".repeat(64), bytes.size.toLong())
        val image = "<img src=\"paperreader-asset://${asset.id}\">"
        val paper = document(bodyHtml = image.repeat(48)).copy(assets = listOf(asset))
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { writeReadablePaperExportHtml(paper, { bytes }, OutputStream.nullOutputStream()) }
        }
    }

    private fun document(
        title: String = "Paper",
        bodyHtml: String = "<article><p>Paper text</p></article>",
        sourceVersion: String = "v2",
        sourceUrl: String = "https://arxiv.org/html/1706.03762v2",
        license: String? = "CC BY 4.0",
    ) = ReadablePaperDocument(
        bodyHtml = bodyHtml,
        title = title,
        sourceUrl = sourceUrl,
        sourceProvider = "arxiv",
        sourceVersion = sourceVersion,
        license = license,
        sourceSha256 = "a".repeat(64),
        documentSha256 = "b".repeat(64),
        retrievedAt = Instant.parse("2026-08-14T00:00:00Z"),
        servedFromCache = false,
        sections = emptyList(),
        warnings = emptySet(),
    )
}
