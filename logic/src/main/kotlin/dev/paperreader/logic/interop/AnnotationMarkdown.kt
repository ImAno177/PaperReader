package dev.paperreader.logic.interop

import dev.paperreader.logic.domain.Annotation
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.identity.IdentifierNormalizer
import dev.paperreader.logic.domain.MAX_ANNOTATION_CONTEXT_LENGTH
import dev.paperreader.logic.domain.MAX_ANNOTATION_NOTE_LENGTH
import dev.paperreader.logic.domain.MAX_ANNOTATION_QUOTE_LENGTH

data class AnnotatedPaperSnapshot(
    val workId: WorkId,
    val title: String,
    val identifiers: Set<PaperIdentifier>,
    val annotations: List<Annotation>,
    val paperNote: String? = null,
) {
    init {
        require(title.isNotBlank() && title.length <= MAX_FIELD_CHARACTERS)
        require(paperNote == null || paperNote.length <= MAX_FIELD_CHARACTERS)
        require(identifiers.all { it.type != IdentifierType.PROVIDER })
        require(identifiers.all { it.value.length <= MAX_FIELD_CHARACTERS })
        require(identifiers.all { IdentifierNormalizer.canonical(it) == it })
        require(annotations.all { it.workId == workId })
        require(annotations.all {
            it.blockId.length <= 160 &&
                it.quotePrefix.length <= MAX_ANNOTATION_CONTEXT_LENGTH &&
                it.quoteExact.length <= MAX_ANNOTATION_QUOTE_LENGTH &&
                it.quoteSuffix.length <= MAX_ANNOTATION_CONTEXT_LENGTH &&
                (it.note == null || it.note.length <= MAX_ANNOTATION_NOTE_LENGTH)
        })
    }
}

object AnnotationMarkdownRenderer {
    private val identifierOrder = compareBy<PaperIdentifier> { it.type.name }.thenBy { it.value }
    private val annotationOrder = compareBy<Annotation> { it.documentSha256 }
        .thenComparator { a, b -> (a.pageIndex ?: Int.MAX_VALUE).compareTo(b.pageIndex ?: Int.MAX_VALUE) }
        .thenBy { it.blockId }
        .thenComparator { a, b -> a.startOffset.compareTo(b.startOffset) }
        .thenComparator { a, b -> a.endOffset.compareTo(b.endOffset) }

    fun render(papers: List<AnnotatedPaperSnapshot>): String {
        require(papers.size <= MAX_RECORDS) { "Too many papers to export" }
        val annotationCount = papers.sumOf { it.annotations.size.toLong() }
        require(annotationCount <= MAX_MARKDOWN_ANNOTATIONS) { "Too many annotations to export" }
        return BoundedMarkdownBuilder(estimatedLength(papers)).apply {
            papers.forEachIndexed { paperIndex, paper ->
                if (paperIndex > 0) append("\n---\n\n")
                append("# Paper\n\n")
                appendBlock(paper.title)
                append("\n\n")
                if (paper.identifiers.isNotEmpty()) {
                    append("Identifiers\n\n")
                    paper.identifiers.sortedIfNeeded(identifierOrder).forEach {
                        append("- ").append(it.type.name).append(": ").appendInlineCode(it.value).append('\n')
                    }
                    append('\n')
                }
                paper.paperNote?.let { note ->
                    append("## Paper note\n\n")
                    appendBlock(note)
                    append("\n\n")
                }
                val annotations = paper.annotations.sortedIfNeeded(annotationOrder)
                if (annotations.isNotEmpty()) append("## Notes and highlights\n")
                annotations.forEach { annotation ->
                    append("\n### ")
                    append(if (annotation.note.isNullOrBlank()) "Highlight" else "Note")
                    append("\n\n")
                    append("Quote\n\n")
                    val quoteTicks = longestBacktickRun(annotation.quoteExact)
                    appendBlock(annotation.quoteExact, quoteTicks)
                    append("\n\n")
                    annotation.note?.takeIf(String::isNotBlank)?.let { note ->
                        append("Note text\n\n")
                        appendBlock(note)
                        append("\n\n")
                    }
                    append("Document SHA-256: `").append(annotation.documentSha256).append("`  \n")
                    append("Anchor: ").appendInlineCode(annotation.blockId)
                    append(" offsets `").append(annotation.startOffset).append("..").append(annotation.endOffset).append("`  \n")
                    append("Page: `")
                    if (annotation.pageIndex == null) append("unknown") else append(annotation.pageIndex + 1)
                    append("`  \n")
                    append("Quote context\n\n")
                    appendQuoteContext(annotation, quoteTicks)
                    append("\n")
                }
            }
            if (papers.isEmpty()) append("# Notes and highlights\n\nNo annotated or noted papers.")
        }.toString()
    }

    private fun <T> Collection<T>.sortedIfNeeded(order: Comparator<T>): Collection<T> =
        if (size < 2) this else sortedWith(order)

    private fun estimatedLength(papers: List<AnnotatedPaperSnapshot>): Int {
        val length = papers.sumOf { paper ->
            ESTIMATED_PAPER_HEADER_CHARS + paper.title.length + paper.annotations.sumOf { annotation ->
                ESTIMATED_ANNOTATION_METADATA_CHARS + annotation.quoteExact.length * 2L +
                    annotation.quotePrefix.length + annotation.quoteSuffix.length + (annotation.note?.length ?: 0)
            } + (paper.paperNote?.length ?: 0)
        }
        return length.coerceAtMost(MAX_MARKDOWN_CHARACTERS.toLong()).toInt()
    }

    private class BoundedMarkdownBuilder(capacity: Int) {
        private val value = StringBuilder(capacity)

        fun append(text: String): BoundedMarkdownBuilder {
            require(text.length <= MAX_MARKDOWN_CHARACTERS - value.length) { "Markdown export exceeds the size limit" }
            value.append(text)
            return this
        }

        fun append(number: Int): BoundedMarkdownBuilder {
            if (MAX_MARKDOWN_CHARACTERS - value.length < MAX_INT_CHARS) return append(number.toString())
            value.append(number)
            return this
        }

        fun append(char: Char): BoundedMarkdownBuilder {
            require(value.length < MAX_MARKDOWN_CHARACTERS) { "Markdown export exceeds the size limit" }
            value.append(char)
            return this
        }

        fun appendBlock(text: String, backticks: Int = longestBacktickRun(text)) {
            appendFencedBlock(text.length, backticks) { append(text) }
        }

        fun appendQuoteContext(annotation: Annotation, quoteTicks: Int) {
            val prefix = annotation.quotePrefix
            val suffix = annotation.quoteSuffix
            val backticks = maxOf(longestBacktickRun(prefix), quoteTicks, longestBacktickRun(suffix))
            val length = prefix.length + annotation.quoteExact.length + suffix.length + 2
            appendFencedBlock(length, backticks) {
                append(prefix).append('⟦').append(annotation.quoteExact).append('⟧').append(suffix)
            }
        }

        private inline fun appendFencedBlock(length: Int, backticks: Int, content: () -> Unit) {
            require(length <= MAX_FIELD_CHARACTERS) { "Annotation text exceeds the size limit" }
            val fence = if (backticks < 3) "```" else "`".repeat(backticks + 1)
            append(fence).append("text\n")
            content()
            if (length == 0 || value.last() != '\n') append('\n')
            append(fence)
        }

        fun appendInlineCode(text: String): BoundedMarkdownBuilder {
            val fence = "`".repeat(maxOf(1, longestBacktickRun(text) + 1))
            val needsPadding = text.startsWith('`') || text.endsWith('`') || (text.startsWith(' ') && text.endsWith(' '))
            append(fence)
            if (needsPadding) append(' ')
            append(text)
            if (needsPadding) append(' ')
            append(fence)
            return this
        }

        override fun toString(): String = value.toString()
    }

    private fun longestBacktickRun(value: String): Int {
        val first = value.indexOf('`')
        if (first < 0) return 0
        var longest = 0
        var current = 0
        for (index in first until value.length) {
            if (value[index] == '`') {
                current++
                longest = maxOf(longest, current)
            } else current = 0
        }
        return longest
    }

    private const val ESTIMATED_PAPER_HEADER_CHARS = 128
    private const val ESTIMATED_ANNOTATION_METADATA_CHARS = 256
    private const val MAX_MARKDOWN_ANNOTATIONS = 100_000L
    private const val MAX_INT_CHARS = 11
    private const val MAX_MARKDOWN_CHARACTERS = 4 * 1024 * 1024
}
