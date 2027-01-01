package dev.paperreader.logic.interop

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperAuthor
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.identity.IdentifierNormalizer
import java.nio.charset.CharacterCodingException
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.DateTimeException
import java.time.LocalDate

private val PMID = Regex("[0-9]{1,12}")
private val PMCID = Regex("PMC[0-9]{1,12}")
private val PUBLICATION_DATE = Regex("^(\\d{4})(?:[-/](\\d{1,2})(?:[-/](\\d{1,2}))?)?$")

internal fun isCitationKey(key: String): Boolean = key.length in 1..128 && key.all {
    it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "_:.+/-"
}

enum class BibliographyFormat {
    BIBTEX,
    RIS,
}

data class BibliographyDate(
    val year: Int,
    val month: Int? = null,
    val day: Int? = null,
) {
    init {
        require(year in 1..9999)
        require(month == null || month in 1..12)
        require(day == null || month != null)
        if (month != null && day != null) LocalDate.of(year, month, day)
    }

    fun toLocalDateOrNull(): LocalDate? = if (month != null && day != null) {
        LocalDate.of(year, month, day)
    } else {
        null
    }

    override fun toString(): String = buildString {
        append(year.toString().padStart(4, '0'))
        month?.let { append('-'); append(it.toString().padStart(2, '0')) }
        day?.let { append('-'); append(it.toString().padStart(2, '0')) }
    }
}

data class BibliographyEntry(
    val title: String,
    val authors: List<PaperAuthor> = emptyList(),
    val identifiers: Set<PaperIdentifier> = emptySet(),
    val abstractText: String? = null,
    val publishedAt: BibliographyDate? = null,
    val sourceUrl: String? = null,
    val entryType: String = "article",
    val citationKey: String? = null,
    val keywords: List<String> = emptyList(),
) {
    init {
        require(title.isNotBlank() && title == title.trim() && title.length <= MAX_FIELD_CHARACTERS)
        require(keywords.size <= MAX_KEYWORDS_PER_ENTRY)
        require(keywords.all { it.isNotBlank() && it == it.trim() && it.length <= MAX_FIELD_CHARACTERS })
        require(authors.size <= MAX_AUTHORS_PER_ENTRY)
        require(authors.all { it.displayName == it.displayName.trim() && it.displayName.length <= MAX_FIELD_CHARACTERS })
        require(abstractText == null || (abstractText.isNotBlank() && abstractText.length <= MAX_FIELD_CHARACTERS))
        require(entryType.length in 1..32 && entryType.first() in 'a'..'z')
        require(entryType.all { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '-' })
        require(citationKey == null || isCitationKey(citationKey))
        require(sourceUrl == null || isSafeWebUrl(sourceUrl))
        require(identifiers.all { it.type != IdentifierType.PROVIDER })
        require(identifiers.all { canonicalIdentifier(it.type, it.value) == it }) {
            "Bibliography identifiers must be canonical"
        }
    }
}

enum class BibliographyErrorCode {
    INVALID_UTF8,
    TOO_LARGE,
    MALFORMED,
    UNSUPPORTED_SYNTAX,
    DUPLICATE_FIELD,
    DUPLICATE_RECORD,
    INVALID_METADATA,
    LIMIT_EXCEEDED,
}

data class BibliographyError(val code: BibliographyErrorCode, val message: String)

sealed interface BibliographyParseResult {
    data class Success(val entries: List<BibliographyEntry>) : BibliographyParseResult
    data class Failure(val error: BibliographyError) : BibliographyParseResult
}

object BibliographyCodec {
    fun parse(format: BibliographyFormat, input: ByteArray): BibliographyParseResult {
        if (input.size > MAX_INPUT_BYTES) return failure(BibliographyErrorCode.TOO_LARGE, "Input exceeds the size limit")
        val text = try {
            val decoded = input.decodeToString()
            if ('\uFFFD' in decoded) input.decodeToString(throwOnInvalidSequence = true) else decoded
        } catch (_: CharacterCodingException) {
            return failure(BibliographyErrorCode.INVALID_UTF8, "Input is not valid UTF-8")
        }
        return parseBounded(format, text)
    }

    fun parse(format: BibliographyFormat, input: String): BibliographyParseResult {
        if (!input.fitsBibliographyLimit()) {
            return failure(BibliographyErrorCode.TOO_LARGE, "Input exceeds the size limit")
        }
        return parseBounded(format, input)
    }

    private fun parseBounded(format: BibliographyFormat, input: String): BibliographyParseResult {
        val text = input.removePrefix("\uFEFF")
        return try {
            val entries = when (format) {
                BibliographyFormat.BIBTEX -> BibTeXParser(text).parse()
                BibliographyFormat.RIS -> RisParser(text).parse()
            }
            BibliographyParseResult.Success(entries)
        } catch (error: ParseProblem) {
            BibliographyParseResult.Failure(BibliographyError(error.code, error.message ?: "Invalid bibliography"))
        } catch (error: IllegalArgumentException) {
            BibliographyParseResult.Failure(
                BibliographyError(BibliographyErrorCode.INVALID_METADATA, error.message ?: "Invalid metadata"),
            )
        } catch (_: DateTimeException) {
            failure(BibliographyErrorCode.INVALID_METADATA, "Invalid publication date")
        }
    }

    fun encode(format: BibliographyFormat, entries: List<BibliographyEntry>): String {
        require(entries.size <= MAX_RECORDS) { "Too many bibliography records" }
        val text = when (format) {
            BibliographyFormat.BIBTEX -> BibTeXWriter.write(entries)
            BibliographyFormat.RIS -> RisWriter.write(entries)
        }
        require(text.fitsBibliographyLimit()) {
            "Encoded bibliography exceeds the size limit"
        }
        return text
    }
}

const val MAX_BIBLIOGRAPHY_INPUT_BYTES = 8 * 1024 * 1024
internal const val MAX_INPUT_BYTES = MAX_BIBLIOGRAPHY_INPUT_BYTES
internal const val MAX_RECORDS = 20_000
internal const val MAX_FIELDS_PER_RECORD = 48
internal const val MAX_FIELD_CHARACTERS = 256_000
internal const val MAX_AUTHORS_PER_ENTRY = 256
internal const val MAX_KEYWORDS_PER_ENTRY = 50
internal const val MAX_BRACE_DEPTH = 24

internal class ParseProblem(val code: BibliographyErrorCode, message: String) : RuntimeException(message)

internal fun failure(code: BibliographyErrorCode, message: String) =
    BibliographyParseResult.Failure(BibliographyError(code, message))

internal fun canonicalIdentifier(type: IdentifierType, rawValue: String): PaperIdentifier {
    val value = rawValue.trim()
    val canonical = when (type) {
        IdentifierType.DOI -> IdentifierNormalizer.doi(value)
        IdentifierType.ARXIV -> IdentifierNormalizer.arxiv(value).baseId
        IdentifierType.PMID -> value.removePrefixIgnoreCase("PMID:").trim().also {
            require(PMID.matches(it)) { "Invalid PMID" }
        }
        IdentifierType.PMCID -> value.removePrefixIgnoreCase("PMCID:").trim().uppercase().also {
            require(PMCID.matches(it)) { "Invalid PMCID" }
        }
        IdentifierType.PROVIDER -> error("Provider identifiers are not bibliography identifiers")
    }
    return IdentifierNormalizer.canonical(PaperIdentifier(type, canonical))
}

internal fun String.removePrefixIgnoreCase(prefix: String): String =
    if (startsWith(prefix, ignoreCase = true)) drop(prefix.length) else this

internal fun isSafeWebUrl(raw: String): Boolean = runCatching {
    val uri = java.net.URI(raw.trim())
    uri.scheme?.lowercase() in setOf("http", "https") && !uri.host.isNullOrBlank() && uri.userInfo == null
}.getOrDefault(false)

private val recordIdentifierOrder = compareBy<PaperIdentifier> { it.type.name }.thenBy { it.value }

fun stableBibliographyRecordId(entry: BibliographyEntry): String {
    val digest = MessageDigest.getInstance("SHA-256")
    fun updateField(field: String) {
        val bytes = field.toByteArray(StandardCharsets.UTF_8)
        digest.update((bytes.size ushr 24).toByte())
        digest.update((bytes.size ushr 16).toByte())
        digest.update((bytes.size ushr 8).toByte())
        digest.update(bytes.size.toByte())
        digest.update(bytes)
    }

    updateField(entry.entryType.lowercase())
    updateField(entry.title.trim())
    for (author in entry.authors) updateField(author.displayName)
    val identifiers = if (entry.identifiers.size > 1) entry.identifiers.sortedWith(recordIdentifierOrder) else entry.identifiers
    for (identifier in identifiers) updateField("${identifier.type.name}:${identifier.value}")
    entry.publishedAt?.let { updateField(it.toString()) }
    entry.abstractText?.let { updateField(it.trim()) }
    entry.sourceUrl?.let { updateField(it.trim()) }
    val hex = digest.digest().toHexString()
    return "bib-$hex"
}

internal fun dateFromFields(
    date: String?,
    year: String?,
    month: String?,
    day: String?,
): BibliographyDate? {
    val fromDate = date?.trim()?.takeIf(String::isNotEmpty)?.let(::parseDate)
    val partYear = year?.trim()?.takeIf(String::isNotEmpty)?.toIntOrNull()
        ?: if (year?.isNotBlank() == true) throw IllegalArgumentException("Invalid publication year") else null
    val partMonth = month?.trim()?.takeIf(String::isNotEmpty)?.let(::parseMonth)
    val partDay = day?.trim()?.takeIf(String::isNotEmpty)?.toIntOrNull()
        ?: if (day?.isNotBlank() == true) throw IllegalArgumentException("Invalid publication day") else null
    if (fromDate == null && partYear == null && (partMonth != null || partDay != null)) {
        throw IllegalArgumentException("Month and day require a publication year")
    }
    if (fromDate != null && partYear != null && fromDate.year != partYear) {
        throw IllegalArgumentException("Conflicting publication year fields")
    }
    if (fromDate?.month != null && partMonth != null && fromDate.month != partMonth) {
        throw IllegalArgumentException("Conflicting publication month fields")
    }
    if (fromDate?.day != null && partDay != null && fromDate.day != partDay) {
        throw IllegalArgumentException("Conflicting publication day fields")
    }
    val resolvedYear = fromDate?.year ?: partYear ?: return null
    return BibliographyDate(
        year = resolvedYear,
        month = fromDate?.month ?: partMonth,
        day = fromDate?.day ?: partDay,
    )
}

internal fun parseDate(value: String): BibliographyDate {
    val match = PUBLICATION_DATE.matchEntire(value.trim())
        ?: throw IllegalArgumentException("Invalid publication date")
    return BibliographyDate(
        year = match.groupValues[1].toInt(),
        month = match.groupValues[2].takeIf(String::isNotEmpty)?.toInt(),
        day = match.groupValues[3].takeIf(String::isNotEmpty)?.toInt(),
    )
}

private fun parseMonth(value: String): Int {
    value.toIntOrNull()?.let { return it }
    return when (value.trim().lowercase().removeSuffix(".")) {
        "jan", "january" -> 1
        "feb", "february" -> 2
        "mar", "march" -> 3
        "apr", "april" -> 4
        "may" -> 5
        "jun", "june" -> 6
        "jul", "july" -> 7
        "aug", "august" -> 8
        "sep", "sept", "september" -> 9
        "oct", "october" -> 10
        "nov", "november" -> 11
        "dec", "december" -> 12
        else -> throw IllegalArgumentException("Unsupported month value")
    }
}

private const val MAX_UTF8_BYTES_PER_CODE_UNIT = 3
private const val ALWAYS_FITS_CHARS = MAX_INPUT_BYTES / MAX_UTF8_BYTES_PER_CODE_UNIT

private fun String.fitsBibliographyLimit(): Boolean =
    length <= ALWAYS_FITS_CHARS || (length <= MAX_INPUT_BYTES && utf8Bytes() <= MAX_INPUT_BYTES)

private fun CharSequence.utf8Bytes(start: Int = 0, end: Int = length): Int {
    var size = 0
    var index = start
    while (index < end) {
        val c = this[index++]
        size += when {
            c < '\u0080' -> 1
            c < '\u0800' -> 2
            !c.isSurrogate() -> 3
            c.isHighSurrogate() && index < end && this[index].isLowSurrogate() -> {
                index++
                4
            }
            else -> return subSequence(start, end).toString().toByteArray(StandardCharsets.UTF_8).size
        }
    }
    return size
}

private fun estimatedCharacters(entries: List<BibliographyEntry>): Int {
    var size = 0L
    for (entry in entries) {
        size += 64L + entry.title.length + (entry.abstractText?.length ?: 0)
        size += entry.authors.sumOf { it.displayName.length + 8L }
        if (entry.publishedAt != null) size += 64
        if (size >= MAX_INPUT_BYTES) return MAX_INPUT_BYTES
    }
    return size.toInt()
}

internal class BoundedBibliographyText(entries: List<BibliographyEntry>) {
    private val capacity = estimatedCharacters(entries)
    private val value = StringBuilder(minOf(capacity, 1024))
    private var bytes = -1

    fun reserveRemaining() {
        value.ensureCapacity(capacity)
    }

    private fun account(extra: Int) {
        if (bytes < 0) bytes = value.utf8Bytes()
        require(extra <= MAX_INPUT_BYTES - bytes) { "Encoded bibliography exceeds the size limit" }
        bytes += extra
    }

    fun append(text: String): BoundedBibliographyText {
        if (text.length > ALWAYS_FITS_CHARS - value.length) account(text.utf8Bytes())
        value.append(text)
        return this
    }

    fun append(text: String, start: Int, end: Int): BoundedBibliographyText {
        if (end - start > ALWAYS_FITS_CHARS - value.length) account(text.utf8Bytes(start, end))
        value.append(text, start, end)
        return this
    }

    fun append(character: Char): BoundedBibliographyText {
        if (value.length >= ALWAYS_FITS_CHARS) account(if (character.code < 128) 1 else character.toString().utf8Bytes())
        value.append(character)
        return this
    }

    override fun toString(): String = value.toString()
}
