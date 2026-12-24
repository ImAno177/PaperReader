package dev.paperreader.app.res

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class TranslationParityTest {
    private val resDir = File("src/main/res")
    private val placeholder = Regex("%(\\d+\\$)?[-#+ 0,(]*\\d*(\\.\\d+)?[a-zA-Z]")

    @Test
    fun everyTranslationHasTheBaseKeysAndPlaceholders() {
        val base = entries(resDir.resolve("values"))
        val locales = resDir.listFiles { file -> file.isDirectory && file.name.startsWith("values-") }
            .orEmpty()
            .filter { dir -> dir.listFiles { file -> file.name.startsWith("strings") }.orEmpty().isNotEmpty() }
        assertTrue("expected at least one translation", locales.isNotEmpty())
        locales.forEach { dir ->
            val translated = entries(dir)
            assertEquals("${dir.name} keys", base.keys, translated.keys)
            translated.forEach { (key, texts) ->
                val expected = base.getValue(key).map(::placeholders).toSet()
                texts.forEach { text ->
                    assertTrue(
                        "${dir.name}/$key \"$text\" must use the placeholders of one of $expected",
                        placeholders(text) in expected,
                    )
                }
            }
        }
    }

    private fun placeholders(text: String): List<String> =
        placeholder.findAll(text.replace("%%", "")).map { it.value }.sorted().toList()

    private fun entries(dir: File): Map<String, List<String>> = buildMap {
        dir.listFiles { file -> file.name.startsWith("strings") && file.extension == "xml" }.orEmpty().forEach { file ->
            val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
            val nodes = root.childNodes
            for (index in 0 until nodes.length) {
                val element = nodes.item(index) as? Element ?: continue
                val name = element.getAttribute("name")
                when (element.tagName) {
                    "string" -> put(name, listOf(element.textContent))
                    "plurals" -> {
                        val items = element.getElementsByTagName("item")
                        put(name, (0 until items.length).map { items.item(it).textContent })
                    }
                }
            }
        }
    }
}
