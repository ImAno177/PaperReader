package dev.paperreader.logic.interop

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperAuthor
import dev.paperreader.logic.domain.PaperIdentifier

private const val ABSTRACT_INDENT = "      "

private fun String.hasUnicodeLineBreak() = '\u0085' in this || '\u2028' in this || '\u2029' in this

internal class RisParser(private val source: String) {
    private enum class Tag { TY, ER, TI, T1, DO, AB, N2, Y1, PY, DA, UR, L2, AU, A1, AN }

    private class Record {
        val values = arrayOfNulls<String>(Tag.entries.size)
        val authors = ArrayList<String>(4)
        var alternateAuthors: MutableList<String>? = null
        var accessions: MutableList<String>? = null
        var fieldCount = 1

        operator fun get(tag: Tag): String? = values[tag.ordinal]
        operator fun set(tag: Tag, value: String) {
            values[tag.ordinal] = value
        }
    }

    fun parse(): List<BibliographyEntry> {
        val entries = mutableListOf<BibliographyEntry>()
        var record: Record? = null
        var abstractField: Tag? = null
        val abstractBuffer = StringBuilder()
        forEachNonEmptyLine { start, end ->
            val current = record
            val field = abstractField
            if (field != null && current != null && source.startsWith(ABSTRACT_INDENT, start)) {
                if (abstractBuffer.isEmpty()) abstractBuffer.append(current[field])
                val contentStart = start + ABSTRACT_INDENT.length
                val extra = 1 + end - contentStart
                if (abstractBuffer.length + extra > MAX_FIELD_CHARACTERS) limit("RIS field is too long")
                abstractBuffer.append('\n').append(source, contentStart, end)
                return@forEachNonEmptyLine
            }
            if (source[start].isWhitespace() && source.substring(start, end).isBlank()) return@forEachNonEmptyLine
            if (field != null && current != null && abstractBuffer.isNotEmpty()) {
                current[field] = abstractBuffer.toString()
                abstractBuffer.clear()
            }
            abstractField = null
            val valueStart = fieldValueStart(start, end)
            val tag = TAGS[tagIndex(source[start], source[start + 1])]
            if (current == null) {
                if (tag != Tag.TY) malformed("RIS record must begin with TY")
                record = Record().apply { this[Tag.TY] = source.substring(valueStart, end) }
                return@forEachNonEmptyLine
            }
            when (tag) {
                null -> return@forEachNonEmptyLine
                Tag.TY -> malformed("RIS record is missing ER")
                Tag.ER -> {
                    if (source.substring(valueStart, end).isNotBlank()) malformed("RIS ER terminator must have an empty value")
                    entries += makeEntry(current)
                    record = null
                    if (entries.size > MAX_RECORDS) limit("Too many RIS records")
                    return@forEachNonEmptyLine
                }
                Tag.AU, Tag.A1 -> {
                    val authors = if (tag == Tag.AU) current.authors else current.alternateAuthors
                        ?: mutableListOf<String>().also { current.alternateAuthors = it }
                    if (authors.size >= MAX_AUTHORS_PER_ENTRY) limit("Too many RIS authors")
                    if (end - valueStart > MAX_FIELD_CHARACTERS) limit("RIS field is too long")
                    authors += source.substring(valueStart, end).trim()
                    return@forEachNonEmptyLine
                }
                else -> if (current[tag] != null) {
                    problem(BibliographyErrorCode.DUPLICATE_FIELD, "Duplicate RIS field '$tag'")
                }
            }
            if (current.fieldCount++ >= MAX_FIELDS_PER_RECORD) limit("Too many RIS fields")
            if (end - valueStart > MAX_FIELD_CHARACTERS) limit("RIS field is too long")
            val value = source.substring(valueStart, end)
            if (tag == Tag.AN) {
                val accessions = current.accessions ?: mutableListOf<String>().also { current.accessions = it }
                accessions += value
            } else {
                current[tag] = value
                if (tag == Tag.AB || tag == Tag.N2) abstractField = tag
            }
        }
        if (record != null) malformed("RIS record is missing ER")
        return entries
    }

    private val hasLineSeparators = source.hasUnicodeLineBreak()

    private fun fieldValueStart(start: Int, end: Int): Int {
        fun Char.isTagCharacter() = this in 'A'..'Z' || this in '0'..'9'
        fun invalid(): Nothing = malformed("RIS input must contain a tagged field or indented abstract continuation")
        if (end - start < 5 || !source[start].isTagCharacter() || !source[start + 1].isTagCharacter() ||
            !source.startsWith("  -", start + 2)
        ) invalid()
        val value = start + 5
        if (hasLineSeparators) for (index in value until end) {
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

    private fun makeEntry(fields: Record): BibliographyEntry {
        fun oneOf(first: Tag, second: Tag): String? {
            val a = fields[first]?.trim()
            val b = fields[second]?.trim()
            if (a != null && b != null && a != b) malformed("RIS has conflicting $first/$second fields")
            return a ?: b
        }

        val title = oneOf(Tag.TI, Tag.T1).orEmpty()
        if (title.isBlank()) malformed("RIS record is missing a title")
        val authors = fields.authors
        fields.alternateAuthors?.let { authors.addAll(it) }
        if (authors.size > MAX_AUTHORS_PER_ENTRY || authors.any(String::isBlank)) limit("Invalid or excessive RIS authors")
        val identifiers = linkedSetOf<PaperIdentifier>()
        fields[Tag.DO]?.let { identifiers += canonicalIdentifier(IdentifierType.DOI, it) }
        fields.accessions?.forEach { accession ->
            val value = accession.trim()
            when {
                value.startsWith("arxiv:", ignoreCase = true) -> identifiers += canonicalIdentifier(IdentifierType.ARXIV, value)
                value.startsWith("pmid:", ignoreCase = true) -> identifiers += canonicalIdentifier(IdentifierType.PMID, value)
                value.startsWith("pmcid:", ignoreCase = true) -> identifiers += canonicalIdentifier(IdentifierType.PMCID, value)
                value.startsWith("doi:", ignoreCase = true) -> identifiers += canonicalIdentifier(IdentifierType.DOI, value)
            }
        }
        val date = if (fields[Tag.PY] == null && fields[Tag.DA] == null) {
            fields[Tag.Y1]?.let(::parseRisDate)
        } else {
            val dates = DATE_FIELDS.mapNotNull { fields[it]?.let(::parseRisDate) }
            val best = dates.maxBy { if (it.day != null) 3 else if (it.month != null) 2 else 1 }
            if (dates.any { it.year != best.year || it.month != null && best.month != it.month || it.day != null && best.day != it.day }) {
                malformed("RIS has conflicting publication dates")
            }
            best
        }
        val url = (fields[Tag.UR] ?: fields[Tag.L2])?.trim()?.takeIf(String::isNotEmpty)
        if (url != null && !isSafeWebUrl(url)) malformed("RIS URL must use HTTP(S)")
        val recordType = fields[Tag.TY]?.trim()?.uppercase()
            ?.takeIf(String::isNotEmpty) ?: malformed("RIS record has an invalid type")
        return BibliographyEntry(
            title = title,
            authors = authors.map(::PaperAuthor),
            identifiers = identifiers,
            abstractText = oneOf(Tag.AB, Tag.N2)?.takeIf(String::isNotBlank),
            publishedAt = date,
            sourceUrl = url,
            entryType = fromRisType(recordType),
        )
    }

    private fun malformed(message: String): Nothing = problem(BibliographyErrorCode.MALFORMED, message)
    private fun limit(message: String): Nothing = problem(BibliographyErrorCode.LIMIT_EXCEEDED, message)
    private fun problem(code: BibliographyErrorCode, message: String): Nothing = throw ParseProblem(code, message)

    private companion object {
        const val TAG_WIDTH = 'Z' - '0' + 1
        val DATE_FIELDS = listOf(Tag.Y1, Tag.PY, Tag.DA)
        val TAGS = arrayOfNulls<Tag>(TAG_WIDTH * TAG_WIDTH).apply {
            for (tag in Tag.entries) this[tagIndex(tag.name[0], tag.name[1])] = tag
        }

        fun tagIndex(first: Char, second: Char) = (first - '0') * TAG_WIDTH + (second - '0')
    }
}

internal object RisWriter {
    private val LINE_BREAK = Regex("\r\n|[\r\n\u0085\u2028\u2029]")
    private val WHITESPACE = Regex("\\s+")

    fun write(entries: List<BibliographyEntry>): String = BoundedBibliographyText(entries).apply {
        entries.forEachIndexed { index, entry ->
            if (index == 1) reserveRemaining()
            if (index > 0) append('\n')
            appendTag("TY", toRisType(entry.entryType))
            entry.authors.forEach { appendTag("AU", singleLine(it.displayName)) }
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
            entry.keywords.forEach { appendTag("KW", singleLine(it)) }
            entry.abstractText?.let { abstract ->
                val text = normalizeLineBreaks(abstract)
                if ('\r' !in text && '\n' !in text) {
                    appendTag("AB", withoutNul(text))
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

    private val identifierOrder = compareBy<PaperIdentifier> { it.type.name }
        .thenBy { if (it.type == IdentifierType.DOI) it.value else null }

    private fun BoundedBibliographyText.appendIdentifiers(identifiers: Set<PaperIdentifier>) {
        val ordered = identifiers.sortedWith(identifierOrder)
        val primaryDoi = ordered.firstOrNull { it.type == IdentifierType.DOI }
        primaryDoi?.let { appendTag("DO", safeLine(it.value)) }
        for (identifier in ordered) {
            if (identifier == primaryDoi) continue
            val label = when (identifier.type) {
                IdentifierType.ARXIV -> "arXiv"
                IdentifierType.PMID -> "PMID"
                IdentifierType.PMCID -> "PMCID"
                IdentifierType.DOI -> "DOI"
                IdentifierType.PROVIDER -> error("Provider IDs are not bibliographic")
            }
            val value = safeLine(identifier.value)
            append("AN  - ").append(label).append(':').append(value).append("\r\n")
        }
    }

    private fun BoundedBibliographyText.appendTag(tag: String, value: String) {
        append(tag).append("  - ").append(value).append("\r\n")
    }

    private fun normalizeLineBreaks(value: String): String =
        if (value.hasUnicodeLineBreak()) value.replace(LINE_BREAK, "\n") else value

    private fun singleLine(raw: String): String {
        val value = normalizeLineBreaks(raw)
        if ('\n' !in value && '\r' !in value) return withoutNul(value)
        return safeLine(value.replace(WHITESPACE) { match ->
            val run = match.value
            if ('\n' in run || '\r' in run) " " else run
        })
    }

    private fun withoutNul(value: String): String {
        require('\u0000' !in value) { "RIS values must not contain line breaks or NUL" }
        return value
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
