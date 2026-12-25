package dev.paperreader.app.reader

import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PdfOutlineReaderTest {
    @Test
    fun nestedOutlineMapsDestinationsToPageIndexes() {
        val outline = read(classicPdf(outlineObjects = nestedOutlineObjects()))

        assertEquals(
            PdfOutline.Available(
                listOf(
                    PdfOutlineNode(
                        title = "Introduction",
                        pageIndex = 0,
                        children = listOf(PdfOutlineNode("Method detail", 1, emptyList())),
                    ),
                    PdfOutlineNode("Results", 2, emptyList()),
                ),
            ),
            outline,
        )
    }

    @Test
    fun namedDestinationsAndGoToActionsResolve() {
        val objects = nestedOutlineObjects() + mapOf(
            7 to "<< /Title (Introduction) /Parent 5 0 R /Next 8 0 R /First 9 0 R /Last 9 0 R " +
                "/A << /S /GoTo /D (chapter2) >> >>",
            11 to "<< /Names [(chapter2) [4 0 R /Fit]] >>",
        )
        val catalog = "<< /Type /Catalog /Pages 2 0 R /Outlines 5 0 R /Names << /Dests 11 0 R >> >>"
        val outline = read(classicPdf(outlineObjects = objects, catalogOverride = catalog))

        val available = outline as PdfOutline.Available
        assertEquals(1, available.nodes.first().pageIndex)
    }

    @Test
    fun documentWithoutOutlineIsAbsent() {
        val objects = mapOf(
            1 to "<< /Type /Catalog /Pages 2 0 R >>",
            2 to "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            3 to "<< /Type /Page /Parent 2 0 R >>",
        )

        assertEquals(PdfOutline.Absent, read(classicPdf(objects, catalogOverride = null)))
    }

    @Test
    fun unresolvableDestinationKeepsTheTitleWithoutAPage() {
        val objects = nestedOutlineObjects() + mapOf(
            8 to "<< /Title (Results) /Parent 5 0 R /Prev 7 0 R /Dest [99 0 R /Fit] >>",
        )

        val available = read(classicPdf(objects)) as PdfOutline.Available

        assertEquals(null, available.nodes.last().pageIndex)
        assertEquals("Results", available.nodes.last().title)
    }

    @Test
    fun cyclicSiblingChainTerminates() {
        val objects = nestedOutlineObjects() + mapOf(
            8 to "<< /Title (Results) /Parent 5 0 R /Prev 7 0 R /Next 8 0 R /Dest [6 0 R /Fit] >>",
        )

        val available = read(classicPdf(objects)) as PdfOutline.Available

        assertEquals(listOf("Introduction", "Results"), available.nodes.map { it.title })
    }

    @Test(timeout = 10_000)
    fun nameTreeCycleFinishesQuickly() {
        val objects = nestedOutlineObjects() + mapOf(
            7 to "<< /Title (Introduction) /Parent 5 0 R /Next 8 0 R /Dest (chapter2) >>",
            11 to "<< /Kids [11 0 R 11 0 R] >>",
        )
        val catalog = "<< /Type /Catalog /Pages 2 0 R /Outlines 5 0 R /Names << /Dests 11 0 R >> >>"

        val available = readWithin(classicPdf(objects, catalogOverride = catalog)) as PdfOutline.Available

        assertEquals(null, available.nodes.first().pageIndex)
    }

    @Test
    fun selfReferencingFirstChildTerminates() {
        val objects = nestedOutlineObjects() + mapOf(
            7 to "<< /Title (Introduction) /Parent 5 0 R /Next 8 0 R /First 7 0 R /Dest [3 0 R /Fit] >>",
        )

        val available = read(classicPdf(objects)) as PdfOutline.Available

        assertEquals(listOf("Introduction", "Results"), available.nodes.map { it.title })
        assertEquals(emptyList<PdfOutlineNode>(), available.nodes.first().children)
    }

    @Test
    fun selfReferencingPrevLoopInTrailerIsUnreadable() {
        assertEquals(PdfOutline.Unreadable, read(classicPdf(nestedOutlineObjects(), trailerPrevToSelf = true)))
    }

    @Test(timeout = 10_000)
    fun zeroWidthCrossReferenceStreamIsUnreadable() {
        assertEquals(PdfOutline.Unreadable, read(zeroWidthXrefPdf(2_000_000)))
    }

    @Test
    fun crossReferenceStreamWithTooManyEntriesIsUnreadable() {
        assertEquals(PdfOutline.Unreadable, read(xrefStreamPdf("[1 1 1]", size = 2_000_000, body = ByteArray(3))))
    }

    @Test
    fun pngPredictedObjectStreamIsRead() {
        val outline = read(compressedObjectStreamPdf(predictorColumns = 16))

        assertEquals(
            PdfOutline.Available(listOf(PdfOutlineNode("Compressed", 0, emptyList()))),
            outline,
        )
    }

    @Test
    fun predictorRowLongerThanDataIsUnreadable() {
        assertEquals(PdfOutline.Unreadable, read(compressedObjectStreamPdf(predictorColumns = 1 shl 20)))
    }

    @Test
    fun decodedObjectStreamOverSixteenMebibytesIsUnreadable() {
        assertEquals(PdfOutline.Unreadable, read(compressedObjectStreamPdf(padding = 17 * 1024 * 1024)))
    }

    @Test
    fun negativeObjectStreamOffsetIsUnreadable() {
        val pdf = compressedObjectStreamPdf(headerOverride = "1 0 2 0 3 0 4 0 5 -1 ", countOverride = 5)

        assertEquals(PdfOutline.Unreadable, read(pdf))
    }

    @Test
    fun objectStreamOffsetOverflowingFirstIsAFormatError() {
        val pdf = compressedObjectStreamPdf(
            headerOverride = "5 1 ",
            countOverride = 1,
            firstOverride = Long.MAX_VALUE.toString(),
        )
        val document = PdfDocumentReader(PdfByteArraySource(pdf)) {}
        document.open()
        try {
            document.objectValue(5)
            fail("An overflowing object offset must not read")
        } catch (expected: PdfFormatException) {
            assertTrue(expected.message.orEmpty().isNotEmpty())
        }
    }

    @Test
    fun oversizedObjectStreamHeaderIsUnreadableQuickly() {
        val header = (1..1_500_000).joinToString(separator = " ", postfix = " ") { "$it 0" }
        val pdf = compressedObjectStreamPdf(headerOverride = header, countOverride = 1_500_000)
        val started = System.nanoTime()

        val outcome = read(pdf)

        assertEquals(PdfOutline.Unreadable, outcome)
        assertTrue(System.nanoTime() - started < 10_000_000_000L)
    }

    @Test
    fun objectNumberAboveIntRangeIsRejected() {
        val objects = nestedOutlineObjects() + mapOf(
            10 to "<< /Type /Outlines /First 7 0 R /Last 8 0 R /Count 3 >>",
        )
        val catalog = "<< /Type /Catalog /Pages 2 0 R /Outlines 4294967306 0 R >>"

        assertEquals(PdfOutline.Unreadable, read(classicPdf(objects, catalogOverride = catalog)))
    }

    @Test
    fun classicXrefSubsectionAboveEntryCapIsUnreadable() {
        val text = "%PDF-1.7\nxref\n0 2000000\nstartxref\n9\n%%EOF\n"

        assertEquals(PdfOutline.Unreadable, read(text.toByteArray(Charsets.ISO_8859_1)))
    }

    @Test
    fun crossReferenceIndexSumOverflowIsUnreadable() {
        assertEquals(PdfOutline.Unreadable, read(indexOverflowPdf()))
    }

    @Test
    fun predictorParameterBeyondIntRangeIsUnreadable() {
        assertEquals(
            PdfOutline.Unreadable,
            read(compressedObjectStreamPdf(predictorColumns = 16, decodeParms = "/Predictor 4294967306 /Columns 16")),
        )
    }

    @Test
    fun colorsParameterBeyondIntRangeIsUnreadable() {
        assertEquals(
            PdfOutline.Unreadable,
            read(compressedObjectStreamPdf(predictorColumns = 16, decodeParms = "/Predictor 12 /Columns 16 /Colors 4294967297")),
        )
    }

    @Test
    fun thirtyDigitIntegerIsUnreadable() {
        val objects = nestedOutlineObjects() + mapOf(
            5 to "<< /Type /Outlines /First 7 0 R /Last 8 0 R /Count 123456789012345678901234567890 >>",
        )

        assertEquals(PdfOutline.Unreadable, read(classicPdf(objects)))
    }

    @Test
    fun sharedNameArrayAcrossManyNodesFinishesQuickly() {
        val pairs = (0 until 99_999).joinToString(" ") { "(k$it) $it" }
        val objects = nestedOutlineObjects() + mapOf(
            7 to "<< /Title (Introduction) /Parent 5 0 R /Next 8 0 R /Dest (missing) >>",
            11 to "<< /Kids [${(20..10_019).joinToString(" ") { "$it 0 R" }}] >>",
            12 to "[$pairs]",
        ) + (20..10_019).associateWith { "<< /Names 12 0 R >>" }
        val catalog = "<< /Type /Catalog /Pages 2 0 R /Outlines 5 0 R /Names << /Dests 11 0 R >> >>"

        val (outcome, millis) = timed(classicPdf(objects, catalogOverride = catalog))

        assertTrue(outcome is PdfOutline.Available || outcome == PdfOutline.Unreadable)
        assertTrue("took $millis ms", millis < 10_000)
    }

    @Test
    fun manyMissingNamedDestinationsFinishQuickly() {
        val pairs = (0 until 99_999).joinToString(" ") { "(k$it) $it" }
        val items = (0 until 5_000).associate { index ->
            val next = if (index < 4_999) " /Next ${8 + index} 0 R" else ""
            (7 + index) to "<< /Title (Item $index) /Parent 5 0 R$next /Dest (missing$index) >>"
        }
        val objects = mapOf(
            2 to "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            3 to "<< /Type /Page /Parent 2 0 R >>",
            5 to "<< /Type /Outlines /First 7 0 R /Last 5011 0 R /Count 5000 >>",
            6000 to "<< /Names [$pairs] >>",
        ) + items
        val catalog = "<< /Type /Catalog /Pages 2 0 R /Outlines 5 0 R /Names << /Dests 6000 0 R >> >>"

        val (outcome, millis) = timed(classicPdf(objects, catalogOverride = catalog))

        val available = outcome as PdfOutline.Available
        assertEquals(5_000, available.nodes.size)
        assertTrue("took $millis ms", millis < 10_000)
    }

    @Test
    fun namedDestinationInASecondKidResolves() {
        val objects = nestedOutlineObjects() + mapOf(
            7 to "<< /Title (Introduction) /Parent 5 0 R /Next 8 0 R /Dest (chapter2) >>",
            11 to "<< /Kids [12 0 R 13 0 R] >>",
            12 to "<< /Limits [(a) (b)] /Names [(a1) [3 0 R /Fit]] >>",
            13 to "<< /Names [(chapter2) [4 0 R /Fit]] >>",
        )
        val catalog = "<< /Type /Catalog /Pages 2 0 R /Outlines 5 0 R /Names << /Dests 11 0 R >> >>"

        val available = read(classicPdf(objects, catalogOverride = catalog)) as PdfOutline.Available

        assertEquals(1, available.nodes.first().pageIndex)
    }

    @Test
    fun negativeByteSourceOffsetIsRejected() {
        val source = PdfByteArraySource("abcdef".toByteArray(Charsets.ISO_8859_1))
        try {
            source.read(-1, 4)
            fail("A negative offset must not read")
        } catch (expected: PdfFormatException) {
            assertTrue(expected.message.orEmpty().isNotEmpty())
        }
    }

    @Test
    fun outOfMemoryWhileReadingIsUnreadable() {
        assertEquals(PdfOutline.Unreadable, read(throwingSource(OutOfMemoryError("test"))))
    }

    @Test
    fun stackOverflowWhileReadingIsUnreadable() {
        assertEquals(PdfOutline.Unreadable, read(throwingSource(StackOverflowError("test"))))
    }

    @Test
    fun outlineEntriesStopAtTheEntryCap() {
        val objects = mapOf(
            1 to "<< /Type /Catalog /Pages 2 0 R /Outlines 5 0 R >>",
            2 to "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            3 to "<< /Type /Page /Parent 2 0 R >>",
            5 to "<< /Type /Outlines /First 7 0 R /Last 7 0 R /Count 5001 >>",
        ) + (0 until 5001).associate { index ->
            val next = if (index < 5000) " /Next ${8 + index} 0 R" else ""
            (7 + index) to "<< /Title (Item $index) /Parent 5 0 R$next /Dest [3 0 R /Fit] >>"
        }

        val available = read(classicPdf(objects)) as PdfOutline.Available

        assertEquals(5_000, available.nodes.size)
    }

    @Test
    fun outlineDepthStopsAtTheDepthCap() {
        val objects = mapOf(
            1 to "<< /Type /Catalog /Pages 2 0 R /Outlines 5 0 R >>",
            2 to "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            3 to "<< /Type /Page /Parent 2 0 R >>",
            5 to "<< /Type /Outlines /First 10 0 R /Last 10 0 R /Count 20 >>",
        ) + (0 until 20).associate { level ->
            val child = if (level < 19) " /First ${11 + level} 0 R" else ""
            (10 + level) to "<< /Title (Level $level) /Parent 5 0 R$child /Dest [3 0 R /Fit] >>"
        }

        val rows = flattenPdfOutline((read(classicPdf(objects)) as PdfOutline.Available).nodes)

        assertEquals(16, rows.size)
        assertEquals(15, rows.last().depth)
        assertEquals("Level 15", rows.last().title)
    }

    @Test
    fun utf16TitlesAreDecoded() {
        val title = "<FEFF0045006E00670069006E00650065007200730020>"
        val objects = mapOf(
            1 to "<< /Type /Catalog /Pages 2 0 R /Outlines 5 0 R >>",
            2 to "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            3 to "<< /Type /Page /Parent 2 0 R >>",
            5 to "<< /Type /Outlines /First 7 0 R /Last 7 0 R /Count 1 >>",
            7 to "<< /Title $title /Parent 5 0 R /Dest [3 0 R /Fit] >>",
        )

        val available = read(classicPdf(objects)) as PdfOutline.Available

        assertEquals("Engineers", available.nodes.single().title)
    }

    @Test
    fun crossReferenceStreamWithCompressedObjectStreamIsRead() {
        val outline = read(compressedObjectStreamPdf())

        assertEquals(
            PdfOutline.Available(listOf(PdfOutlineNode("Compressed", 0, emptyList()))),
            outline,
        )
    }

    @Test
    fun objectStreamsThatThrashTheCacheStopAtTheDecodedBudget() {
        val (outcome, elapsedMillis) = timed(cacheThrashingPdf())

        assertEquals(PdfOutline.Unreadable, outcome)
        assertTrue("took $elapsedMillis ms", elapsedMillis < 10_000)
    }

    @Test
    fun rawObjectStreamBytesCountTowardTheBudget() {
        val (outcome, elapsedMillis) = timed(cacheThrashingPdf(streams = 9, items = 5000, decodedPadding = 0, rawTail = 2 * 1024 * 1024))

        assertEquals(PdfOutline.Unreadable, outcome)
        assertTrue("took $elapsedMillis ms", elapsedMillis < 10_000)
    }

    @Test
    fun missingNameAmongLargeObjectStreamKidsFinishesQuickly() {
        val pdf = nameTreeObjectStreamPdf(kids = 99_994)
        read(pdf)

        val (outcome, elapsedMillis) = timed(pdf)

        assertEquals(PdfOutline.Available(listOf(PdfOutlineNode("Missing", null, emptyList()))), outcome)
        assertTrue("took $elapsedMillis ms", elapsedMillis < 10_000)
    }

    @Test
    fun malformedBytesAreUnreadable() {
        assertEquals(PdfOutline.Unreadable, read("not a pdf at all".toByteArray(Charsets.ISO_8859_1)))
    }

    @Test
    fun truncatedCrossReferenceIsUnreadable() {
        val pdf = classicPdf(nestedOutlineObjects())
        val truncated = pdf.copyOf(pdf.size / 2)

        assertEquals(PdfOutline.Unreadable, read(truncated))
    }

    @Test
    fun flatteningKeepsDepthAndOrder() {
        val rows = flattenPdfOutline(
            listOf(
                PdfOutlineNode(
                    "A",
                    0,
                    listOf(
                        PdfOutlineNode("A.1", 1, listOf(PdfOutlineNode("A.1.a", 2, emptyList()))),
                        PdfOutlineNode("A.2", null, emptyList()),
                    ),
                ),
                PdfOutlineNode("B", 5, emptyList()),
            ),
        )

        assertEquals(
            listOf(
                PdfOutlineRow("A", 0, 0),
                PdfOutlineRow("A.1", 1, 1),
                PdfOutlineRow("A.1.a", 2, 2),
                PdfOutlineRow("A.2", null, 1),
                PdfOutlineRow("B", 5, 0),
            ),
            rows,
        )
    }

    @Test
    fun flatteningAnEmptyOutlineGivesNoRows() {
        assertTrue(flattenPdfOutline(emptyList()).isEmpty())
    }

    private fun read(bytes: ByteArray): PdfOutline = runBlocking {
        readPdfOutline(PdfByteArraySource(bytes))
    }

    private fun readWithin(bytes: ByteArray): PdfOutline = runBlocking {
        withTimeout(20_000) { readPdfOutline(PdfByteArraySource(bytes)) }
    }

    private fun timed(bytes: ByteArray): Pair<PdfOutline, Long> {
        val started = System.nanoTime()
        val outcome = readWithin(bytes)
        return outcome to (System.nanoTime() - started) / 1_000_000
    }

    private fun read(source: PdfByteSource): PdfOutline = runBlocking {
        readPdfOutline(source)
    }

    private fun throwingSource(error: Error): PdfByteSource = object : PdfByteSource {
        override val size: Long = 1024

        override fun read(offset: Long, length: Int): ByteArray = throw error
    }

    private fun zeroWidthXrefPdf(size: Int): ByteArray = xrefStreamPdf("[0 0 0]", size)

    private fun indexOverflowPdf(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("%PDF-1.7\n".toByteArray(Charsets.ISO_8859_1))
        val catalogOffset = out.size()
        out.write("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n".toByteArray(Charsets.ISO_8859_1))
        val pagesOffset = out.size()
        out.write("2 0 obj\n<< /Type /Pages /Kids [] /Count 0 >>\nendobj\n".toByteArray(Charsets.ISO_8859_1))
        val xrefOffset = out.size()
        val rows = ByteArrayOutputStream()
        for (offset in listOf(catalogOffset, pagesOffset)) {
            rows.write(1)
            rows.write(byteArrayOf((offset shr 24).toByte(), (offset shr 16).toByte(), (offset shr 8).toByte(), offset.toByte()))
            rows.write(0)
        }
        out.write(
            ("4 0 obj\n<< /Type /XRef /Size 5 /W [1 4 1] /Index [9223372032559808513 4294967298] " +
                "/Root 1 0 R /Length ${rows.size()} >>\nstream\n").toByteArray(Charsets.ISO_8859_1),
        )
        out.write(rows.toByteArray())
        out.write("\nendstream\nendobj\nstartxref\n$xrefOffset\n%%EOF\n".toByteArray(Charsets.ISO_8859_1))
        return out.toByteArray()
    }

    private fun xrefStreamPdf(widths: String, size: Int, body: ByteArray = ByteArray(0)): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("%PDF-1.7\n".toByteArray(Charsets.ISO_8859_1))
        val offset = out.size()
        out.write(
            ("3 0 obj\n<< /Type /XRef /Size $size /W $widths /Root 1 0 R /Length ${body.size} >>\nstream\n")
                .toByteArray(Charsets.ISO_8859_1),
        )
        out.write(body)
        out.write("\nendstream\nendobj\nstartxref\n$offset\n%%EOF\n".toByteArray(Charsets.ISO_8859_1))
        return out.toByteArray()
    }

    private fun pngEncode(data: ByteArray, columns: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var previous = ByteArray(columns)
        var start = 0
        var row = 0
        while (start < data.size) {
            val length = minOf(columns, data.size - start)
            val raw = data.copyOfRange(start, start + length)
            val filter = if (row % 2 == 0) 1 else 2
            out.write(filter)
            for (i in 0 until length) {
                val predicted = if (filter == 1) {
                    if (i > 0) raw[i - 1].toInt() and 0xff else 0
                } else {
                    previous[i].toInt() and 0xff
                }
                out.write((raw[i].toInt() and 0xff) - predicted and 0xff)
            }
            previous = raw.copyOf(columns)
            start += length
            row++
        }
        return out.toByteArray()
    }

    private fun nestedOutlineObjects(): Map<Int, String> = mapOf(
        1 to "<< /Type /Catalog /Pages 2 0 R /Outlines 5 0 R >>",
        2 to "<< /Type /Pages /Kids [3 0 R 4 0 R 6 0 R] /Count 3 >>",
        3 to "<< /Type /Page /Parent 2 0 R >>",
        4 to "<< /Type /Page /Parent 2 0 R >>",
        5 to "<< /Type /Outlines /First 7 0 R /Last 8 0 R /Count 3 >>",
        6 to "<< /Type /Page /Parent 2 0 R >>",
        7 to "<< /Title (Introduction) /Parent 5 0 R /Next 8 0 R /First 9 0 R /Last 9 0 R /Dest [3 0 R /XYZ 0 792 0] >>",
        8 to "<< /Title (Results) /Parent 5 0 R /Prev 7 0 R /Dest [6 0 R /Fit] >>",
        9 to "<< /Title (Method detail) /Parent 7 0 R /Dest [4 0 R /Fit] >>",
    )

    private fun classicPdf(
        outlineObjects: Map<Int, String>,
        catalogOverride: String? = null,
        trailerPrevToSelf: Boolean = false,
    ): ByteArray {
        val objects = outlineObjects.toMutableMap()
        catalogOverride?.let { objects[1] = it }
        val text = StringBuilder("%PDF-1.7\n")
        val offsets = HashMap<Int, Int>()
        for ((number, body) in objects.toSortedMap()) {
            offsets[number] = text.length
            text.append("$number 0 obj\n$body\nendobj\n")
        }
        val size = (objects.keys.maxOrNull() ?: 0) + 1
        val xrefOffset = text.length
        text.append("xref\n0 $size\n")
        text.append("0000000000 65535 f \n")
        for (number in 1 until size) {
            val offset = offsets[number]
            text.append(if (offset != null) "%010d 00000 n \n".format(offset) else "0000000000 65535 f \n")
        }
        val prev = if (trailerPrevToSelf) " /Prev $xrefOffset" else ""
        text.append("trailer\n<< /Size $size /Root 1 0 R$prev >>\nstartxref\n$xrefOffset\n%%EOF\n")
        return text.toString().toByteArray(Charsets.ISO_8859_1)
    }

    private fun compressedObjectStreamPdf(
        padding: Int = 0,
        predictorColumns: Int? = null,
        headerOverride: String? = null,
        countOverride: Int? = null,
        decodeParms: String? = null,
        firstOverride: String? = null,
    ): ByteArray {
        val members = listOf(
            1 to "<< /Type /Catalog /Pages 2 0 R /Outlines 4 0 R >>",
            2 to "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            3 to "<< /Type /Page /Parent 2 0 R >>",
            4 to "<< /Type /Outlines /First 5 0 R /Last 5 0 R /Count 1 >>",
            5 to "<< /Title (Compressed) /Parent 4 0 R /Dest [3 0 R /Fit] >>",
        )
        val header = StringBuilder()
        val body = StringBuilder()
        for ((number, text) in members) {
            header.append("$number ${body.length} ")
            body.append(text).append('\n')
        }
        val headerText = headerOverride ?: header.toString()
        val decoded = (headerText + body).toByteArray(Charsets.ISO_8859_1) + ByteArray(padding)
        val compressed = deflate(predictorColumns?.let { pngEncode(decoded, it) } ?: decoded)
        val parameters = (decodeParms ?: predictorColumns?.let { "/Predictor 12 /Columns $it" })
            ?.let { " /DecodeParms << $it >>" }
            .orEmpty()

        val out = ByteArrayOutputStream()
        out.write("%PDF-1.7\n".toByteArray(Charsets.ISO_8859_1))
        val objectStreamOffset = out.size()
        out.write(
            ("6 0 obj\n<< /Type /ObjStm /N ${countOverride ?: members.size} /First ${firstOverride ?: headerText.length} " +
                "/Length ${compressed.size} /Filter /FlateDecode$parameters >>\nstream\n").toByteArray(Charsets.ISO_8859_1),
        )
        out.write(compressed)
        out.write("\nendstream\nendobj\n".toByteArray(Charsets.ISO_8859_1))
        val xrefOffset = out.size()
        val rows = ByteArrayOutputStream()
        rows.write(byteArrayOf(0, 0, 0, 0, 0, 0xFF.toByte()))
        for (index in members.indices) rows.write(byteArrayOf(2, 0, 0, 0, 6, index.toByte()))
        rows.write(byteArrayOf(1, (objectStreamOffset shr 24).toByte(), (objectStreamOffset shr 16).toByte(), (objectStreamOffset shr 8).toByte(), objectStreamOffset.toByte(), 0))
        rows.write(byteArrayOf(1, (xrefOffset shr 24).toByte(), (xrefOffset shr 16).toByte(), (xrefOffset shr 8).toByte(), xrefOffset.toByte(), 0))
        val rowBytes = rows.toByteArray()
        out.write(
            ("7 0 obj\n<< /Type /XRef /Size 8 /W [1 4 1] /Root 1 0 R /Length ${rowBytes.size} >>\nstream\n")
                .toByteArray(Charsets.ISO_8859_1),
        )
        out.write(rowBytes)
        out.write("\nendstream\nendobj\nstartxref\n$xrefOffset\n%%EOF\n".toByteArray(Charsets.ISO_8859_1))
        return out.toByteArray()
    }

    private fun nameTreeObjectStreamPdf(kids: Int): ByteArray {
        val kidNumbers = (7 until 7 + kids).toList()
        val members = listOf(
            1 to "<< /Type /Catalog /Pages 2 0 R /Outlines 4 0 R /Names << /Dests 6 0 R >> >>",
            2 to "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            3 to "<< /Type /Page /Parent 2 0 R >>",
            4 to "<< /Type /Outlines /First 5 0 R /Last 5 0 R /Count 1 >>",
            5 to "<< /Title (Missing) /Parent 4 0 R /Dest (missing) >>",
            6 to "<< /Kids [${kidNumbers.joinToString(" ") { "$it 0 R" }}] >>",
        ) + kidNumbers.map { it to "<< >>" }
        val header = StringBuilder()
        val body = StringBuilder()
        for ((number, text) in members) {
            header.append("$number ${body.length} ")
            body.append(text).append('\n')
        }
        val compressed = deflate((header.toString() + body).toByteArray(Charsets.ISO_8859_1))
        val objectStream = members.size + 1
        val xrefNumber = members.size + 2
        fun int32(value: Int) = byteArrayOf((value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())

        val out = ByteArrayOutputStream()
        out.write("%PDF-1.7\n".toByteArray(Charsets.ISO_8859_1))
        val objectStreamOffset = out.size()
        out.write(
            ("$objectStream 0 obj\n<< /Type /ObjStm /N ${members.size} /First ${header.length} " +
                "/Length ${compressed.size} /Filter /FlateDecode >>\nstream\n").toByteArray(Charsets.ISO_8859_1),
        )
        out.write(compressed)
        out.write("\nendstream\nendobj\n".toByteArray(Charsets.ISO_8859_1))
        val xrefOffset = out.size()
        val rows = ByteArrayOutputStream()
        rows.write(ByteArray(7))
        for (index in members.indices) {
            rows.write(2)
            rows.write(int32(objectStream))
            rows.write(byteArrayOf((index shr 8).toByte(), index.toByte()))
        }
        rows.write(1)
        rows.write(int32(objectStreamOffset))
        rows.write(byteArrayOf(0, 0))
        rows.write(1)
        rows.write(int32(xrefOffset))
        rows.write(byteArrayOf(0, 0))
        val rowBytes = rows.toByteArray()
        out.write(
            ("$xrefNumber 0 obj\n<< /Type /XRef /Size ${xrefNumber + 1} /W [1 4 2] /Root 1 0 R /Length ${rowBytes.size} >>\nstream\n")
                .toByteArray(Charsets.ISO_8859_1),
        )
        out.write(rowBytes)
        out.write("\nendstream\nendobj\nstartxref\n$xrefOffset\n%%EOF\n".toByteArray(Charsets.ISO_8859_1))
        return out.toByteArray()
    }

    private fun cacheThrashingPdf(
        streams: Int = 3,
        items: Int = 600,
        decodedPadding: Int = 12 * 1024 * 1024,
        rawTail: Int = 0,
    ): ByteArray {
        val streamBase = 100 + items
        val xrefNumber = streamBase + streams
        val out = ByteArrayOutputStream()
        val offsets = HashMap<Int, Int>()
        fun write(text: String) = out.write(text.toByteArray(Charsets.ISO_8859_1))
        fun int32(value: Int) = byteArrayOf((value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())
        write("%PDF-1.7\n")
        listOf(
            1 to "<< /Type /Catalog /Pages 2 0 R /Outlines 4 0 R >>",
            2 to "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            3 to "<< /Type /Page /Parent 2 0 R >>",
            4 to "<< /Type /Outlines /First 100 0 R >>",
        ).forEach { (number, text) ->
            offsets[number] = out.size()
            write("$number 0 obj\n$text\nendobj\n")
        }
        for (stream in 0 until streams) {
            val header = StringBuilder()
            val body = StringBuilder()
            var count = 0
            for (item in stream until items step streams) {
                val next = if (item < items - 1) " /Next ${101 + item} 0 R" else ""
                header.append("${100 + item} ${body.length} ")
                body.append("<< /Title (I$item) /Dest [3 0 R /Fit]$next >>\n")
                count++
            }
            val decoded = (header.toString() + body).toByteArray(Charsets.ISO_8859_1) + ByteArray(decodedPadding)
            val compressed = deflate(decoded) + ByteArray(rawTail)
            offsets[streamBase + stream] = out.size()
            write(
                "${streamBase + stream} 0 obj\n<< /Type /ObjStm /N $count /First ${header.length} " +
                    "/Length ${compressed.size} /Filter /FlateDecode >>\nstream\n",
            )
            out.write(compressed)
            write("\nendstream\nendobj\n")
        }
        val xrefOffset = out.size()
        offsets[xrefNumber] = xrefOffset
        val rows = ByteArrayOutputStream()
        for (number in 0..xrefNumber) {
            val offset = offsets[number]
            val item = number - 100
            when {
                offset != null -> { rows.write(1); rows.write(int32(offset)); rows.write(byteArrayOf(0, 0)) }
                item in 0 until items -> {
                    val index = item / streams
                    rows.write(2); rows.write(int32(streamBase + item % streams)); rows.write(byteArrayOf((index shr 8).toByte(), index.toByte()))
                }
                else -> rows.write(ByteArray(7))
            }
        }
        val rowBytes = rows.toByteArray()
        write("$xrefNumber 0 obj\n<< /Type /XRef /Size ${xrefNumber + 1} /W [1 4 2] /Root 1 0 R /Length ${rowBytes.size} >>\nstream\n")
        out.write(rowBytes)
        write("\nendstream\nendobj\nstartxref\n$xrefOffset\n%%EOF\n")
        return out.toByteArray()
    }

    private fun deflate(bytes: ByteArray): ByteArray {
        val deflater = Deflater()
        deflater.setInput(bytes)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        while (!deflater.finished()) {
            out.write(buffer, 0, deflater.deflate(buffer))
        }
        deflater.end()
        return out.toByteArray()
    }
}
