package dev.paperreader.app.reader

import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    private fun classicPdf(outlineObjects: Map<Int, String>, catalogOverride: String? = null): ByteArray {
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
        text.append("trailer\n<< /Size $size /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
        return text.toString().toByteArray(Charsets.ISO_8859_1)
    }

    private fun compressedObjectStreamPdf(): ByteArray {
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
        val decoded = (header.toString() + body).toByteArray(Charsets.ISO_8859_1)
        val compressed = deflate(decoded)

        val out = ByteArrayOutputStream()
        out.write("%PDF-1.7\n".toByteArray(Charsets.ISO_8859_1))
        val objectStreamOffset = out.size()
        out.write(
            ("6 0 obj\n<< /Type /ObjStm /N ${members.size} /First ${header.length} " +
                "/Length ${compressed.size} /Filter /FlateDecode >>\nstream\n").toByteArray(Charsets.ISO_8859_1),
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
