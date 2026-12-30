package dev.paperreader.logic.domain

data class ReadLaterEntry(
    val workId: WorkId,
    val position: Int,
) {
    init {
        require(position >= 0) { "Read later position cannot be negative" }
    }
}
