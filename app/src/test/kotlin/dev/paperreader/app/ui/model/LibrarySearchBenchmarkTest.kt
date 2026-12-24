package dev.paperreader.app.ui.model

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.ManifestationType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.ReadingStatus
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.util.Locale
import kotlin.random.Random
import org.junit.Assume.assumeTrue
import org.junit.Test

class LibrarySearchBenchmarkTest {
    @Test
    fun `library search benchmark`() {
        assumeTrue(System.getenv(ENABLE_VARIABLE) == "1")
        val output = File(checkNotNull(System.getenv(OUTPUT_VARIABLE)) { "$OUTPUT_VARIABLE is required" })
        val papers = syntheticPapers().sortedLibrary(LibrarySortOrder.RECENTLY_SAVED)
        val queries = benchmarkQueries()
        check(queries.size == QUERY_COUNT)

        val buildMs = DoubleArray(RUNS) { timeMs { LibraryResults(papers) } }
        val heapBefore = usedHeapBytes()
        val base = LibraryResults(papers)
        val heapAfter = usedHeapBytes()
        check(base.visible.size == PAPER_COUNT)
        val retainedMiB = (heapAfter - heapBefore) / 1048576.0
        repeat(WARMUP_PASSES) { queries.forEach { base.filter(it, LibraryStatusFilter.ALL, null).visible } }

        val timesMs = Array(QUERY_COUNT) { DoubleArray(RUNS) }
        val hashes = arrayOfNulls<String>(QUERY_COUNT)
        val counts = IntArray(QUERY_COUNT)
        for (run in 0 until RUNS) {
            queries.forEachIndexed { index, query ->
                val start = System.nanoTime()
                val result = base.filter(query, LibraryStatusFilter.ALL, null).visible
                timesMs[index][run] = (System.nanoTime() - start) / 1e6
                if (run == 0) {
                    counts[index] = result.size
                    hashes[index] = result.map { it.id }.sha256()
                } else {
                    check(result.size == counts[index])
                }
            }
        }

        val lines = mutableListOf(
            "fixture papers=$PAPER_COUNT highlights=$HIGHLIGHT_COUNT notes=$NOTE_COUNT warmup_passes=$WARMUP_PASSES runs=$RUNS",
            String.format(Locale.ROOT, "build median_ms=%.4f", buildMs.median()),
            String.format(Locale.ROOT, "index retained_mib=%.2f", retainedMiB),
        )
        queries.forEachIndexed { index, query ->
            lines += String.format(
                Locale.ROOT,
                "Q%02d count=%d median_ms=%.4f hash=%s query=%s",
                index,
                counts[index],
                timesMs[index].median(),
                hashes[index],
                query,
            )
        }
        val runMedians = DoubleArray(RUNS) { run -> DoubleArray(QUERY_COUNT) { timesMs[it][run] }.median() }
        val runP95s = DoubleArray(RUNS) { run -> DoubleArray(QUERY_COUNT) { timesMs[it][run] }.nearestRank(0.95) }
        lines += String.format(Locale.ROOT, "runs median_ms=%s", runMedians.joinToString { String.format(Locale.ROOT, "%.4f", it) })
        lines += String.format(Locale.ROOT, "runs p95_ms=%s", runP95s.joinToString { String.format(Locale.ROOT, "%.4f", it) })
        lines += String.format(
            Locale.ROOT,
            "summary median_ms=%.4f p95_ms=%.4f combined_hash=%s",
            runMedians.median(),
            runP95s.median(),
            hashes.joinToString("\n").sha256(),
        )
        output.writeText(lines.joinToString("\n", postfix = "\n"))
    }

    private fun syntheticPapers(): List<PaperUi> {
        val random = Random(SEED)
        val paperAnnotations = Array(PAPER_COUNT) { mutableListOf<String>() }
        val annotationCounts = IntArray(PAPER_COUNT)
        for (index in 0 until HIGHLIGHT_COUNT) {
            val paper = random.nextInt(PAPER_COUNT)
            annotationCounts[paper]++
            paperAnnotations[paper].add(sentence(random, 15 + random.nextInt(26)))
            if (index % (HIGHLIGHT_COUNT / NOTE_COUNT) == 0) {
                paperAnnotations[paper].add(sentence(random, 6 + random.nextInt(10)))
            }
        }
        return List(PAPER_COUNT) { i ->
            val year = 1995 + random.nextInt(32)
            val tagIds = (0 until random.nextInt(4)).map { TAG_NAMES.indices.random(random) }.distinct()
            val savedAt = Instant.ofEpochSecond(1_700_000_000L + i)
            PaperUi(
                id = "paper-$i",
                title = sentence(random, 4 + random.nextInt(7)).replaceFirstChar { it.uppercase() },
                authors = List(1 + random.nextInt(4)) { "${FIRST_NAMES.random(random)} ${LAST_NAMES.random(random)}" },
                savedAt = savedAt,
                updatedAt = savedAt,
                publishedDate = if (i % 10 < 7) LocalDate.of(year, 1 + i % 12, 1 + i % 28) else null,
                sources = listOf("arxiv"),
                primaryIdentifier = null,
                identifiers = listOf(
                    PaperIdentifier(IdentifierType.DOI, "10.1000/xyz.$i"),
                    PaperIdentifier(IdentifierType.ARXIV, "2401.${1000 + i}"),
                    PaperIdentifier(IdentifierType.PMID, "${100_000 + i}"),
                ),
                abstractText = sentence(random, 100 + random.nextInt(40)),
                progress = random.nextFloat(),
                status = ReadingStatus.entries[random.nextInt(ReadingStatus.entries.size)],
                subjects = List(random.nextInt(4)) { SUBJECTS.random(random) },
                manifestations = listOf(
                    ManifestationUi(
                        id = "manifestation-$i",
                        type = ManifestationType.PREPRINT,
                        source = "arxiv",
                        version = null,
                        publishedDate = null,
                        landingPageUrl = null,
                        pdfUrl = null,
                        license = null,
                        localCopy = null,
                    ),
                ),
                tags = tagIds.map { PaperTagUi(it + 1L, TAG_NAMES[it]) },
                annotationCount = annotationCounts[i],
                highlightTexts = paperAnnotations[i],
                publicationYear = year,
            )
        }
    }

    private fun sentence(random: Random, words: Int): String =
        List(words) { VOCABULARY.random(random) }.joinToString(" ")

    private fun benchmarkQueries(): List<String> = listOf(
        "zzqxvjw", "quantumhorse", "xylophonic", "zzzz qqqq", "nonexistent phrase", "xqzjvw",
        "the", "a", "learning", "model", "data", "neural", "of the", "e",
        "học sâu", "HỌC SÂU", "nghiên cứu", "ngôn ngữ", "Nguyễn", "dữ liệu", "thị giác", "mạng nơron",
        "tóm tắt", "Trần Thị",
        "Smith", "Zhang", "Kim", "Lê", "Bích An",
        "10.1000/", "arXiv", "PMID", "2024", "1999", "doi:10.1000/xyz.12",
        "neural network", "deep learning", "graph model", "transformer attention", "retrieval augmented",
        "language model", "vision transformer", "data set results", "propose method", "Nguyễn Văn",
        "gradient", "recall", "ablation", "baseline", "cảm ơn",
    )

    private fun usedHeapBytes(): Long {
        repeat(3) { System.gc() }
        val runtime = Runtime.getRuntime()
        return runtime.totalMemory() - runtime.freeMemory()
    }

    private fun timeMs(block: () -> Any): Double {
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

    private fun List<String>.sha256(): String = MessageDigest.getInstance("SHA-256")
        .digest(joinToString("\n").toByteArray(Charsets.UTF_8))
        .joinToString("") { String.format(Locale.ROOT, "%02x", it) }
        .take(HASH_LENGTH)

    private fun String.sha256(): String = MessageDigest.getInstance("SHA-256")
        .digest(toByteArray(Charsets.UTF_8))
        .joinToString("") { String.format(Locale.ROOT, "%02x", it) }
        .take(HASH_LENGTH)

    private companion object {
        const val ENABLE_VARIABLE = "PAPERREADER_LIBRARY_SEARCH_BENCH"
        const val OUTPUT_VARIABLE = "PAPERREADER_LIBRARY_SEARCH_BENCH_OUT"
        const val SEED = 20260101L
        const val PAPER_COUNT = 5_000
        const val HIGHLIGHT_COUNT = 20_000
        const val NOTE_COUNT = 5_000
        const val QUERY_COUNT = 50
        const val WARMUP_PASSES = 3
        const val RUNS = 5
        const val HASH_LENGTH = 16

        val VOCABULARY = listOf(
            "neural", "network", "learning", "deep", "model", "graph", "attention", "transformer", "retrieval",
            "language", "vision", "data", "the", "of", "and", "we", "propose", "results", "method", "training",
            "gradient", "recall", "ablation", "baseline", "dataset", "benchmark", "embedding", "inference",
            "convolutional", "reinforcement", "optimization", "classification", "segmentation", "robust",
            "học", "sâu", "nghiên", "cứu", "ngôn", "ngữ", "dữ", "liệu", "mạng", "nơron", "thị", "giác",
            "tóm", "tắt", "phương", "pháp", "cảm", "ơn", "kết", "quả", "hệ", "thống",
        )
        val FIRST_NAMES = listOf("An", "Bích", "Minh", "John", "Wei", "Anna", "Thu", "Daniel", "Hà", "Sofia")
        val LAST_NAMES = listOf("Nguyễn", "Trần", "Lê", "Smith", "Zhang", "Kim", "Phạm", "Müller", "Garcia", "Lee")
        val SUBJECTS = listOf("Machine Learning", "Computer Vision", "Natural Language Processing", "Robotics", "Statistics")
        val TAG_NAMES = listOf("ml", "nlp", "vision", "to-read", "survey", "benchmark", "vietnamese", "thesis")
    }
}
