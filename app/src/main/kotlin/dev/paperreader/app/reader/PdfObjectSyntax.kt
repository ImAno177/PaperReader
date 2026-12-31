package dev.paperreader.app.reader

import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.abs
import kotlin.math.floor

internal interface PdfByteSource {
    val size: Long
    fun read(offset: Long, length: Int): ByteArray
}

internal fun Number.exactLong(range: LongRange = Long.MIN_VALUE..Long.MAX_VALUE): Long {
    val value = when (this) {
        is Double, is Float -> toDouble().let { d ->
            if (d.isNaN() || d != floor(d)) throw PdfFormatException("Number is not an integer")
            if (abs(d) >= EXACT_DOUBLE_LIMIT) throw PdfFormatException("Number is too large")
            d.toLong()
        }
        else -> toLong()
    }
    if (value !in range) throw PdfFormatException("Number is out of range")
    return value
}

internal fun Number.exactInt(range: IntRange): Int = exactLong(range.first.toLong()..range.last.toLong()).toInt()

private const val EXACT_DOUBLE_LIMIT = 9.0E18

internal class PdfByteArraySource(private val bytes: ByteArray) : PdfByteSource {
    override val size: Long = bytes.size.toLong()

    override fun read(offset: Long, length: Int): ByteArray {
        if (offset < 0L) throw PdfFormatException("Negative source offset")
        val start = offset.coerceIn(0L, size)
        val wanted = length.coerceAtLeast(0).toLong()
        val end = if (offset > size - wanted) size else (offset + wanted).coerceAtLeast(start)
        return bytes.copyOfRange(start.exactInt(0..bytes.size), end.exactInt(0..bytes.size))
    }
}

internal class PdfFormatException(message: String) : IOException(message)

internal data class PdfName(val value: String)

internal class PdfString(val bytes: ByteArray)

internal data class PdfRef(val number: Int, val generation: Int)

internal class PdfDictionary(val entries: Map<String, Any?>) {
    operator fun get(key: String): Any? = entries[key]
}

internal class PdfStreamObject(
    val dictionary: PdfDictionary,
    val dataOffset: Long,
    val length: Long,
)

internal class PdfIndirectObject(val number: Int, val value: Any?)

internal fun decodePdfText(bytes: ByteArray): String =
    decodePdfUnicode(bytes) ?: String(bytes, Charsets.ISO_8859_1)

internal fun decodePdfTitle(bytes: ByteArray): String = decodePdfUnicode(bytes) ?: buildString(bytes.size) {
    for (byte in bytes) {
        val code = byte.toInt() and 0xff
        append(
            when (code) {
                in 0x18..0x1f -> "˘ˇˆ˙˝˛˚˜"[code - 0x18]
                in 0x80..0x9e -> "•†‡…—–ƒ⁄‹›−‰„“”‘’‚™ﬁﬂŁŒŠŸŽıłœšž"[code - 0x80]
                0xa0 -> '€'
                0x7f, 0x9f, 0xad -> '\uFFFD'
                else -> code.toChar()
            },
        )
    }
}

private fun decodePdfUnicode(bytes: ByteArray): String? = when {
    bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
        String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
    bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
        String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
    else -> null
}

internal class PdfLexer(private val source: PdfByteSource) {
    var position: Long = 0L
    private var window = ByteArray(0)
    private var windowStart = 0L
    private val wordBuffer = StringBuilder()

    fun byteAt(offset: Long): Int {
        if (offset < 0L || offset >= source.size) return -1
        val index = offset - windowStart
        if (index >= 0 && index < window.size) return window[index.toInt()].toInt() and 0xff
        windowStart = offset
        window = source.read(offset, minOf(WINDOW_BYTES.toLong(), source.size - offset).exactInt(0..WINDOW_BYTES))
        if (window.isEmpty()) return -1
        return window[0].toInt() and 0xff
    }

    fun peek(): Int = byteAt(position)

    fun skipWhitespace() {
        while (true) {
            val b = peek()
            when {
                isWhitespace(b) -> position++
                b == PERCENT -> {
                    while (peek().let { it >= 0 && it != LF && it != CR }) position++
                }
                else -> return
            }
        }
    }

    fun readWord(): String {
        skipWhitespace()
        wordBuffer.clear()
        while (true) {
            val b = peek()
            if (b < 0 || isDelimiterOrWhitespace(b)) break
            if (wordBuffer.length >= MAX_TOKEN_LENGTH) throw PdfFormatException("Token is too long")
            wordBuffer.append(b.toChar())
            position++
        }
        return wordBuffer.toString()
    }

    fun readInteger(): Int = readWord().toIntOrNull()?.takeIf { it >= 0 }
        ?: throw PdfFormatException("Expected a non-negative integer")

    fun readLong(): Long = readWord().toLongOrNull() ?: throw PdfFormatException("Expected an integer")

    fun expectWord(expected: String) {
        if (readWord() != expected) throw PdfFormatException("Expected $expected")
    }

    fun parseValue(depth: Int = 0): Any? {
        if (depth > MAX_NESTING) throw PdfFormatException("PDF object nesting is too deep")
        skipWhitespace()
        return when (val b = peek()) {
            -1 -> throw PdfFormatException("Unexpected end of PDF")
            SLASH -> parseName()
            LEFT_PAREN -> parseLiteralString()
            LESS_THAN -> if (byteAt(position + 1) == LESS_THAN) parseDictionary(depth) else parseHexString()
            LEFT_BRACKET -> parseArray(depth)
            '+'.code, '-'.code, '.'.code, in '0'.code..'9'.code -> parseNumberOrReference()
            else -> when (val word = readWord()) {
                "true" -> true
                "false" -> false
                "null" -> null
                else -> throw PdfFormatException("Unexpected token $word after byte $b")
            }
        }
    }

    private fun parseName(): PdfName {
        position++
        val out = StringBuilder()
        while (true) {
            val b = peek()
            if (b < 0 || isDelimiterOrWhitespace(b)) break
            position++
            if (b == HASH) {
                val high = hexValue(byteAt(position))
                val low = hexValue(byteAt(position + 1))
                if (high != null && low != null) {
                    out.append((high * 16 + low).toChar())
                    position += 2
                } else {
                    out.append('#')
                }
            } else {
                out.append(b.toChar())
            }
        }
        return PdfName(out.toString())
    }

    private fun nextByte(): Int {
        val b = peek()
        if (b < 0) throw PdfFormatException("Unterminated PDF string")
        position++
        return b
    }

    private fun parseLiteralString(): PdfString {
        position++
        val out = ByteArrayOutputStream()
        var depth = 1
        while (true) {
            when (val b = nextByte()) {
                BACKSLASH -> when (val c = nextByte()) {
                    'n'.code -> out.write(LF)
                    'r'.code -> out.write(CR)
                    't'.code -> out.write(9)
                    'b'.code -> out.write(8)
                    'f'.code -> out.write(12)
                    CR -> if (peek() == LF) position++
                    LF -> Unit
                    in '0'.code..'7'.code -> {
                        var value = c - '0'.code
                        repeat(2) {
                            val digit = peek()
                            if (digit in '0'.code..'7'.code) {
                                value = value * 8 + (digit - '0'.code)
                                position++
                            }
                        }
                        out.write(value and 0xff)
                    }
                    else -> out.write(c)
                }
                LEFT_PAREN -> {
                    depth++
                    out.write(b)
                }
                RIGHT_PAREN -> {
                    depth--
                    if (depth == 0) return PdfString(out.toByteArray())
                    out.write(b)
                }
                else -> out.write(b)
            }
        }
    }

    private fun parseHexString(): PdfString {
        position++
        val out = ByteArrayOutputStream()
        var pendingHigh: Int? = null
        while (true) {
            val b = nextByte()
            if (b == GREATER_THAN) break
            if (isWhitespace(b)) continue
            val nibble = hexValue(b) ?: throw PdfFormatException("Invalid hexadecimal string")
            val high = pendingHigh
            if (high == null) {
                pendingHigh = nibble
            } else {
                out.write(high * 16 + nibble)
                pendingHigh = null
            }
        }
        pendingHigh?.let { out.write(it * 16) }
        return PdfString(out.toByteArray())
    }

    private fun parseArray(depth: Int): List<Any?> {
        position++
        val items = ArrayList<Any?>()
        while (true) {
            skipWhitespace()
            if (peek() == RIGHT_BRACKET) {
                position++
                return items
            }
            if (items.size >= MAX_ARRAY_ITEMS) throw PdfFormatException("PDF array is too large")
            items += parseValue(depth + 1)
        }
    }

    private fun parseDictionary(depth: Int): PdfDictionary {
        position += 2
        val entries = LinkedHashMap<String, Any?>()
        while (true) {
            skipWhitespace()
            if (peek() == GREATER_THAN && byteAt(position + 1) == GREATER_THAN) {
                position += 2
                return PdfDictionary(entries)
            }
            val key = parseValue(depth + 1) as? PdfName ?: throw PdfFormatException("Dictionary key is not a name")
            val value = parseValue(depth + 1)
            entries.putIfAbsent(key.value, value)
        }
    }

    private fun parseNumberOrReference(): Any {
        val first = position
        val word = readWord()
        if (INTEGER_WORD.matches(word)) {
            val integer = word.toLongOrNull() ?: throw PdfFormatException("Integer is out of range at $first")
            if (integer >= 0L) lookaheadReference(integer)?.let { return it }
            return integer
        }
        if (REAL_WORD.matches(word)) return word.toDouble()
        throw PdfFormatException("Invalid number at $first")
    }

    private fun lookaheadReference(number: Long): PdfRef? {
        val mark = position
        val generationWord = readWord().takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
        if (generationWord != null && readWord() == "R") {
            val generation = generationWord.toLongOrNull() ?: throw PdfFormatException("Generation number is out of range")
            return PdfRef(number.exactInt(0..Int.MAX_VALUE), generation.exactInt(0..Int.MAX_VALUE))
        }
        position = mark
        return null
    }

    private fun hexValue(byte: Int): Int? = when (byte) {
        in '0'.code..'9'.code -> byte - '0'.code
        in 'a'.code..'f'.code -> byte - 'a'.code + 10
        in 'A'.code..'F'.code -> byte - 'A'.code + 10
        else -> null
    }

    private fun isWhitespace(b: Int): Boolean = when (b) {
        0, 9, LF, 12, CR, 32 -> true
        else -> false
    }

    private fun isDelimiterOrWhitespace(b: Int): Boolean = when (b) {
        LEFT_PAREN, RIGHT_PAREN, LESS_THAN, GREATER_THAN, LEFT_BRACKET, RIGHT_BRACKET,
        '{'.code, '}'.code, SLASH, PERCENT -> true
        else -> isWhitespace(b)
    }

    private companion object {
        const val WINDOW_BYTES = 64 * 1024
        const val MAX_TOKEN_LENGTH = 256
        val INTEGER_WORD = Regex("[+-]?[0-9]+")
        val REAL_WORD = Regex("[+-]?(?:[0-9]+\\.?[0-9]*|\\.[0-9]+)")
        const val MAX_NESTING = 64
        const val MAX_ARRAY_ITEMS = 200_000
        const val LF = 10
        const val CR = 13
        const val PERCENT = '%'.code
        const val SLASH = '/'.code
        const val HASH = '#'.code
        const val BACKSLASH = '\\'.code
        const val LEFT_PAREN = '('.code
        const val RIGHT_PAREN = ')'.code
        const val LESS_THAN = '<'.code
        const val GREATER_THAN = '>'.code
        const val LEFT_BRACKET = '['.code
        const val RIGHT_BRACKET = ']'.code
    }
}
