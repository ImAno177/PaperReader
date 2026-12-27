package dev.paperreader.logic.interop

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperIdentifier

private const val ABSTRACT_INDENT = "      "

internal class RisParser(private val source: String) {
    fun parse(): List<BibliographyEntry> {
        val entries = mutableListOf<BibliographyEntry>()
        var fields: HashMap<String, MutableList<String>>? = null
        var recordFieldCount = 0
        var abstractField: MutableList<String>? = null
        val abstractBuffer = StringBuilder()
        forEachNonEmptyLine { start, end ->
            val field = abstractField
            if (field != null && source.startsWith(ABSTRACT_INDENT, start)) {
                if (abstractBuffer.isEmpty()) abstractBuffer.append(field.single())
                val contentStart = start + ABSTRACT_INDENT.length
                val extra = 1 + end - contentStart
                if (abstractBuffer.length + extra > MAX_FIELD_CHARACTERS) limit("RIS field is too long")
                abstractBuffer.append('\n').append(source, contentStart, end)
                return@forEachNonEmptyLine
            }
            if (source[start].isWhitespace() && source.substring(start, end).isBlank()) return@forEachNonEmptyLine
            if (field != null && abstractBuffer.isNotEmpty()) {
                field[0] = abstractBuffer.toString()
                abstractBuffer.clear()
            }
            abstractField = null
            val valueStart = fieldValueStart(start, end)
            val tag = source.substring(start, start + 2)
            val currentFields = fields
            if (currentFields == null) {
                if (tag != "TY") malformed("RIS record must begin with TY")
                fields = HashMap<String, MutableList<String>>().apply {
                    put("TY", mutableListOf(source.substring(valueStart, end)))
                }
                recordFieldCount = 1
                return@forEachNonEmptyLine
            }
            if (tag == "TY") malformed("RIS record is missing ER")
            if (tag == "ER") {
                if (source.substring(valueStart, end).isNotBlank()) {
                    malformed("RIS ER terminator must have an empty value")
                }
                entries += makeEntry(currentFields)
                fields = null
                recordFieldCount = 0
                if (entries.size > MAX_RECORDS) limit("Too many RIS records")
                return@forEachNonEmptyLine
            }
            if (tag !in IMPORTED) return@forEachNonEmptyLine
            if (tag !in REPEATABLE && currentFields.containsKey(tag)) {
                problem(BibliographyErrorCode.DUPLICATE_FIELD, "Duplicate RIS field '$tag'")
            }
            val author = tag in AUTHORS
            val values = currentFields.getOrPut(tag) { ArrayList<String>(if (author) 4 else 1) }
            if (author) {
                if (values.size >= MAX_AUTHORS_PER_ENTRY) limit("Too many RIS authors")
            } else {
                if (recordFieldCount >= MAX_FIELDS_PER_RECORD) limit("Too many RIS fields")
                recordFieldCount++
            }
            if (end - valueStart > MAX_FIELD_CHARACTERS) limit("RIS field is too long")
            values += source.substring(valueStart, end)
            if (tag == "AB" || tag == "N2") abstractField = values
        }
        if (fields != null) malformed("RIS record is missing ER")
        return entries
    }

    private fun fieldValueStart(start: Int, end: Int): Int {
        fun Char.isTagCharacter() = this in 'A'..'Z' || this in '0'..'9'
        fun invalid(): Nothing = malformed("RIS input must contain a tagged field or indented abstract continuation")
        if (end - start < 5 || !source[start].isTagCharacter() || !source[start + 1].isTagCharacter() ||
            !source.startsWith("  -", start + 2)
        ) invalid()
        val value = start + 5
        for (index in value until end) {
            when (source[index]) {
                '\u0085', '\u2028', '\u2029' -> invalid()
            }
        }
        return if (value < end && source[value] == ' ') value + 1 else value
    }

    private inline fun forEachNonEmptyLine(consume: (start: Int, end: Int) -> Unit) {
        var start = 0
        var cr = source.indexOf('\r')
        var lf = source.indexOf('\n')
        while (start < source.length) {
            val end = when {
                cr < 0 && lf < 0 -> source.length
                cr < 0 -> lf
                lf < 0 -> cr
                else -> minOf(cr, lf)
            }
            if (end > start) consume(start, end)
            start = end + 1
            if (end == cr) cr = source.indexOf('\r', start)
            if (end == lf) lf = source.indexOf('\n', start)
        }
    }

    private fun makeEntry(fields: Map<String, List<String>>): BibliographyEntry {
        fun oneOf(vararg tags: String): String? {
            var result: String? = null
            for (tag in tags) {
                val value = fields[tag]?.singleOrNull()?.trim() ?: continue
                if (result != null && value != result) malformed("RIS has conflicting ${tags.joinToString("/")} fields")
                result = value
            }
            return result
        }

        val title = oneOf("TI", "T1").orEmpty()
        if (title.isBlank()) malformed("RIS record is missing a title")
        val primary = fields["AU"].orEmpty()
        val alternate = fields["A1"].orEmpty()
        val authors = ArrayList<String>(primary.size + alternate.size)
        primary.mapTo(authors, String::trim)
        alternate.mapTo(authors, String::trim)
        if (authors.size > MAX_AUTHORS_PER_ENTRY || authors.any(String::isBlank)) limit("Invalid or excessive RIS authors")
        val identifiers = linkedSetOf<PaperIdentifier>()
        fields["DO"]?.singleOrNull()?.let { identifiers += canonicalIdentifier(IdentifierType.DOI, it) }
        fields["AN"].orEmpty().forEach { accession ->
            val value = accession.trim()
            when {
                value.startsWith("arxiv:", ignoreCase = true) -> identifiers += canonicalIdentifier(IdentifierType.ARXIV, value)
                value.startsWith("pmid:", ignoreCase = true) -> identifiers += canonicalIdentifier(IdentifierType.PMID, value)
                value.startsWith("pmcid:", ignoreCase = true) -> identifiers += canonicalIdentifier(IdentifierType.PMCID, value)
                value.startsWith("doi:", ignoreCase = true) -> identifiers += canonicalIdentifier(IdentifierType.DOI, value)
            }
        }
        val dates = DATE_FIELDS.mapNotNull { fields[it]?.singleOrNull()?.let(::parseRisDate) }
        val date = dates.maxByOrNull { if (it.day != null) 3 else if (it.month != null) 2 else 1 }
        if (date != null && dates.any { it.year != date.year || it.month != null && date.month != it.month || it.day != null && date.day != it.day }) {
            malformed("RIS has conflicting publication dates")
        }
        val url = (fields["UR"]?.singleOrNull() ?: fields["L2"]?.singleOrNull())?.trim()?.takeIf(String::isNotEmpty)
        if (url != null && !isSafeWebUrl(url)) malformed("RIS URL must use HTTP(S)")
        val recordType = fields["TY"]?.singleOrNull()?.trim()?.uppercase()
            ?.takeIf(String::isNotEmpty) ?: malformed("RIS record has an invalid type")
        return BibliographyEntry(
            title = title,
            authors = authors,
            identifiers = identifiers,
            abstractText = oneOf("AB", "N2")?.takeIf(String::isNotBlank),
            publishedAt = date,
            sourceUrl = url,
            entryType = fromRisType(recordType),
        )
    }

    private fun malformed(message: String): Nothing = problem(BibliographyErrorCode.MALFORMED, message)
    private fun limit(message: String): Nothing = problem(BibliographyErrorCode.LIMIT_EXCEEDED, message)
    private fun problem(code: BibliographyErrorCode, message: String): Nothing = throw ParseProblem(code, message)

    private companion object {
        val DATE_FIELDS = listOf("Y1", "PY", "DA")
        val AUTHORS = setOf("AU", "A1")
        val REPEATABLE = AUTHORS + "AN"
        val IMPORTED = REPEATABLE + setOf("TI", "T1", "DO", "AB", "N2", "Y1", "PY", "DA", "UR", "L2")
    }
}

internal object RisWriter {
    private val WHITESPACE = Regex("\\s+")

    fun write(entries: List<BibliographyEntry>): String = BoundedBibliographyText(entries).apply {
        entries.forEachIndexed { index, entry ->
            if (index > 0) append('\n')
            appendTag("TY", toRisType(entry.entryType))
            entry.authors.forEach { appendTag("AU", singleLine(it)) }
            appendTag("TI", singleLine(entry.title))
            entry.publishedAt?.let { date ->
                append(if (date.month == null) "PY  - " else "Y1  - ")
                appendTwoDigits(date.year / 100)
                appendTwoDigits(date.year % 100)
                date.month?.let { append('/'); appendTwoDigits(it) }
                date.day?.let { append('/'); appendTwoDigits(it) }
                append("\r\n")
            }
            if (entry.identifiers.isNotEmpty()) appendIdentifiers(entry.identifiers)
            entry.keywords.forEach { appendTag("KW", safeLine(it)) }
            entry.abstractText?.let { text ->
                if ('\r' !in text && '\n' !in text) {
                    appendTag("AB", safeLine(text))
                } else {
                    text.lineSequence().forEachIndexed { index, line ->
                        if (index == 0) appendTag("AB", safeLine(line))
                        else append(ABSTRACT_INDENT).append(safeLine(line)).append("\r\n")
                    }
                }
            }
            entry.sourceUrl?.let { appendTag("UR", safeLine(it)) }
            appendTag("ER", "")
        }
    }.toString()

    private fun BoundedBibliographyText.appendTwoDigits(value: Int) {
        append((value / 10).digitToChar()).append((value % 10).digitToChar())
    }

    private fun BoundedBibliographyText.appendIdentifiers(identifiers: Set<PaperIdentifier>) {
        val doiIdentifiers = identifiers.filter { it.type == IdentifierType.DOI }.sortedBy(PaperIdentifier::value)
        doiIdentifiers.firstOrNull()?.let { appendTag("DO", safeLine(it.value)) }
        (identifiers.filter { it.type != IdentifierType.DOI } + doiIdentifiers.drop(1))
            .sortedBy { it.type.name }
            .forEach { identifier ->
                val label = when (identifier.type) {
                    IdentifierType.ARXIV -> "arXiv"
                    IdentifierType.PMID -> "PMID"
                    IdentifierType.PMCID -> "PMCID"
                    IdentifierType.DOI -> "DOI"
                    IdentifierType.PROVIDER -> error("Provider IDs are not bibliographic")
                }
                appendTag("AN", "$label:${safeLine(identifier.value)}")
            }
    }

    private fun BoundedBibliographyText.appendTag(tag: String, value: String) {
        append(tag).append("  - ").append(value).append("\r\n")
    }

    private fun singleLine(value: String): String {
        if ('\n' !in value && '\r' !in value) return safeLine(value)
        return safeLine(value.replace(WHITESPACE) { match ->
            val run = match.value
            if ('\n' in run || '\r' in run) " " else run
        })
    }

    private fun safeLine(value: String): String {
        require('\n' !in value && '\r' !in value && '\u0000' !in value) { "RIS values must not contain line breaks or NUL" }
        return value
    }

    private fun toRisType(type: String): String = when (type.lowercase()) {
        "article", "journalarticle" -> "JOUR"
        "inproceedings", "conference" -> "CPAPER"
        "book" -> "BOOK"
        "incollection", "chapter" -> "CHAP"
        "phdthesis", "mastersthesis", "thesis" -> "THES"
        else -> "GEN"
    }

}

private val RIS_SLASH_DATE = Regex("^(\\d{4}(?:/\\d{1,2}){0,2})/+(?:[^\\d/].*)?$")

private fun parseRisDate(value: String): BibliographyDate {
    val date = value.trim()
    if (date.length == 10 && date[4] == '/' && date[7] == '/') {
        val year = date.decimal(0, 4)
        val month = date.decimal(5, 7)
        val day = date.decimal(8, 10)
        if (year != null && month != null && day != null) return BibliographyDate(year, month, day)
    }
    return parseDate(RIS_SLASH_DATE.matchEntire(date)?.groupValues?.get(1) ?: date)
}

private fun String.decimal(start: Int, end: Int): Int? {
    var result = 0
    for (index in start until end) {
        val digit = this[index] - '0'
        if (digit !in 0..9) return null
        result = result * 10 + digit
    }
    return result
}

private fun fromRisType(type: String): String = when (type) {
    "JOUR" -> "article"
    "CPAPER" -> "inproceedings"
    "BOOK" -> "book"
    "CHAP" -> "incollection"
    "THES" -> "thesis"
    else -> "misc"
}
