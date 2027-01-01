package dev.paperreader.logic.interop

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperAuthor
import dev.paperreader.logic.domain.PaperIdentifier
import java.util.Locale

internal class BibTeXParser(private val source: String) {
    private var position = 0
    private val citationKeys = mutableSetOf<String>()

    fun parse(): List<BibliographyEntry> {
        val entries = mutableListOf<BibliographyEntry>()
        val fields = HashMap<String, String>()
        while (true) {
            skipWhitespace()
            if (position == source.length) return entries
            if (source[position] != '@') malformed("Expected a BibTeX entry")
            position++
            val type = readToken().lowercase(Locale.ROOT)
            if (type in UNSUPPORTED_DIRECTIVES) {
                unsupported("BibTeX @${type} directives are not evaluated or imported")
            }
            val opener = nextNonWhitespace()
            if (opener != '{' && opener != '(') malformed("Expected an entry delimiter")
            position++
            val closer = if (opener == '{') '}' else ')'
            val key = readUntilCommaOrClose(closer).trim()
            if (!isCitationKey(key)) {
                malformed("Invalid citation key")
            }
            if (!citationKeys.add(key.lowercase(Locale.ROOT))) {
                problem(BibliographyErrorCode.DUPLICATE_RECORD, "Duplicate BibTeX citation key")
            }
            if (position >= source.length || source[position] != ',') malformed("Expected a comma after citation key")
            position++

            fields.clear()
            while (true) {
                skipWhitespace()
                if (position >= source.length) malformed("Unterminated BibTeX entry")
                if (source[position] == closer) {
                    position++
                    break
                }
                if (fields.size >= MAX_FIELDS_PER_RECORD) limit("Too many BibTeX fields")
                val field = readFieldName()
                if (field.isEmpty()) malformed("Invalid BibTeX field name")
                skipWhitespace()
                if (position >= source.length || source[position] != '=') malformed("Expected '=' after BibTeX field")
                position++
                skipWhitespace()
                val value = readValue(field)
                if (fields.putIfAbsent(field, value) != null) {
                    problem(BibliographyErrorCode.DUPLICATE_FIELD, "Duplicate BibTeX field '$field'")
                }
                skipWhitespace()
                if (position < source.length && source[position] == '#') unsupported("BibTeX value concatenation is not supported")
                if (position < source.length && source[position] == ',') {
                    position++
                    skipWhitespace()
                    if (position < source.length && source[position] == ',') malformed("Unexpected repeated comma")
                } else if (position < source.length && source[position] != closer) {
                    malformed("Expected a comma or entry delimiter")
                }
            }
            if (entries.size >= MAX_RECORDS) limit("Too many BibTeX records")
            entries += entry(type, key, fields)
        }
    }

    private fun entry(type: String, key: String, fields: Map<String, String>): BibliographyEntry {
        val title = fields["title"]?.let(::decodeBibEscapes)?.trim().orEmpty()
        if (title.isBlank()) malformed("BibTeX record is missing a title")
        val authors = fields["author"]?.let(::splitBibAuthors).orEmpty()
        val identifiers = linkedSetOf<PaperIdentifier>()
        fields["doi"]?.let { identifiers += canonicalIdentifier(IdentifierType.DOI, decodeBibEscapes(it)) }
        fields["arxiv"]?.let { identifiers += canonicalIdentifier(IdentifierType.ARXIV, decodeBibEscapes(it)) }
        val archive = fields["archiveprefix"] ?: fields["eprinttype"]
        fields["eprint"]?.let { raw ->
            val eprint = decodeBibEscapes(raw)
            val isArxiv = archive.equals("arxiv", ignoreCase = true) ||
                runCatching { canonicalIdentifier(IdentifierType.ARXIV, eprint) }.isSuccess
            if (isArxiv) identifiers += canonicalIdentifier(IdentifierType.ARXIV, eprint)
        }
        fields["pmid"]?.let { identifiers += canonicalIdentifier(IdentifierType.PMID, decodeBibEscapes(it)) }
        fields["pmcid"]?.let { identifiers += canonicalIdentifier(IdentifierType.PMCID, decodeBibEscapes(it)) }
        val date = dateFromFields(
            date = fields["date"]?.let(::decodeBibEscapes),
            year = fields["year"]?.let(::decodeBibEscapes),
            month = fields["month"]?.let(::decodeBibEscapes),
            day = fields["day"]?.let(::decodeBibEscapes),
        )
        val url = fields["url"]?.let(::decodeBibEscapes)?.trim()?.takeIf(String::isNotEmpty)
        if (url != null && !isSafeWebUrl(url)) malformed("BibTeX URL must use HTTP(S)")
        return BibliographyEntry(
            title = title,
            authors = authors,
            identifiers = identifiers,
            abstractText = fields["abstract"]?.let(::decodeBibEscapes)?.takeIf(String::isNotBlank),
            publishedAt = date,
            sourceUrl = url,
            entryType = type,
            citationKey = key,
        )
    }

    private fun readValue(field: String): String {
        if (position >= source.length) malformed("Missing BibTeX value")
        return when (source[position]) {
            '{' -> readBracedValue()
            '"' -> readQuotedValue()
            else -> {
                val start = position
                while (position < source.length && source[position] != ',' && source[position] != '}' &&
                    source[position] != ')' && !source[position].isWhitespace()
                ) {
                    if (source[position] == '#') unsupported("BibTeX value concatenation is not supported")
                    position++
                }
                val value = source.substring(start, position)
                val isMonthName = field == "month" && value.lowercase(Locale.ROOT) in MONTH_MACROS
                if (value.isEmpty() || !(NUMERIC_VALUE.matches(value) || isMonthName)) {
                    unsupported("Only braced, quoted, numeric, and standard month values are supported")
                }
                value
            }
        }.also {
            if (it.length > MAX_FIELD_CHARACTERS) limit("BibTeX field is too long")
        }
    }

    private var nextEscape = 0
    private var nextBrace = 0

    private fun readBracedValue(): String {
        val start = position + 1
        if (nextEscape < start) nextEscape = source.indexOf('\\', start).takeIf { it >= 0 } ?: source.length
        if (nextBrace < start) nextBrace = source.indexOf('{', start).takeIf { it >= 0 } ?: source.length
        val close = source.indexOf('}', start)
        if (close >= 0 && close < nextEscape && close < nextBrace) {
            position = close + 1
            return source.substring(start, close)
        }

        var index = start
        var depth = 1
        while (index < source.length) {
            when (source[index++]) {
                '\\' -> index++
                '{' -> if (++depth > MAX_BRACE_DEPTH) limit("BibTeX brace nesting is too deep")
                '}' -> if (--depth == 0) {
                    position = index
                    return source.substring(start, index - 1)
                }
            }
        }
        malformed("Unterminated braced BibTeX value")
    }

    private fun readQuotedValue(): String {
        position++
        val start = position
        var braceDepth = 0
        while (position < source.length) {
            when (source[position]) {
                '\\' -> position = (position + 2).coerceAtMost(source.length)
                '{' -> {
                    braceDepth++
                    if (braceDepth > MAX_BRACE_DEPTH) limit("BibTeX brace nesting is too deep")
                    position++
                }
                '}' -> {
                    if (braceDepth == 0) malformed("Unbalanced brace in quoted BibTeX value")
                    braceDepth--
                    position++
                }
                '"' -> if (braceDepth == 0) {
                    val value = source.substring(start, position)
                    position++
                    return value
                } else position++
                else -> position++
            }
        }
        malformed("Unterminated quoted BibTeX value")
    }

    private fun readFieldName(): String {
        val start = position
        while (position < source.length && (source[position].isLetterOrDigit() || source[position] == '_' || source[position] == '-')) {
            position++
        }
        return source.substring(start, position).lowercase(Locale.ROOT)
    }

    private fun readToken(): String {
        skipWhitespace()
        val start = position
        while (position < source.length && (source[position].isLetterOrDigit() || source[position] == '_' || source[position] == '-')) {
            position++
        }
        if (position == start) malformed("Missing BibTeX entry type")
        return source.substring(start, position)
    }

    private fun readUntilCommaOrClose(closer: Char): String {
        val start = position
        while (position < source.length && source[position] != ',' && source[position] != closer) position++
        if (position >= source.length) malformed("Unterminated BibTeX citation key")
        return source.substring(start, position)
    }

    private fun nextNonWhitespace(): Char {
        skipWhitespace()
        if (position >= source.length) malformed("Missing BibTeX entry delimiter")
        return source[position]
    }

    private fun skipWhitespace() {
        while (position < source.length && source[position].isWhitespace()) position++
    }

    private fun malformed(message: String): Nothing = problem(BibliographyErrorCode.MALFORMED, message)
    private fun unsupported(message: String): Nothing = problem(BibliographyErrorCode.UNSUPPORTED_SYNTAX, message)
    private fun limit(message: String): Nothing = problem(BibliographyErrorCode.LIMIT_EXCEEDED, message)
    private fun problem(code: BibliographyErrorCode, message: String): Nothing = throw ParseProblem(code, message)

    private companion object {
        val NUMERIC_VALUE = Regex("[0-9]{1,4}")
        val UNSUPPORTED_DIRECTIVES = setOf("string", "preamble", "comment")
        val MONTH_MACROS = setOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    }
}

internal object BibTeXWriter {
    fun write(entries: List<BibliographyEntry>): String = BoundedBibliographyText(entries).apply {
        val usedKeys = HashSet<String>()
        val nextSuffix = HashMap<String, Int>()
        entries.forEachIndexed { index, entry ->
            if (index == 1) reserveRemaining()
            if (index > 0) append('\n')
            val baseKey = entry.citationKey ?: stableCitationKey(entry)
            val normalized = baseKey.lowercase(Locale.ROOT)
            val key = if (usedKeys.add(normalized)) {
                baseKey
            } else {
                require(entry.citationKey == null) { "Duplicate BibTeX citation key" }
                var suffix = nextSuffix[normalized] ?: 2
                var candidate = "$normalized-$suffix"
                while (!usedKeys.add(candidate)) {
                    suffix++
                    candidate = "$normalized-$suffix"
                }
                nextSuffix[normalized] = suffix + 1
                if (baseKey == normalized) candidate else "$baseKey-$suffix"
            }
            append('@').append(entry.entryType).append('{').append(key).append(",\n")
            appendField("title", entry.title)
            if (entry.authors.isNotEmpty()) {
                append("  author = {")
                entry.authors.forEachIndexed { authorIndex, author ->
                    if (authorIndex > 0) append(" and ")
                    val family = author.familyName?.trim()
                    val given = author.givenName?.trim()
                    if (family != null && given != null && family.isNamePart() && given.isNamePart()) {
                        appendBibText(family).append(", ").appendBibText(given)
                    } else {
                        append('{').appendBibText(author.displayName).append('}')
                    }
                }
                append("},\n")
            }
            entry.publishedAt?.let { date ->
                appendField("year", date.year.toString())
                date.month?.let { appendField("month", MONTHS[it - 1]) }
                date.day?.let { appendField("day", it.toString()) }
            }
            if (entry.identifiers.isNotEmpty()) appendIdentifiers(entry.identifiers)
            if (entry.keywords.isNotEmpty()) appendField("keywords", entry.keywords.joinToString(", "))
            entry.abstractText?.let { appendField("abstract", it) }
            entry.sourceUrl?.let { appendField("url", it) }
            append("}\n")
        }
    }.toString()

    private fun BoundedBibliographyText.appendIdentifiers(identifiers: Set<PaperIdentifier>) {
        var doi: String? = null
        var arxiv: String? = null
        var pmid: String? = null
        var pmcid: String? = null
        for (id in identifiers) {
            when (id.type) {
                IdentifierType.DOI -> if (doi == null || (doi.startsWith(ARXIV_DATACITE_DOI_PREFIX, ignoreCase = true) &&
                    !id.value.startsWith(ARXIV_DATACITE_DOI_PREFIX, ignoreCase = true))
                ) doi = id.value
                IdentifierType.ARXIV -> if (arxiv == null) arxiv = id.value
                IdentifierType.PMID -> if (pmid == null) pmid = id.value
                IdentifierType.PMCID -> if (pmcid == null) pmcid = id.value
                IdentifierType.PROVIDER -> Unit
            }
        }
        doi?.let { appendField("doi", it) }
        arxiv?.let {
            appendField("eprint", it)
            appendField("archiveprefix", "arXiv")
        }
        pmid?.let { appendField("pmid", it) }
        pmcid?.let { appendField("pmcid", it) }
    }

    private fun BoundedBibliographyText.appendField(name: String, value: String) {
        append("  ").append(name).append(" = {").appendBibText(value).append("},\n")
    }

    private fun stableCitationKey(entry: BibliographyEntry): String {
        val raw = entry.authors.firstOrNull()?.displayName.orEmpty()
        if (raw.isEmpty() && entry.publishedAt == null) return "paper"
        return buildString {
            for (c in raw) {
                if (c == ',' || c == ' ' || length == 24) break
                if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9') append(c)
            }
            if (isEmpty()) append("paper")
            entry.publishedAt?.let { append(it.year) }
        }
    }

    private val escapes = arrayOfNulls<String>(128).apply {
        for (c in "{}#$%&_") this[c.code] = "\\$c"
        this['\\'.code] = "\\textbackslash{}"
        this['^'.code] = "\\textasciicircum{}"
        this['~'.code] = "\\textasciitilde{}"
    }

    private fun BoundedBibliographyText.appendBibText(value: String): BoundedBibliographyText {
        var start = 0
        for (index in value.indices) {
            val code = value[index].code
            if (code >= escapes.size) continue
            val escape = escapes[code] ?: continue
            if (start < index) append(value, start, index)
            append(escape)
            start = index + 1
        }
        return if (start == 0) append(value) else append(value, start, value.length)
    }

    private const val ARXIV_DATACITE_DOI_PREFIX = "10.48550/"
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
}

private val BIB_COMMANDS = listOf("\\textbackslash{}" to '\\', "\\textasciicircum{}" to '^', "\\textasciitilde{}" to '~')

private fun decodeBibEscapes(value: String): String {
    var slash = value.indexOf('\\')
    if (slash < 0) return value
    val result = StringBuilder(value.length)
    var start = 0
    while (slash >= 0) {
        result.append(value, start, slash)
        val command = BIB_COMMANDS.firstOrNull { value.startsWith(it.first, slash) }
        if (command != null) {
            result.append(command.second)
            start = slash + command.first.length
        } else if (slash + 1 < value.length && value[slash + 1] in "{}#$%&_") {
            result.append(value[slash + 1])
            start = slash + 2
        } else {
            result.append('\\')
            start = slash + 1
        }
        slash = value.indexOf('\\', start)
    }
    return result.append(value, start, value.length).toString()
}

private fun String.hasAuthorSeparatorAt(index: Int): Boolean =
    index + 3 <= length && (index == 0 || this[index - 1].isWhitespace()) &&
        regionMatches(index, "and", 0, 3, ignoreCase = true) &&
        (index + 3 == length || this[index + 3].isWhitespace())

private fun String.isNamePart() = isNotEmpty() && indices.none { this[it] in ",{}" || hasAuthorSeparatorAt(it) }

private fun decodeBibAuthor(raw: String, from: Int, until: Int): PaperAuthor? {
    var start = from
    var end = until
    while (start < end && raw[start].isWhitespace()) start++
    while (start < end && raw[end - 1].isWhitespace()) end--
    if (start == end) return null
    var depth = 0
    var index = start
    var outerGroup = raw[start] == '{' && raw[end - 1] == '}'
    while (index < end && outerGroup) {
        when (raw[index]) {
            '\\' -> index++
            '{' -> depth++
            '}' -> {
                depth--
                if (depth == 0 && index < end - 1) outerGroup = false
            }
        }
        index++
    }
    val name = decodeBibEscapes(if (outerGroup) raw.substring(start + 1, end - 1) else raw.substring(start, end))
    val comma = name.indexOf(',')
    if (!outerGroup && comma > 0 && comma == name.lastIndexOf(',')) {
        val family = name.substring(0, comma).trim()
        val given = name.substring(comma + 1).trim()
        if (family.isNamePart() && given.isNamePart()) return PaperAuthor(name, given, family)
    }
    return PaperAuthor(name)
}

private fun splitBibAuthors(value: String): List<PaperAuthor> {
    val names = mutableListOf<PaperAuthor>()
    var start = 0
    var depth = 0
    var index = 0
    while (index < value.length) {
        when (value[index]) {
            '\\' -> index += 2
            '{' -> { depth++; index++ }
            '}' -> { depth--; if (depth < 0) throw ParseProblem(BibliographyErrorCode.MALFORMED, "Unbalanced author braces"); index++ }
            else -> {
                if (depth == 0 && value.hasAuthorSeparatorAt(index)) {
                    names += decodeBibAuthor(value, start, index)
                        ?: throw ParseProblem(BibliographyErrorCode.MALFORMED, "Empty BibTeX author")
                    if (names.size >= MAX_AUTHORS_PER_ENTRY) {
                        throw ParseProblem(BibliographyErrorCode.LIMIT_EXCEEDED, "Too many authors")
                    }
                    index += 3
                    while (index < value.length && value[index].isWhitespace()) index++
                    start = index
                } else index++
            }
        }
    }
    if (depth != 0) throw ParseProblem(BibliographyErrorCode.MALFORMED, "Unbalanced author braces")
    decodeBibAuthor(value, start, value.length)?.let { names += it }
    if (names.size > MAX_AUTHORS_PER_ENTRY) throw ParseProblem(BibliographyErrorCode.LIMIT_EXCEEDED, "Too many authors")
    return names
}
