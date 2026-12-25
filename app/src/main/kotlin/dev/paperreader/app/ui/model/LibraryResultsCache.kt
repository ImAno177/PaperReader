package dev.paperreader.app.ui.model

import androidx.compose.runtime.Stable

@Stable
class LibraryResultsCache {
    private var papers: List<PaperUi>? = null
    private var sortOrder: LibrarySortOrder? = null
    private var base: LibraryResults? = null
    private var filtered: LibraryResults? = null
    private var counts: Map<LibraryStatusFilter, Int>? = null
    private var tags: List<PaperTagUi>? = null

    internal fun base(papers: List<PaperUi>, sortOrder: LibrarySortOrder): LibraryResults? =
        base.takeIf { papers === this.papers && sortOrder == this.sortOrder }

    internal fun filtered(base: LibraryResults): LibraryResults? = filtered.takeIf { base === this.base }

    internal fun storeBase(papers: List<PaperUi>, sortOrder: LibrarySortOrder, results: LibraryResults) {
        if (papers !== this.papers) {
            counts = null
            tags = null
        }
        this.papers = papers
        this.sortOrder = sortOrder
        base = results
        filtered = null
    }

    internal fun storeFiltered(base: LibraryResults, results: LibraryResults) {
        if (base === this.base) filtered = results
    }

    internal fun statusCounts(papers: List<PaperUi>): Map<LibraryStatusFilter, Int> =
        counts.takeIf { papers === this.papers } ?: papers.statusCounts().also { storeFor(papers) { counts = it } }

    internal fun tagChoices(papers: List<PaperUi>): List<PaperTagUi> =
        tags.takeIf { papers === this.papers } ?: papers.tagChoices().also { storeFor(papers) { tags = it } }

    private inline fun storeFor(papers: List<PaperUi>, store: () -> Unit) {
        if (papers === this.papers) store()
    }
}
