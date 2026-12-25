package dev.paperreader.app.reader

import com.code_intelligence.jazzer.junit.FuzzTest
import com.code_intelligence.jazzer.mutation.annotation.WithLength
import kotlinx.coroutines.runBlocking

class PdfDocumentReaderFuzzTest {
    @FuzzTest
    fun fuzzDocumentStructure(input: @WithLength(max = 65_536) ByteArray) {
        val document = PdfDocumentReader(PdfByteArraySource(input)) {}
        typedFailures {
            document.open()
            document.collectPageIndexes(document.catalog())
        }
        repeat(64) { number -> typedFailures { document.objectValue(number) } }
    }

    @FuzzTest
    fun fuzzOutlineTraversal(input: @WithLength(max = 65_536) ByteArray) {
        runBlocking { readPdfOutline(PdfByteArraySource(input)) }
    }

    private inline fun typedFailures(read: () -> Unit) {
        try {
            read()
        } catch (_: PdfFormatException) {
        }
    }
}
