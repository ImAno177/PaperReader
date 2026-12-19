package dev.paperreader.app.reader

internal sealed interface ReaderReturnTarget {
    data class ScrollY(val value: Int) : ReaderReturnTarget
    data class Progression(val value: Double) : ReaderReturnTarget
}

internal class ReaderReturnPoint {
    private var scrollY: Int? = null
    var progression: Double? = null
        private set

    val active: Boolean get() = scrollY != null || progression != null

    fun beginJump(currentScrollY: Int, currentProgression: Double): Boolean {
        val hadOrigin = active
        if (!hadOrigin) remember(currentScrollY, currentProgression)
        return hadOrigin
    }

    fun finishJump(found: Boolean, hadOrigin: Boolean) {
        if (!found && !hadOrigin) clear()
    }

    fun rememberIfAbsent(currentScrollY: Int, currentProgression: Double) {
        if (progression == null) remember(currentScrollY, currentProgression)
    }

    fun restore(savedProgression: Double) {
        scrollY = null
        progression = savedProgression
    }

    fun forgetScrollOffset() {
        scrollY = null
    }

    fun take(): ReaderReturnTarget? {
        val target = scrollY?.let(ReaderReturnTarget::ScrollY)
            ?: progression?.let(ReaderReturnTarget::Progression)
        clear()
        return target
    }

    fun clear() {
        scrollY = null
        progression = null
    }

    private fun remember(currentScrollY: Int, currentProgression: Double) {
        scrollY = currentScrollY
        progression = currentProgression
    }
}
