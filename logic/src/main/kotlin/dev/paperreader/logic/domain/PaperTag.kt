package dev.paperreader.logic.domain

import java.text.Normalizer
import java.time.Instant
import java.util.Locale

@JvmInline
value class TagId(val value: Long) {
    init {
        require(value > 0) { "Tag ID must be positive" }
    }
}

data class PaperTag(
    val id: TagId,
    val name: String,
    val createdAt: Instant,
) {
    init {
        require(normalizeTagName(name) == name) { "Tag name must be normalized" }
    }
}

data class TagSummary(
    val tag: PaperTag,
    val paperCount: Int,
) {
    init {
        require(paperCount >= 0) { "Tag paper count cannot be negative" }
    }
}

fun normalizeTagName(value: String): String? {
    val trimmed = Normalizer.normalize(value, Normalizer.Form.NFC).trim()
    val codePoints = trimmed.codePointCount(0, trimmed.length)
    return trimmed.takeIf {
        codePoints in 1..MAX_TAG_NAME_LENGTH && trimmed.none(Char::isISOControl)
    }
}

fun tagNameKey(name: String): String =
    Normalizer.normalize(name, Normalizer.Form.NFC).lowercase(Locale.ROOT)

const val MAX_TAG_NAME_LENGTH = 64
const val MAX_TAGS_PER_PAPER = 50
