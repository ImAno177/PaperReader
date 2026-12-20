package dev.paperreader.app.reader

internal sealed interface ReaderReturnTarget {
    data class ScrollY(val value: Int) : ReaderReturnTarget
    data class Progression(val value: Double) : ReaderReturnTarget
}

internal class ReaderJumpOrigin internal constructor(
    val scrollY: Int,
    val progression: Double,
    val documentEpoch: Int,
    val layoutEpoch: Int,
)

internal class ReaderReturnPoint {
    private class Entry(var scrollY: Int?, val progression: Double)

    private val entries = mutableListOf<Entry>()
    private var documentEpoch = 0
    private var layoutEpoch = 0

    val active: Boolean get() = entries.isNotEmpty()

    fun capture(currentScrollY: Int, currentProgression: Double) =
        ReaderJumpOrigin(currentScrollY, currentProgression, documentEpoch, layoutEpoch)

    fun jumpSucceeded(origin: ReaderJumpOrigin): Boolean {
        if (origin.documentEpoch != documentEpoch) return active
        entries += Entry(origin.scrollY.takeIf { origin.layoutEpoch == layoutEpoch }, origin.progression)
        if (entries.size > MAX_DEPTH) entries.removeAt(0)
        return true
    }

    fun rememberIfAbsent(currentScrollY: Int, currentProgression: Double) {
        if (!active) entries += Entry(currentScrollY, currentProgression)
    }

    fun restore(savedProgressions: DoubleArray) {
        entries.clear()
        savedProgressions.takeLast(MAX_DEPTH).forEach { entries += Entry(scrollY = null, progression = it) }
    }

    fun progressions(): DoubleArray = entries.map { it.progression }.toDoubleArray()

    fun forgetScrollOffset() {
        layoutEpoch += 1
        entries.forEach { it.scrollY = null }
    }

    fun take(): ReaderReturnTarget? {
        val entry = entries.removeLastOrNull() ?: return null
        return entry.scrollY?.let(ReaderReturnTarget::ScrollY)
            ?: ReaderReturnTarget.Progression(entry.progression)
    }

    fun clear() {
        documentEpoch += 1
        entries.clear()
    }

    private companion object {
        const val MAX_DEPTH = 20
    }
}
