package dev.paperreader.app.reader

import dev.paperreader.logic.domain.Annotation
import dev.paperreader.logic.domain.WorkId
import java.time.Instant
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadablePaperRenderingTest {
    @Test
    fun `rendered page allows no remote content and no script`() {
        val html = renderReadablePaperHtml("<article><h1>Paper</h1></article>", palette(), dark = false)

        assertTrue(html.contains("default-src 'none'"))
        assertFalse(html.contains("<script", ignoreCase = true))
    }

    @Test
    fun `a palette color that could escape css is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            renderReadablePaperHtml("<article>Paper</article>", palette().copy(link = "red; background:url(https://t.invalid)"), dark = false)
        }
    }

    @Test
    fun `annotation script carries anchors but never the note or quote text`() {
        val annotation = annotation(id = "ann-safe", note = "'); fetch('https://t.invalid'); //", quote = "<script>alert(1)</script>")

        val script = readableAnnotationRenderScript(listOf(annotation))

        assertTrue(script.contains("id:'ann-safe'"))
        assertFalse(script.contains(annotation.note!!))
        assertFalse(script.contains(annotation.quoteExact))
    }

    @Test
    fun `identifiers that can escape a script are rejected`() {
        assertFalse(readableAnnotationRenderScript(listOf(annotation("ann-'unsafe", null, "q"))).contains("ann-'unsafe"))
        listOf<() -> Unit>(
            { readableAnnotationNavigationScript("ann-'unsafe") },
            { readableSectionNavigationScript("section#https://t.invalid") },
            { readableSectionStepScript(listOf("S1", "x');alert(1);('"), forward = true) },
        ).forEach { assertThrows(IllegalArgumentException::class.java, it) }
    }

    @Test
    fun `only safe in-page fragments are routed through app-owned schemes`() {
        val links = "<a href='#bib.bib12'>12</a><a href='#bib%2Ebib3'>3</a><a href=\"#S3.F2\">F2</a><a href='#fn%3A1'>1</a>"
        val unchanged = listOf("#bad/id", "#bad%2Fid", "#bad%ZZ", "#fn%253A1", "https://example.org/#S3.F2")
        val source = links + unchanged.joinToString("") { "<a href='$it'>x</a>" }
        val rewritten = renderReadablePaperHtml(source, palette(), dark = false)
        assertTrue(rewritten.contains("href='paperreader-citation://anchor/bib.bib12'"))
        assertTrue(rewritten.contains("href='paperreader-citation://anchor/bib.bib3'"))
        assertTrue(rewritten.contains("href=\"paperreader-anchor://anchor/S3.F2\""))
        assertTrue(rewritten.contains("href='paperreader-anchor://anchor/fn:1'"))
        unchanged.forEach { assertTrue(rewritten.contains("href='$it'")) }
    }

    private fun palette() = ReadablePaperPalette(
        background = "#FFFFFF",
        surface = "#F4F4F4",
        text = "#111111",
        mutedText = "#555555",
        border = "#222222",
        link = "#0044AA",
        selection = "#FFEE99",
    )

    private fun annotation(id: String, note: String?, quote: String) = Annotation(
        id = id,
        workId = WorkId("work"),
        documentSha256 = "a".repeat(64),
        blockId = "prx-b00012",
        startOffset = 4,
        endOffset = 17,
        quotePrefix = "The ",
        quoteExact = quote,
        quoteSuffix = " model",
        pageIndex = null,
        note = note,
        color = "highlight",
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
    )
}
