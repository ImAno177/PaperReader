package dev.paperreader.app.reader

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.CancellationException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

internal data class PdfOutlineNode(
    val title: String,
    val pageIndex: Int?,
    val children: List<PdfOutlineNode>,
)

internal data class PdfOutlineRow(
    val title: String,
    val pageIndex: Int?,
    val depth: Int,
)

internal sealed interface PdfOutline {
    data class Available(val nodes: List<PdfOutlineNode>) : PdfOutline
    data object Absent : PdfOutline
    data object Unreadable : PdfOutline
}

internal fun flattenPdfOutline(nodes: List<PdfOutlineNode>): List<PdfOutlineRow> {
    val rows = ArrayList<PdfOutlineRow>()
    fun visit(level: List<PdfOutlineNode>, depth: Int) {
        for (node in level) {
            rows += PdfOutlineRow(node.title, node.pageIndex, depth)
            visit(node.children, depth + 1)
        }
    }
    visit(nodes, 0)
    return rows
}

internal suspend fun readPdfOutline(source: PdfByteSource): PdfOutline {
    val context = coroutineContext
    return try {
        val document = PdfDocumentReader(source) {
            if (!context.isActive) throw CancellationException("Outline reading was cancelled")
        }
        document.open()
        val catalog = document.catalog()
        val pageIndexes = document.collectPageIndexes(catalog)
        val nodes = PdfOutlineTraversal(document, pageIndexes).topLevelNodes(catalog)
        if (nodes.isEmpty()) PdfOutline.Absent else PdfOutline.Available(nodes)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        PdfOutline.Unreadable
    } catch (_: OutOfMemoryError) {
        PdfOutline.Unreadable
    } catch (_: StackOverflowError) {
        PdfOutline.Unreadable
    }
}

internal suspend fun loadPdfOutline(context: Context, uri: Uri): PdfOutline = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openFileDescriptor(uri, "r")?.let { descriptor ->
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                readPdfOutline(PdfFileChannelSource(input.channel))
            }
        } ?: PdfOutline.Unreadable
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        PdfOutline.Unreadable
    } catch (_: OutOfMemoryError) {
        PdfOutline.Unreadable
    } catch (_: StackOverflowError) {
        PdfOutline.Unreadable
    }
}

private class PdfOutlineTraversal(
    private val document: PdfDocumentReader,
    private val pageIndexes: Map<Int, Int>,
) {
    private var entryCount = 0

    fun topLevelNodes(catalog: PdfDictionary): List<PdfOutlineNode> {
        val outlines = document.dereference(catalog["Outlines"]) as? PdfDictionary ?: return emptyList()
        val first = outlines["First"] as? PdfRef ?: return emptyList()
        return siblings(first, depth = 0, seen = HashSet())
    }

    private fun siblings(first: PdfRef, depth: Int, seen: MutableSet<Int>): List<PdfOutlineNode> {
        val nodes = ArrayList<PdfOutlineNode>()
        var reference: PdfRef? = first
        while (reference != null && seen.add(reference.number)) {
            if (++entryCount > MAX_OUTLINE_ENTRIES) break
            val item = document.objectValue(reference.number) as? PdfDictionary ?: break
            val children = (item["First"] as? PdfRef)
                ?.takeIf { depth + 1 < MAX_OUTLINE_DEPTH }
                ?.let { siblings(it, depth + 1, seen) }
                .orEmpty()
            nodes += PdfOutlineNode(
                title = titleOf(item),
                pageIndex = pageOf(item),
                children = children,
            )
            reference = item["Next"] as? PdfRef
        }
        return nodes
    }

    private fun titleOf(item: PdfDictionary): String =
        (document.dereference(item["Title"]) as? PdfString)
            ?.let { decodePdfTitle(it.bytes) }
            .orEmpty()
            .trim()
            .take(MAX_TITLE_LENGTH)

    private fun pageOf(item: PdfDictionary): Int? {
        val destination = item["Dest"] ?: goToDestination(item)
        return document.destinationPageIndex(destination, pageIndexes)
    }

    private fun goToDestination(item: PdfDictionary): Any? {
        val action = document.dereference(item["A"]) as? PdfDictionary ?: return null
        if ((document.dereference(action["S"]) as? PdfName)?.value != "GoTo") return null
        return action["D"]
    }

    private companion object {
        const val MAX_OUTLINE_ENTRIES = 5_000
        const val MAX_OUTLINE_DEPTH = 16
        const val MAX_TITLE_LENGTH = 300
    }
}

internal class PdfFileChannelSource(private val channel: FileChannel) : PdfByteSource {
    override val size: Long = channel.size()

    override fun read(offset: Long, length: Int): ByteArray {
        val buffer = ByteBuffer.allocate(length)
        var position = offset
        while (buffer.hasRemaining()) {
            val count = channel.read(buffer, position)
            if (count < 0) break
            position += count
        }
        return buffer.array().copyOf(buffer.position())
    }
}
