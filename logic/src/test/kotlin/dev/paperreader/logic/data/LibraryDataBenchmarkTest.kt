package dev.paperreader.logic.data

import java.io.File
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LibraryDataBenchmarkTest {
    @Test
    fun `library data benchmark`() {
        assumeTrue(System.getenv(ENABLE_VARIABLE) == "1")
        val output = File(checkNotNull(System.getenv(OUTPUT_VARIABLE)) { "$OUTPUT_VARIABLE is required" })
        val database = openSeededLibraryDatabase()
        try {
            val dao = database.libraryDao()
            val measures = linkedMapOf<String, () -> Int>(
                "library" to { runBlocking { dao.observeLibrary().first().size } },
                "annotation_rows" to { runBlocking { dao.observeLibraryAnnotations().first().size } },
                "highlight_texts" to { runBlocking { dao.observeLibraryHighlightTexts().first().size } },
            )
            val rowCounts = measures.mapValues { (_, measure) -> measure() }
            check(rowCounts.getValue("library") == LIBRARY_QUERY_PAPERS)
            repeat(WARMUP_RUNS) { measures.values.forEach { it() } }
            val times = measures.keys.associateWith { DoubleArray(RUNS) }
            for (run in 0 until RUNS) {
                for ((name, measure) in measures) {
                    times.getValue(name)[run] = timeMs { check(measure() == rowCounts.getValue(name)) }
                }
            }
            val lines = mutableListOf(
                "fixture papers=$LIBRARY_QUERY_PAPERS annotations=$LIBRARY_QUERY_ANNOTATIONS seed=$LIBRARY_QUERY_SEED " +
                    "warmup_runs=$WARMUP_RUNS runs=$RUNS",
            )
            for ((name, values) in times) {
                lines += String.format(
                    Locale.ROOT,
                    "%s rows=%d median_ms=%.3f p90_ms=%.3f",
                    name,
                    rowCounts.getValue(name),
                    values.median(),
                    values.nearestRank(0.9),
                )
                lines += "${name}_runs_ms=" + values.joinToString { String.format(Locale.ROOT, "%.3f", it) }
            }
            output.writeText(lines.joinToString("\n", postfix = "\n"))
        } finally {
            database.close()
        }
    }

    private fun timeMs(block: () -> Unit): Double {
        val start = System.nanoTime()
        block()
        return (System.nanoTime() - start) / 1e6
    }

    private fun DoubleArray.median(): Double {
        val sorted = sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2.0
    }

    private fun DoubleArray.nearestRank(fraction: Double): Double {
        val sorted = sorted()
        return sorted[kotlin.math.ceil(fraction * sorted.size).toInt() - 1]
    }

    private companion object {
        const val ENABLE_VARIABLE = "PAPERREADER_LIBRARY_DATA_BENCH"
        const val OUTPUT_VARIABLE = "PAPERREADER_LIBRARY_DATA_BENCH_OUT"
        const val WARMUP_RUNS = 3
        const val RUNS = 15
    }
}
