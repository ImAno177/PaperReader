package dev.paperreader.app.ui.model

import dev.paperreader.logic.domain.ReadingStatus

enum class LibraryLayout(
    val storageKey: String,
) {
    LIST("list"),
    GRID("grid"),
    ;

    companion object {
        fun fromStorageKey(value: String?): LibraryLayout =
            entries.firstOrNull { it.storageKey == value } ?: LIST
    }
}

enum class LibraryStatusFilter {
    ALL,
    UNREAD,
    READING,
    FINISHED,
    ANNOTATED,
}

enum class LibrarySortOrder {
    RECENTLY_SAVED,
    TITLE,
    NEWEST_PUBLICATION,
}

fun List<PaperUi>.filterAndSortLibrary(
    query: String,
    statusFilter: LibraryStatusFilter,
    sortOrder: LibrarySortOrder,
    collectionId: Long? = null,
): List<PaperUi> {
    val needle = query.trim()
    val filtered = asSequence()
        .filter { paper ->
            when (statusFilter) {
                LibraryStatusFilter.ALL -> true
                LibraryStatusFilter.ANNOTATED -> paper.annotationCount > 0
                else -> paper.status == statusFilter.toReadingStatus()
            }
        }
        .filter { paper -> collectionId == null || collectionId in paper.collectionIds }
        .filter { paper ->
            needle.isEmpty() || paper.matchesLibraryQuery(needle)
        }
        .toList()

    return when (sortOrder) {
        LibrarySortOrder.RECENTLY_SAVED -> filtered.sortedWith(
            compareByDescending<PaperUi> { it.savedAt }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
        )

        LibrarySortOrder.TITLE -> filtered.sortedWith(
            compareBy<PaperUi, String>(String.CASE_INSENSITIVE_ORDER) { it.title }
                .thenByDescending { it.savedAt },
        )

        LibrarySortOrder.NEWEST_PUBLICATION -> filtered.sortedWith(
            compareByDescending<PaperUi> { it.publishedDate?.year ?: it.publicationYear }
                .thenByDescending { it.publishedDate }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
        )
    }
}

private fun PaperUi.matchesLibraryQuery(query: String): Boolean {
    if (title.contains(query, ignoreCase = true)) return true
    if (authors.any { it.contains(query, ignoreCase = true) }) return true
    if (subjects.any { it.contains(query, ignoreCase = true) }) return true
    if (identifiers.any { it.displayValue().contains(query, ignoreCase = true) }) return true
    if (query.none(Char::isWhitespace)) return false
    return authors.joinToString(" ").contains(query, ignoreCase = true) ||
        subjects.joinToString(" ").contains(query, ignoreCase = true) ||
        identifiers.joinToString(" ") { it.displayValue() }.contains(query, ignoreCase = true)
}

private fun LibraryStatusFilter.toReadingStatus(): ReadingStatus? = when (this) {
    LibraryStatusFilter.ALL -> null
    LibraryStatusFilter.UNREAD -> ReadingStatus.UNREAD
    LibraryStatusFilter.READING -> ReadingStatus.READING
    LibraryStatusFilter.FINISHED -> ReadingStatus.FINISHED
    LibraryStatusFilter.ANNOTATED -> null
}
