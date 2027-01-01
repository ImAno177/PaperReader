package dev.paperreader.app.reader

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.DataFormatException
import java.util.zip.Inflater

internal class PdfDocumentReader(
    private val source: PdfByteSource,
    private val checkActive: () -> Unit,
) {
    private val lexer = PdfLexer(source)
    private val xref = HashMap<Int, PdfXrefEntry>()
    private val objectCache = HashMap<Int, Any?>()
    private val objectStreams = LinkedHashMap<Int, PdfObjectStreamData>(16, 0.75f, true)
    private var cachedObjectStreamBytes = 0L
    private var resolveDepth = 0
    private var workRemaining = MAX_WORK_UNITS
    private var decodedBytesRemaining = MAX_TOTAL_DECODED_BYTES
    private val nameTreeDestinations = HashMap<ByteBuffer, Any?>()
    private var trailer: PdfDictionary? = null

    private sealed interface PdfXrefEntry {
        data object Free : PdfXrefEntry
        data class Offset(val offset: Long) : PdfXrefEntry
        data class Compressed(val streamNumber: Int) : PdfXrefEntry
    }

    private class PdfObjectStreamData(
        val bytes: PdfByteSource,
        val size: Long,
        val firstOffset: Long,
        val offsets: Map<Int, Long>,
    ) {
        val lexer = PdfLexer(bytes)
    }

    fun open() {
        trailer = loadXrefChain()
    }

    fun catalog(): PdfDictionary {
        val root = trailer?.get("Root") as? PdfRef ?: throw PdfFormatException("Trailer has no Root")
        return objectValue(root.number) as? PdfDictionary ?: throw PdfFormatException("Root is not a dictionary")
    }

    fun dereference(value: Any?): Any? = if (value is PdfRef) objectValue(value.number) else value

    fun objectValue(number: Int): Any? {
        if (objectCache.containsKey(number)) return objectCache[number]
        val saved = lexer.position
        if (++resolveDepth > MAX_RESOLVE_DEPTH) throw PdfFormatException("Object references are nested too deeply")
        try {
            checkActive()
            val value = when (val entry = xref[number]) {
                is PdfXrefEntry.Offset -> parseIndirectObject(entry.offset, number).value
                is PdfXrefEntry.Compressed -> readCompressedObject(entry.streamNumber, number)
                PdfXrefEntry.Free, null -> null
            }
            objectCache[number] = value
            return value
        } finally {
            resolveDepth--
            lexer.position = saved
        }
    }

    fun collectPageIndexes(catalog: PdfDictionary): Map<Int, Int> {
        val pages = LinkedHashMap<Int, Int>()
        val root = catalog["Pages"] as? PdfRef ?: throw PdfFormatException("Catalog has no page tree")
        collectPages(root.number, 0, pages, HashSet())
        return pages
    }

    fun destinationPageIndex(destination: Any?, pageIndexes: Map<Int, Int>, depth: Int = 0): Int? {
        if (depth > MAX_DESTINATION_DEPTH) return null
        return when (destination) {
            is PdfRef -> destinationPageIndex(objectValue(destination.number), pageIndexes, depth + 1)
            is List<*> -> (destination.firstOrNull() as? PdfRef)?.let { pageIndexes[it.number] }
            is PdfDictionary -> destinationPageIndex(dereference(destination["D"]), pageIndexes, depth + 1)
            is PdfName -> {
                val destinations = dereference(catalog()["Dests"]) as? PdfDictionary
                destinationPageIndex(destinations?.get(destination.value), pageIndexes, depth + 1)
            }
            is PdfString -> destinationPageIndex(nameTreeDestination(destination.bytes), pageIndexes, depth + 1)
            else -> null
        }
    }

    private fun loadXrefChain(): PdfDictionary {
        var offset: Long? = readStartXref()
        var newest: PdfDictionary? = null
        val visited = HashSet<Long>()
        while (offset != null) {
            checkActive()
            if (!visited.add(offset) || visited.size > MAX_XREF_SECTIONS) {
                throw PdfFormatException("Cross-reference sections form a loop")
            }
            val section = readXrefSection(offset)
            if (newest == null) newest = section
            (section["XRefStm"] as? Number)?.let { readXrefSection(it.exactLong(0L..Long.MAX_VALUE)) }
            offset = (section["Prev"] as? Number)?.exactLong(0L..Long.MAX_VALUE)
        }
        return newest ?: throw PdfFormatException("No cross-reference section")
    }

    private fun readStartXref(): Long {
        val tailLength = minOf(source.size, START_XREF_SEARCH_BYTES).exactInt(0..START_XREF_SEARCH_BYTES.toInt())
        val tailStart = source.size - tailLength
        val tail = source.read(tailStart, tailLength)
        val keyword = "startxref".toByteArray(Charsets.ISO_8859_1)
        val index = tail.lastIndexOfBytes(keyword)
        if (index < 0) throw PdfFormatException("startxref is missing")
        lexer.position = tailStart + index + keyword.size
        return lexer.readLong()
    }

    private fun readXrefSection(offset: Long): PdfDictionary {
        lexer.position = offset
        return if (lexer.readWord() == "xref") {
            readClassicXrefSection()
        } else {
            readXrefStreamSection(offset)
        }
    }

    private fun readClassicXrefSection(): PdfDictionary {
        var entries = 0L
        while (true) {
            checkActive()
            lexer.skipWhitespace()
            if (lexer.peek() == 't'.code) break
            val start = lexer.readLong()
            val count = lexer.readLong()
            if (start < 0L || count < 0L || count > MAX_XREF_ENTRIES - entries || start > Int.MAX_VALUE - count) {
                throw PdfFormatException("Cross-reference section has too many entries")
            }
            entries += count
            for (index in 0L until count) {
                checkActive()
                val entryOffset = lexer.readLong()
                lexer.readLong()
                val type = lexer.readWord()
                val number = (start + index).exactInt(0..Int.MAX_VALUE)
                if (!xref.containsKey(number)) {
                    xref[number] = if (type == "n") PdfXrefEntry.Offset(entryOffset) else PdfXrefEntry.Free
                }
            }
        }
        lexer.expectWord("trailer")
        return lexer.parseValue() as? PdfDictionary ?: throw PdfFormatException("Trailer is not a dictionary")
    }

    private fun readXrefStreamSection(offset: Long): PdfDictionary {
        val stream = parseIndirectObject(offset, null).value as? PdfStreamObject
            ?: throw PdfFormatException("Cross-reference stream is missing")
        if ((stream.dictionary["Type"] as? PdfName)?.value != "XRef") {
            throw PdfFormatException("Object is not a cross-reference stream")
        }
        val widths = (stream.dictionary["W"] as? List<*>)?.map { value ->
            (value as? Number)?.exactInt(0..8) ?: throw PdfFormatException("Unsupported W widths")
        } ?: throw PdfFormatException("Cross-reference stream has no W")
        if (widths.size != 3) throw PdfFormatException("Unsupported W widths")
        val size = (stream.dictionary["Size"] as? Number)?.exactInt(0..Int.MAX_VALUE) ?: throw PdfFormatException("No Size")
        val index = (stream.dictionary["Index"] as? List<*>)?.map {
            (it as? Number)?.exactLong(0L..Long.MAX_VALUE) ?: throw PdfFormatException("Bad Index")
        } ?: listOf(0L, size.toLong())
        val rowLength = widths.sum()
        if (rowLength == 0) throw PdfFormatException("Cross-reference rows are empty")
        val ranges = index.chunked(2).map { range ->
            if (range.size != 2 || range[0] > Int.MAX_VALUE - range[1]) throw PdfFormatException("Bad Index array")
            range[0].exactInt(0..Int.MAX_VALUE) to range[1].exactInt(0..Int.MAX_VALUE)
        }
        val data = decodeStream(stream)
        val entryCount = ranges.sumOf { it.second.toLong() }
        if (entryCount > MAX_XREF_ENTRIES || entryCount > data.size / rowLength) {
            throw PdfFormatException("Cross-reference stream has too many entries")
        }
        var position = 0
        for ((first, count) in ranges) {
            for (entry in 0 until count) {
                checkActive()
                if (position + rowLength > data.size) throw PdfFormatException("Cross-reference stream is truncated")
                val type = if (widths[0] == 0) 1L else readField(data, position, widths[0])
                val second = readField(data, position + widths[0], widths[1])
                position += rowLength
                val number = first + entry
                if (xref.containsKey(number)) continue
                xref[number] = when (type) {
                    0L -> PdfXrefEntry.Free
                    1L -> PdfXrefEntry.Offset(second)
                    2L -> PdfXrefEntry.Compressed(second.exactInt(0..Int.MAX_VALUE))
                    else -> PdfXrefEntry.Free
                }
            }
        }
        return stream.dictionary
    }

    private fun readField(data: ByteArray, start: Int, width: Int): Long {
        var value = 0L
        for (i in 0 until width) value = (value shl 8) or (data[start + i].toLong() and 0xff)
        return value
    }

    private fun parseIndirectObject(offset: Long, expectedNumber: Int?): PdfIndirectObject {
        lexer.position = offset
        val number = lexer.readInteger()
        lexer.readInteger()
        if (expectedNumber != null && number != expectedNumber) throw PdfFormatException("Object number mismatch")
        lexer.expectWord("obj")
        val value = lexer.parseValue()
        lexer.skipWhitespace()
        val mark = lexer.position
        if (value is PdfDictionary && lexer.readWord() == "stream") {
            if (lexer.peek() == CARRIAGE_RETURN) lexer.position++
            if (lexer.peek() == LINE_FEED) lexer.position++
            val length = streamLength(value)
            if (length > MAX_STREAM_BYTES) throw PdfFormatException("Stream is too large")
            return PdfIndirectObject(number, PdfStreamObject(value, lexer.position, length))
        }
        lexer.position = mark
        return PdfIndirectObject(number, value)
    }

    private fun streamLength(dictionary: PdfDictionary): Long {
        val length = when (val raw = dictionary["Length"]) {
            is Number -> raw.exactLong()
            is PdfRef -> (objectValue(raw.number) as? Number)?.exactLong()
            else -> null
        } ?: throw PdfFormatException("Stream has no Length")
        if (length < 0L) throw PdfFormatException("Stream Length is negative")
        return length
    }

    private fun decodeStream(stream: PdfStreamObject): ByteArray {
        if (stream.length > MAX_STREAM_BYTES) throw PdfFormatException("Stream is too large")
        val raw = source.read(stream.dataOffset, stream.length.exactInt(0..MAX_STREAM_BYTES.toInt()))
        if (raw.size.toLong() != stream.length) throw PdfFormatException("Stream data is truncated")
        chargeDecoded(raw.size)
        val filters = when (val filter = dereference(stream.dictionary["Filter"])) {
            null -> emptyList()
            is PdfName -> listOf(filter)
            is List<*> -> filter.map { (dereference(it) as? PdfName) ?: throw PdfFormatException("Bad filter") }
            else -> throw PdfFormatException("Bad filter")
        }
        val parameters = when (val raw = dereference(stream.dictionary["DecodeParms"])) {
            is PdfDictionary -> listOf(raw)
            is List<*> -> raw.map { dereference(it) as? PdfDictionary }
            else -> emptyList()
        }
        var data = raw
        filters.forEachIndexed { index, filter ->
            data = when (filter.value) {
                "FlateDecode", "Fl" -> applyPredictor(inflate(data), parameters.getOrNull(index))
                else -> throw PdfFormatException("Unsupported stream filter")
            }
        }
        return data
    }

    private fun chargeDecoded(bytes: Int) {
        decodedBytesRemaining -= bytes
        if (decodedBytesRemaining < 0L) throw PdfFormatException("Stream data exceeds the reader budget")
    }

    private fun inflate(data: ByteArray): ByteArray {
        val inflater = Inflater()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(INFLATE_CHUNK_BYTES)
        try {
            inflater.setInput(data)
            while (!inflater.finished()) {
                checkActive()
                val written = inflater.inflate(buffer)
                if (written == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                if (out.size() + written > MAX_DECODED_BYTES) throw PdfFormatException("Decoded stream is too large")
                chargeDecoded(written)
                out.write(buffer, 0, written)
            }
        } catch (error: DataFormatException) {
            throw PdfFormatException("Corrupt Flate stream")
        } finally {
            inflater.end()
        }
        return out.toByteArray()
    }

    private fun applyPredictor(data: ByteArray, parameters: PdfDictionary?): ByteArray {
        val predictor = (parameters?.get("Predictor") as? Number)?.exactInt(1..15) ?: 1
        if (predictor == 1) return data
        if (predictor < 10) throw PdfFormatException("Unsupported TIFF predictor")
        val colors = (parameters?.get("Colors") as? Number)?.exactInt(1..32) ?: 1
        val bitsPerComponent = (parameters?.get("BitsPerComponent") as? Number)?.exactInt(1..16) ?: 8
        val columns = (parameters?.get("Columns") as? Number)?.exactInt(1..MAX_PREDICTOR_COLUMNS) ?: 1
        if (bitsPerComponent !in listOf(1, 2, 4, 8, 16)) throw PdfFormatException("Unsupported predictor parameters")
        val bytesPerPixel = maxOf(1, colors * bitsPerComponent / 8)
        val rowLength = (columns * colors * bitsPerComponent + 7) / 8
        if (rowLength > data.size || rowLength > MAX_DECODED_BYTES) {
            throw PdfFormatException("Predictor row is longer than the stream")
        }
        val rowCount = (data.size + rowLength) / (rowLength + 1)
        val decodedSize = data.size - rowCount
        if (decodedSize > MAX_DECODED_BYTES) throw PdfFormatException("Decoded stream is too large")
        val decoded = ByteArray(decodedSize)
        var rowStart = 0
        var position = 0
        while (position < data.size) {
            checkActive()
            val filterType = data[position].toInt() and 0xff
            position++
            val length = minOf(rowLength, data.size - position)
            val previousStart = rowStart - rowLength
            when {
                length == 0 -> break
                filterType == 0 || (filterType == 2 && previousStart < 0) ->
                    data.copyInto(decoded, rowStart, position, position + length)
                filterType == 2 -> {
                    for (i in 0 until length) {
                        decoded[rowStart + i] = (data[position + i] + decoded[previousStart + i]).toByte()
                    }
                }
                else -> for (i in 0 until length) {
                    val left = if (i >= bytesPerPixel) decoded[rowStart + i - bytesPerPixel].toInt() and 0xff else 0
                    val up = if (previousStart >= 0) decoded[previousStart + i].toInt() and 0xff else 0
                    val predicted = when (filterType) {
                        1 -> left
                        3 -> (left + up) / 2
                        4 -> {
                            val upLeft = if (previousStart >= 0 && i >= bytesPerPixel) {
                                decoded[previousStart + i - bytesPerPixel].toInt() and 0xff
                            } else 0
                            paeth(left, up, upLeft)
                        }
                        else -> throw PdfFormatException("Unknown PNG filter")
                    }
                    decoded[rowStart + i] = (data[position + i] + predicted).toByte()
                }
            }
            rowStart += length
            position += length
        }
        return decoded
    }

    private fun paeth(left: Int, up: Int, upLeft: Int): Int {
        val estimate = left + up - upLeft
        val distanceLeft = kotlin.math.abs(estimate - left)
        val distanceUp = kotlin.math.abs(estimate - up)
        val distanceUpLeft = kotlin.math.abs(estimate - upLeft)
        return when {
            distanceLeft <= distanceUp && distanceLeft <= distanceUpLeft -> left
            distanceUp <= distanceUpLeft -> up
            else -> upLeft
        }
    }

    private fun readCompressedObject(streamNumber: Int, number: Int): Any? {
        val data = objectStreamData(streamNumber)
        val offset = data.offsets[number] ?: return null
        val reader = data.lexer
        if (data.firstOffset > Long.MAX_VALUE - offset) throw PdfFormatException("Object stream offset is out of range")
        reader.position = data.firstOffset + offset
        return reader.parseValue()
    }

    private fun objectStreamData(streamNumber: Int): PdfObjectStreamData {
        objectStreams[streamNumber]?.let { return it }
        val stream = objectValue(streamNumber) as? PdfStreamObject
            ?: throw PdfFormatException("Object stream is missing")
        if ((stream.dictionary["Type"] as? PdfName)?.value != "ObjStm") {
            throw PdfFormatException("Object is not an object stream")
        }
        val count = (stream.dictionary["N"] as? Number)?.exactLong(0L..Long.MAX_VALUE)
            ?: throw PdfFormatException("Object stream has no N")
        val first = (stream.dictionary["First"] as? Number)?.exactLong(0L..Long.MAX_VALUE)
            ?: throw PdfFormatException("Object stream has no First")
        val bytes = PdfByteArraySource(decodeStream(stream))
        if (count > minOf(MAX_OBJECT_STREAM_ENTRIES.toLong(), bytes.size / MIN_OBJECT_STREAM_ENTRY_BYTES)) {
            throw PdfFormatException("Object stream has too many entries")
        }
        val header = PdfLexer(bytes)
        val offsets = HashMap<Int, Long>()
        for (i in 0 until count.exactInt(0..MAX_OBJECT_STREAM_ENTRIES)) {
            val number = header.readInteger()
            val offset = header.readLong()
            if (offset < 0L || offset > bytes.size) throw PdfFormatException("Object stream offset is out of range")
            offsets.putIfAbsent(number, offset)
        }
        val accountedSize = bytes.size + offsets.size * ESTIMATED_OFFSET_ENTRY_BYTES
        return PdfObjectStreamData(bytes, accountedSize, first, offsets).also { cacheObjectStream(streamNumber, it) }
    }

    private fun cacheObjectStream(streamNumber: Int, data: PdfObjectStreamData) {
        objectStreams.put(streamNumber, data)?.let { cachedObjectStreamBytes -= it.size }
        cachedObjectStreamBytes += data.size
        while (objectStreams.size > MAX_CACHED_OBJECT_STREAMS || cachedObjectStreamBytes > MAX_CACHED_OBJECT_STREAM_BYTES) {
            val eldest = objectStreams.entries.first()
            objectStreams.remove(eldest.key)
            cachedObjectStreamBytes -= eldest.value.size
        }
    }

    private fun collectPages(number: Int, depth: Int, pages: MutableMap<Int, Int>, seen: MutableSet<Int>) {
        checkActive()
        if (depth > MAX_PAGE_TREE_DEPTH || !seen.add(number)) throw PdfFormatException("Page tree is malformed")
        val node = objectValue(number) as? PdfDictionary ?: throw PdfFormatException("Page tree node is missing")
        val kids = dereference(node["Kids"]) as? List<*>
        if (kids == null) {
            if (pages.size >= MAX_PAGES) throw PdfFormatException("Document has too many pages")
            pages.putIfAbsent(number, pages.size)
            return
        }
        for (kid in kids) {
            val reference = kid as? PdfRef ?: throw PdfFormatException("Page tree kid is not a reference")
            collectPages(reference.number, depth + 1, pages, seen)
        }
    }

    private fun spend(units: Int): Boolean {
        if (workRemaining <= 0) return false
        workRemaining -= units
        return true
    }

    private fun nameTreeDestination(name: ByteArray): Any? {
        val key = ByteBuffer.wrap(name)
        if (nameTreeDestinations.containsKey(key)) return nameTreeDestinations[key]
        val names = dereference(catalog()["Names"]) as? PdfDictionary
        return NameTreeSearch(name).find(names?.get("Dests"), 0).also { nameTreeDestinations[key] = it }
    }

    private inner class NameTreeSearch(private val name: ByteArray) {
        private val visited = HashSet<Int>()

        fun find(reference: Any?, depth: Int): Any? {
            checkActive()
            if (depth > MAX_NAME_TREE_DEPTH || !spend(1)) return null
            if (reference is PdfRef && !visited.add(reference.number)) return null
            val node = dereference(reference) as? PdfDictionary ?: return null
            if (depth > 0 && outsideLimits(node)) return null
            val pairs = dereference(node["Names"]) as? List<*>
            if (pairs != null) {
                for (index in 0 until pairs.size - 1 step 2) {
                    checkActive()
                    if (!spend(1)) return null
                    val key = dereference(pairs[index]) as? PdfString ?: continue
                    if (key.bytes.contentEquals(name)) return dereference(pairs[index + 1])
                }
            }
            val kids = dereference(node["Kids"]) as? List<*> ?: return null
            for (kid in kids) {
                find(kid, depth + 1)?.let { return it }
            }
            return null
        }

        private fun outsideLimits(node: PdfDictionary): Boolean {
            val limits = dereference(node["Limits"]) as? List<*> ?: return false
            if (limits.size != 2) return false
            val first = dereference(limits[0]) as? PdfString ?: return false
            val last = dereference(limits[1]) as? PdfString ?: return false
            return compareNames(first.bytes, last.bytes) <= 0 &&
                (compareNames(name, first.bytes) < 0 || compareNames(name, last.bytes) > 0)
        }

        private fun compareNames(left: ByteArray, right: ByteArray): Int {
            for (index in 0 until minOf(left.size, right.size)) {
                val difference = (left[index].toInt() and 255) - (right[index].toInt() and 255)
                if (difference != 0) return difference
            }
            return left.size - right.size
        }
    }

    private fun ByteArray.lastIndexOfBytes(pattern: ByteArray): Int {
        for (start in size - pattern.size downTo 0) {
            if (pattern.indices.all { this[start + it] == pattern[it] }) return start
        }
        return -1
    }

    private companion object {
        const val START_XREF_SEARCH_BYTES = 4096L
        const val MAX_XREF_SECTIONS = 64
        const val MAX_RESOLVE_DEPTH = 32
        const val MAX_DESTINATION_DEPTH = 4
        const val MAX_PAGE_TREE_DEPTH = 32
        const val MAX_NAME_TREE_DEPTH = 32
        const val MAX_WORK_UNITS = 200_000
        const val MAX_XREF_ENTRIES = 1_000_000L
        const val MAX_OBJECT_STREAM_ENTRIES = 100_000
        const val MIN_OBJECT_STREAM_ENTRY_BYTES = 3L
        const val ESTIMATED_OFFSET_ENTRY_BYTES = 64L
        const val MAX_PAGES = 100_000
        const val MAX_CACHED_OBJECT_STREAMS = 8
        const val MAX_CACHED_OBJECT_STREAM_BYTES = 32L * 1024 * 1024
        const val MAX_STREAM_BYTES = 32L * 1024 * 1024
        const val MAX_DECODED_BYTES = 16 * 1024 * 1024
        const val MAX_TOTAL_DECODED_BYTES = 256L * 1024 * 1024
        const val MAX_PREDICTOR_COLUMNS = 1 shl 20
        const val INFLATE_CHUNK_BYTES = 16 * 1024
        const val LINE_FEED = 10
        const val CARRIAGE_RETURN = 13
    }
}
