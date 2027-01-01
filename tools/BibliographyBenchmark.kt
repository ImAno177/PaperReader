import dev.paperreader.logic.domain.PaperAuthor
import dev.paperreader.logic.interop.BibliographyCodec
import dev.paperreader.logic.interop.BibliographyEntry
import dev.paperreader.logic.interop.BibliographyFormat
import dev.paperreader.logic.interop.BibliographyParseResult
import java.util.Locale

fun main() {
    for ((size, authors) in listOf(2_000 to 2_000, 2_000 to 100, 2_000 to 0, 8_000 to 0)) {
        val entries = List(size) { index ->
            BibliographyEntry(
                title = "Research paper $index",
                authors = if (authors == 0) emptyList() else listOf(PaperAuthor("Author${index % authors}, Jane")),
            )
        }
        measure("BibTeX $size entries, $authors authors") {
            BibliographyCodec.encode(BibliographyFormat.BIBTEX, entries)
        }
    }
    for (lines in listOf(20, 12_000)) {
        val abstract = List(lines) { "Result number $it" }.joinToString("\n")
        val entry = BibliographyEntry(title = "Research paper", abstractText = abstract)
        val input = BibliographyCodec.encode(BibliographyFormat.RIS, listOf(entry)).toByteArray()
        measure("RIS $lines lines") {
            val parsed = BibliographyCodec.parse(BibliographyFormat.RIS, input) as BibliographyParseResult.Success
            parsed.entries.single().abstractText!!
        }.also { check(it == abstract) }
    }
}

private fun measure(label: String, operation: () -> String): String {
    val expected = operation()
    val start = System.nanoTime()
    do {
        check(operation() == expected)
    } while (System.nanoTime() - start < 1_000_000_000L)
    val samples = LongArray(9) {
        val before = System.nanoTime()
        val result = operation()
        val elapsed = System.nanoTime() - before
        check(result == expected)
        elapsed
    }
    samples.sort()
    println(String.format(Locale.ROOT, "%s: %.4f ms, hash %08x", label, samples[4] / 1e6, expected.hashCode()))
    return expected
}
