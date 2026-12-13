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

internal fun List<PaperUi>.sortedLibrary(sortOrder: LibrarySortOrder): List<PaperUi> {
    return when (sortOrder) {
        LibrarySortOrder.RECENTLY_SAVED -> sortedWith(
            compareByDescending<PaperUi> { it.savedAt }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
        )

        LibrarySortOrder.TITLE -> sortedWith(
            compareBy<PaperUi, String>(String.CASE_INSENSITIVE_ORDER) { it.title }
                .thenByDescending { it.savedAt },
        )

        LibrarySortOrder.NEWEST_PUBLICATION -> sortedWith(
            compareByDescending<PaperUi> { it.publishedDate?.year ?: it.publicationYear }
                .thenByDescending { it.publishedDate }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
        )
    }
}

internal fun List<PaperUi>.filterLibrary(
    query: String,
    statusFilter: LibraryStatusFilter,
    collectionId: Long? = null,
): List<PaperUi> {
    val needle = query.trim()
    if (needle.isEmpty() && statusFilter == LibraryStatusFilter.ALL && collectionId == null) return this

    val status = statusFilter.toReadingStatus()
    return filter { paper ->
        (status == null || paper.status == status) &&
            (statusFilter != LibraryStatusFilter.ANNOTATED || paper.annotationCount > 0) &&
            (collectionId == null || collectionId in paper.collectionIds) &&
            (needle.isEmpty() || paper.matchesLibraryQuery(needle))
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
