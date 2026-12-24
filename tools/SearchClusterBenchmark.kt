import com.sun.management.ThreadMXBean
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.provider.RemotePaper
import dev.paperreader.logic.usecase.SearchResultClusterer
import java.lang.management.ManagementFactory
import java.util.Locale

fun main() {
    for (size in listOf(20, 50)) {
        val pages = listOf("arxiv", "semanticscholar", "europepmc").flatMapIndexed { page, source ->
            List(size) { i ->
                val id = i + page * (size * 3 / 4)
                val doi = PaperIdentifier(IdentifierType.DOI, "10.1234/paper.$id")
                RemotePaper(source, "$i", "Paper $id", identifiers = setOf(doi))
            }
        }
        measure("Three pages of $size", pages)
    }
    for (size in listOf(30, 300, 1_500)) {
        val ids = List(size) { PaperIdentifier(IdentifierType.PMID, "${100000 + it}") }
        val records = ids.mapIndexed { i, id ->
            RemotePaper("source", "$i", "Paper $i", identifiers = setOf(id))
        }
        val links = (ids.lastIndex downTo 1).map { i ->
            RemotePaper("link", "$i", "Link $i", identifiers = setOf(ids[i], ids[i - 1]))
        }
        measure("Reverse merges of $size groups", records + links)
    }
}

private fun measure(label: String, input: List<RemotePaper>) {
    val expected = SearchResultClusterer.cluster(input)
    check(expected.sumOf { it.records.size } == input.size)
    val order = expected.map { group -> group.records.map { it.providerId to it.providerRecordId } }
    val memory = ManagementFactory.getThreadMXBean() as ThreadMXBean
    check(memory.isThreadAllocatedMemoryEnabled)
    val start = System.nanoTime()
    do {
        check(SearchResultClusterer.cluster(input) == expected)
    } while (System.nanoTime() - start < 2_000_000_000L)

    val times = LongArray(11)
    val allocations = LongArray(times.size)
    for (i in times.indices) {
        var elapsed = 0L
        var bytes = 0L
        var count = 0
        do {
            val allocated = memory.currentThreadAllocatedBytes
            val before = System.nanoTime()
            val actual = SearchResultClusterer.cluster(input)
            elapsed += System.nanoTime() - before
            bytes += memory.currentThreadAllocatedBytes - allocated
            count++
            check(actual == expected)
        } while (elapsed < 5_000_000L)
        times[i] = elapsed / count
        allocations[i] = bytes / count
    }
    val ms = times.sorted()[times.size / 2] / 1e6
    val bytes = allocations.sorted()[allocations.size / 2]
    println(String.format(Locale.ROOT, "%s: %.5f ms, %d B, order %08x", label, ms, bytes, order.hashCode()))
}
