package dev.paperreader.baselineprofile

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.TraceSectionMetric.Mode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UiPerformanceBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun coldStartup() = rule.measureRepeated(
        packageName = targetPackage,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        startupMode = StartupMode.COLD,
        iterations = ITERATIONS,
    ) {
        pressHome()
        startActivityAndWait()
    }

    @Test
    fun switchTabs() = measureFrames { visitTabs() }

    @Test
    fun scrollLibraryList() = measureFrames { scrollLibrary() }

    @Test
    fun openPaperDetail() = measureFrames { openFirstPaper() }

    private fun measureFrames(block: MacrobenchmarkScope.() -> Unit) = rule.measureRepeated(
        packageName = targetPackage,
        metrics = frameMetrics,
        compilationMode = CompilationMode.Partial(),
        startupMode = StartupMode.WARM,
        iterations = ITERATIONS,
        setupBlock = { openSeededLibrary() },
        measureBlock = block,
    )

    @OptIn(ExperimentalMetricApi::class)
    private val frameMetrics = listOf(
        FrameTimingMetric(),
        TraceSectionMetric("Choreographer#doFrame%", Mode.Sum),
        TraceSectionMetric("Recomposer%", Mode.Sum),
        TraceSectionMetric("%omposition%", Mode.Sum),
        TraceSectionMetric("traversal", Mode.Sum),
        TraceSectionMetric("animation", Mode.Sum),
        TraceSectionMetric("%measure%", Mode.Sum),
        TraceSectionMetric("DrawFrame%", Mode.Sum),
        TraceSectionMetric("GC%", Mode.Sum),
        TraceSectionMetric("Lock contention%", Mode.Sum),
    )

    private companion object {
        const val ITERATIONS = 8
    }
}
