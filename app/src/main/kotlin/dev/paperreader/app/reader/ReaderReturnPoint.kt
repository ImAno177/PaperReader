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
    private var scrollY: Int? = null
    private var documentEpoch = 0
    private var layoutEpoch = 0
    var progression: Double? = null
        private set

    val active: Boolean get() = scrollY != null || progression != null

    fun capture(currentScrollY: Int, currentProgression: Double) =
        ReaderJumpOrigin(currentScrollY, currentProgression, documentEpoch, layoutEpoch)

    fun jumpSucceeded(origin: ReaderJumpOrigin): Boolean {
        if (origin.documentEpoch != documentEpoch) return active
        if (!active) {
            scrollY = origin.scrollY.takeIf { origin.layoutEpoch == layoutEpoch }
            progression = origin.progression
        }
        return active
    }

    fun rememberIfAbsent(currentScrollY: Int, currentProgression: Double) {
        if (progression == null) {
            scrollY = currentScrollY
            progression = currentProgression
        }
    }

    fun restore(savedProgression: Double) {
        scrollY = null
        progression = savedProgression
    }

    fun forgetScrollOffset() {
        layoutEpoch += 1
        scrollY = null
    }

    fun take(): ReaderReturnTarget? {
        val target = scrollY?.let(ReaderReturnTarget::ScrollY)
            ?: progression?.let(ReaderReturnTarget::Progression)
        scrollY = null
        progression = null
        return target
    }

    fun clear() {
        documentEpoch += 1
        scrollY = null
        progression = null
    }
}
