package dev.paperreader.app.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResearchFieldTest {
    @Test
    fun `maps arXiv categories and subject names to one field`() {
        assertEquals(ResearchField.LANGUAGE, researchFieldOf(listOf("cs.CL", "cs.LG")))
        assertEquals(ResearchField.LEARNING, researchFieldOf(listOf("stat.ML")))
        assertEquals(ResearchField.STATISTICS, researchFieldOf(listOf("stat.ME")))
        assertEquals(ResearchField.COMPUTING, researchFieldOf(listOf("cs.DS")))
        assertEquals(ResearchField.PHYSICS, researchFieldOf(listOf("hep-th")))
        assertEquals(ResearchField.PHYSICS, researchFieldOf(listOf("quant-ph")))
        assertEquals(ResearchField.LIFE_SCIENCES, researchFieldOf(listOf("Medicine")))
        assertEquals(ResearchField.VISION, researchFieldOf(listOf("unknown", " cs.CV ")))
    }

    @Test
    fun `leaves papers without a known subject uncoloured`() {
        assertNull(researchFieldOf(emptyList()))
        assertNull(researchFieldOf(listOf("", "Underwater basket weaving")))
    }
}
