package dev.paperreader.logic.interop

import com.code_intelligence.jazzer.junit.FuzzTest
import com.code_intelligence.jazzer.mutation.annotation.WithLength

class RisCodecFuzzTest {
    @FuzzTest
    fun fuzzRisParse(input: @WithLength(max = 65_536) ByteArray) {
        BibliographyCodec.parse(BibliographyFormat.RIS, input)
    }
}
