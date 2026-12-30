package dev.paperreader.logic.domain

import java.time.Instant

data class PaperNote(
    val workId: WorkId,
    val text: String,
    val updatedAt: Instant,
) {
    init {
        require(text.isNotEmpty() && text.trim() == text) { "Paper note must be trimmed and non-empty" }
        require(paperNoteLength(text) <= MAX_PAPER_NOTE_LENGTH) { "Paper note is too long" }
    }
}

fun normalizePaperNote(value: String): String? = value.trim().takeIf(String::isNotEmpty)

fun paperNoteLength(value: String): Int = value.codePointCount(0, value.length)

const val MAX_PAPER_NOTE_LENGTH = 20_000
