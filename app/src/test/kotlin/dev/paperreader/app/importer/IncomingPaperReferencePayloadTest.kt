package dev.paperreader.app.importer

import org.junit.Assert.assertEquals
import org.junit.Test

class IncomingPaperReferencePayloadTest {
    @Test
    fun exactArxivLinkRoutesAndOtherHttpsLinksAreInvalid() {
        val valid = incomingPaperReferencePayload("https://arxiv.org/abs/1706.03762v7") as IncomingPaperReferencePayload.Valid
        assertEquals("1706.03762v7", valid.reference.query)
        listOf("https://arxiv.org/abs/", "https://example.com/abs/1706.03762", "https://arxiv.org/search/?q=x")
            .forEach { assertEquals(it, IncomingPaperReferencePayload.Invalid, incomingPaperReferencePayload(it)) }
    }
}
