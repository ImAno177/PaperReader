package dev.paperreader.app.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadablePaperAnnotationControllerTest {
    @Test
    fun labelNormalizesWhitespaceCapsLengthAndPreviewsNotes() {
        val quote = "word\n\n" + "x".repeat(100)

        assertEquals("word " + "x".repeat(67), readableAnnotationLabel(quote, null))
        assertEquals("quoted", readableAnnotationLabel("quoted", "   "))
        assertEquals("quoted\nnote preview", readableAnnotationLabel("quoted", "note\npreview"))
    }

    @Test
    fun jumpIdAcceptsOnlyTheExactAnnotationIdFormat() {
        val id = "ann-" + "0123456789abcdef".repeat(4)

        assertEquals(id, readableAnnotationJumpId(id))
        assertEquals(null, readableAnnotationJumpId(null))
        assertEquals(null, readableAnnotationJumpId(""))
        assertEquals(null, readableAnnotationJumpId(id.uppercase()))
        assertEquals(null, readableAnnotationJumpId(id.dropLast(1)))
        assertEquals(null, readableAnnotationJumpId(id + "0"))
        assertEquals(null, readableAnnotationJumpId("ann-" + "g".repeat(64)))
        assertEquals(null, readableAnnotationJumpId("../" + id))
        assertEquals(null, readableAnnotationJumpId("prx-b00012"))
    }
}
