package dev.paperreader.app.reader

import android.app.Application
import android.content.Context
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReadableReadAloudTest {
    @Test
    fun `batch script walks only readable paragraph blocks and reads math symbols or the localized label`() {
        val script = readableReadAloudBatchScript(null, "equation")

        assertTrue(script.contains(".paperreader-document"))
        assertTrue(script.contains("[data-paperreader-block-id]"))
        assertTrue(script.contains("const tags = ['P', 'LI', 'FIGCAPTION'"))
        assertTrue(script.contains(".ltx_bibliography"))
        assertTrue(script.contains(".ltx_note"))
        assertFalse(script.contains("alttext"))
        assertTrue(script.contains("math.querySelectorAll('annotation, annotation-xml')"))
        assertTrue(script.contains("math.getAttribute('display') !== 'block'"))
        assertTrue(script.contains("\"equation\""))
        assertFalse(script.contains("innerHTML"))
        assertFalse(script.contains("fetch("))
        assertFalse(script.contains("https://"))
    }

    @Test
    fun `batch script resumes after the last delivered block id`() {
        val script = readableReadAloudBatchScript("prx-b00007", "equation")

        assertTrue(script.contains("const afterId = 'prx-b00007';"))
    }

    @Test
    fun `batch script quotes the equation label as a JavaScript string`() {
        val script = readableReadAloudBatchScript(null, "equation\"); alert(1); (\"")

        assertTrue(script.contains(JSONObject.quote("equation\"); alert(1); (\"")))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `batch script rejects a block id outside the safe element id grammar`() {
        readableReadAloudBatchScript("x');alert(1);('", "equation")
    }

    @Test
    fun `scroll script targets only the verified block id`() {
        val script = readableReadAloudScrollScript("prx-b00001")

        assertTrue(script.contains("[data-paperreader-block-id=\"prx-b00001\"]"))
        assertTrue(script.contains("scrollIntoView"))
        assertTrue(script.contains("target.setAttribute('data-paperreader-speaking', '')"))
        assertTrue(script.contains("removeAttribute('data-paperreader-speaking')"))
        assertTrue(
            script.indexOf("removeAttribute('data-paperreader-speaking')") < script.indexOf("if (!target) return false"),
        )
        assertFalse(script.contains("https://"))
    }

    @Test
    fun `clear script removes only the speaking mark`() {
        val script = readableReadAloudClearScript()

        assertTrue(script.contains("removeAttribute('data-paperreader-speaking')"))
        assertFalse(script.contains("setAttribute"))
        assertFalse(script.contains("data-paperreader-block-id"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `scroll script rejects a block id that could break out of the selector`() {
        readableReadAloudScrollScript("\"]');alert(1);('")
    }

    @Test
    fun `batch result keeps only safe non-empty blocks in order`() {
        val raw = JSONObject.quote(
            """[{"id":"prx-b00001","text":"Hello"},{"id":"bad id","text":"x"},""" +
                """{"id":"prx-b00002","text":"   "},{"id":"prx-b00003","text":"World"}]""",
        )

        val blocks = readAloudBlocksFromScriptResult(raw)

        assertEquals(
            listOf(ReadAloudBlock("prx-b00001", "Hello"), ReadAloudBlock("prx-b00003", "World")),
            blocks,
        )
    }

    @Test
    fun `empty batch result means the paper has no more paragraphs`() {
        assertEquals(emptyList<ReadAloudBlock>(), readAloudBlocksFromScriptResult("\"[]\""))
    }

    @Test
    fun `missing or malformed batch results are not treated as an empty batch`() {
        assertNull(readAloudBlocksFromScriptResult(null))
        assertNull(readAloudBlocksFromScriptResult(""))
        assertNull(readAloudBlocksFromScriptResult("null"))
        assertNull(readAloudBlocksFromScriptResult("\"not json\""))
        assertNull(readAloudBlocksFromScriptResult("\"{\\\"id\\\":1}\""))
        assertNull(readAloudBlocksFromScriptResult("42"))
    }

    @Test
    fun `batch result clips each paragraph to the per-block limit`() {
        val raw = JSONObject.quote("""[{"id":"prx-b00001","text":"${"a".repeat(4500)}"}]""")

        val blocks = readAloudBlocksFromScriptResult(raw)

        assertEquals(4000, blocks?.single()?.text?.length)
    }

    @Test
    fun `short paragraphs are not split for speech`() {
        assertEquals(listOf("Short paragraph."), splitForSpeech("  Short paragraph.  ", 4000))
        assertEquals(emptyList<String>(), splitForSpeech("   ", 100))
    }

    @Test
    fun `long paragraphs split at sentence boundaries under the engine limit`() {
        val text = (1..30).joinToString(" ") { "Sentence number $it is here." }

        val chunks = splitForSpeech(text, 120)

        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 120 })
        assertTrue(chunks.all { it.endsWith(".") })
        assertEquals(text.split(" "), chunks.joinToString(" ").split(" "))
    }

    @Test
    fun `an oversized run without spaces is cut at the limit`() {
        val chunks = splitForSpeech("a".repeat(250), 100)

        assertEquals(listOf(100, 100, 50), chunks.map { it.length })
        assertEquals("a".repeat(250), chunks.joinToString(""))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `speech split rejects a non-positive limit`() {
        splitForSpeech("text", 0)
    }

    @Test
    fun `speech rate cycles through the listed speeds and wraps to the first`() {
        val cycle = generateSequence(0.75f) { nextSpeechRate(it) }.take(6).toList()

        assertEquals(listOf(0.75f, 1f, 1.25f, 1.5f, 2f, 0.75f), cycle)
    }

    @Test
    fun `unknown speech rates count as 1x when cycling`() {
        assertEquals(1.25f, nextSpeechRate(0.5f), 0f)
        assertEquals(1.25f, nextSpeechRate(Float.NaN), 0f)
    }

    @Test
    fun `speech rate labels drop trailing zeros`() {
        assertEquals(listOf("0.75", "1", "1.25", "1.5", "2"), SPEECH_RATES.map(::speechRateLabel))
    }

    @Test
    fun `stored speech rate round trips and falls back to 1x for unknown or corrupt values`() {
        val application = RuntimeEnvironment.getApplication()
        val preferences = ReadablePaperLayoutPreferences(application)

        assertEquals(1f, preferences.speechRate(), 0f)
        preferences.saveSpeechRate(1.5f)
        assertEquals(1.5f, preferences.speechRate(), 0f)
        preferences.saveSpeechRate(3f)
        assertEquals(1f, preferences.speechRate(), 0f)
        application.getSharedPreferences("readable-reader", Context.MODE_PRIVATE)
            .edit().putString("speech-rate", "fast").commit()
        assertEquals(1f, preferences.speechRate(), 0f)
    }
}
