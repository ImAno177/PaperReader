package dev.paperreader.app.continuereading

import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.continueReadingCandidate
import dev.paperreader.app.ui.model.toPaperUi
import dev.paperreader.logic.domain.LibraryPaper
import kotlin.math.roundToInt

internal data class ContinueReadingSummary(
    val workId: String,
    val title: String,
    val progressPercent: Int,
)

internal fun List<LibraryPaper>.continueReadingPaper(): PaperUi? {
    if (size <= 1) return null
    return map { it.toPaperUi() }.continueReadingCandidate()
}

internal fun PaperUi.toContinueReadingSummary(): ContinueReadingSummary = ContinueReadingSummary(
    workId = id,
    title = title,
    progressPercent = (progress * 100f).roundToInt().coerceIn(0, 100),
)
