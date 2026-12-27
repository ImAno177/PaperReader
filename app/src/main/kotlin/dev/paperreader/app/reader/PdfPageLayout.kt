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

internal fun spreadLeftPage(pageIndex: Int): Int {
    require(pageIndex >= 0)
    return pageIndex - pageIndex % 2
}

internal fun anchorPageForLayout(pageIndex: Int, layout: PdfPageLayout): Int =
    if (layout == PdfPageLayout.TWO_PAGES) spreadLeftPage(pageIndex) else pageIndex
