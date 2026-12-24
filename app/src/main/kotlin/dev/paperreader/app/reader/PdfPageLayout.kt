package dev.paperreader.app.reader

enum class PdfPageLayout(val storageKey: String, val pagesPerRow: Int) {
    SINGLE_PAGE("single_page", 1),
    TWO_PAGES("two_pages", 2);

    companion object {
        fun fromStorageKey(storageKey: String?): PdfPageLayout =
            entries.firstOrNull { it.storageKey == storageKey } ?: SINGLE_PAGE
    }
}

internal const val WIDE_READER_MIN_WIDTH_DP = 840

internal fun isWideReaderWidth(widthDp: Int): Boolean = widthDp >= WIDE_READER_MIN_WIDTH_DP

internal fun spreadCount(pageCount: Int): Int = if (pageCount <= 0) 0 else (pageCount + 1) / 2

internal fun spreadIndexForPage(pageIndex: Int): Int {
    require(pageIndex >= 0)
    return pageIndex / 2
}

internal fun spreadPageRange(spreadIndex: Int, pageCount: Int): IntRange {
    require(spreadIndex >= 0)
    val first = spreadIndex * 2
    return if (first >= pageCount) IntRange.EMPTY else first until minOf(first + 2, pageCount)
}

internal fun spreadLeftPage(pageIndex: Int): Int {
    require(pageIndex >= 0)
    return pageIndex - pageIndex % 2
}

internal fun anchorPageForLayout(pageIndex: Int, layout: PdfPageLayout): Int =
    if (layout == PdfPageLayout.TWO_PAGES) spreadLeftPage(pageIndex) else pageIndex
