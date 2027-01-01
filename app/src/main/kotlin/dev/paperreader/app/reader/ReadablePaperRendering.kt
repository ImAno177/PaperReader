package dev.paperreader.app.reader

internal data class ReadablePaperPalette(
    val background: String,
    val surface: String,
    val text: String,
    val mutedText: String,
    val border: String,
    val link: String,
    val selection: String,
)

internal data class ReadablePaperLayout(
    val spacing: ReadableTextSpacing = ReadableTextSpacing.COMFORTABLE,
    val sideMargin: ReadableSideMargin = ReadableSideMargin.COMFORTABLE,
)

internal enum class ReadableTextSpacing(
    val storageKey: String,
    val lineHeightCss: String,
    val paragraphMarginCss: String,
) {
    COMPACT("compact", "1.50", "0.78em"),
    COMFORTABLE("comfortable", "1.68", "0.92em"),
    RELAXED("relaxed", "1.85", "1.18em"),
    ;

    companion object {
        fun fromStorageKey(value: String?): ReadableTextSpacing = entries
            .firstOrNull { it.storageKey == value }
            ?: COMFORTABLE
    }
}

internal enum class ReadableSideMargin(
    val storageKey: String,
    val cssPixels: Int,
) {
    NARROW("narrow", 12),
    COMFORTABLE("comfortable", 20),
    WIDE("wide", 28),
    ;

    companion object {
        fun fromStorageKey(value: String?): ReadableSideMargin = entries
            .firstOrNull { it.storageKey == value }
            ?: COMFORTABLE
    }
}

private val READABLE_TEXT_ZOOM_LEVELS = intArrayOf(85, 100, 115, 130, 145, 160, 175, 190, 200)
private val BIBLIOGRAPHY_HREF = Regex(
    """href\s*=\s*(["'])#(bib\.[A-Za-z0-9._:-]{1,150})\1""",
    RegexOption.IGNORE_CASE,
)
private val IN_PAGE_HREF = Regex("""href\s*=\s*(["'])#([A-Za-z0-9._:-]{1,160})\1""")
internal val READABLE_ASSET_SOURCE = Regex(
    """(src\s*=\s*["'])paperreader-asset://([0-9a-f]{64})(["'])""",
    RegexOption.IGNORE_CASE,
)
private val SAFE_READER_ASSET_ID = Regex("[0-9a-f]{64}")
private val HEX_COLOR_PATTERN = Regex("#[0-9A-Fa-f]{6}")

internal fun readableLocalAssetUrl(assetId: String): String {
    require(assetId.matches(SAFE_READER_ASSET_ID))
    return "https://$LOCAL_RENDERER_HOST$READABLE_ASSET_PATH_PREFIX$assetId"
}

internal fun nextReadableTextZoom(current: Int, increase: Boolean): Int = if (increase) {
    READABLE_TEXT_ZOOM_LEVELS.firstOrNull { it > current } ?: READABLE_TEXT_ZOOM_LEVELS.last()
} else {
    READABLE_TEXT_ZOOM_LEVELS.lastOrNull { it < current } ?: READABLE_TEXT_ZOOM_LEVELS.first()
}

internal fun renderReadablePaperHtml(
    sanitizedBodyHtml: String,
    palette: ReadablePaperPalette,
    dark: Boolean,
    layout: ReadablePaperLayout = ReadablePaperLayout(),
    showImages: Boolean = true,
    rewriteCitationLinks: Boolean = true,
    exportMetadata: ReadablePaperExportMetadata? = null,
    assetUrlForId: (String) -> String = ::readableLocalAssetUrl,
    authorDetailsSummary: String? = null,
): String {
    val opening = readablePaperHtmlOpening(palette, dark, layout, showImages, exportMetadata)
    val presentationBodyHtml = authorDetailsSummary
        ?.takeIf(String::isNotBlank)
        ?.let { collapseLongAuthorDetails(sanitizedBodyHtml, it) }
        ?: sanitizedBodyHtml
    val citationBodyHtml = if (rewriteCitationLinks) {
        rewriteInPageLinks(rewriteBibliographyLinks(presentationBodyHtml))
    } else {
        presentationBodyHtml
    }
    val rendererBodyHtml = rewriteReadableAssetSources(citationBodyHtml, assetUrlForId)
    return opening + rendererBodyHtml + READABLE_HTML_END
}

private const val READER_TOOLBAR_CSS_PIXELS = 56
private const val READER_POSITION_SLIDER_CSS_PIXELS = 48
private const val DOCUMENT_TOP_GAP_CSS_PIXELS = 24
internal const val READABLE_HTML_END = "</body>\n        </html>"

internal fun readablePaperHtmlOpening(
    palette: ReadablePaperPalette,
    dark: Boolean,
    layout: ReadablePaperLayout = ReadablePaperLayout(),
    showImages: Boolean = true,
    exportMetadata: ReadablePaperExportMetadata? = null,
): String {
    listOf(
        palette.background,
        palette.surface,
        palette.text,
        palette.mutedText,
        palette.border,
        palette.link,
        palette.selection,
    ).forEach { require(it.matches(HEX_COLOR_PATTERN)) }
    val exportHeadMetadata = exportMetadata?.toHeadMetadata().orEmpty()
    val toolbarPadding = if (exportMetadata == null) READER_TOOLBAR_CSS_PIXELS + READER_POSITION_SLIDER_CSS_PIXELS else 0
    val documentTopPadding = toolbarPadding + DOCUMENT_TOP_GAP_CSS_PIXELS
    val exportProvenance = exportMetadata?.toProvenanceMarkup().orEmpty()
    return """
        <!doctype html>
        <html lang="en" style="color-scheme: ${if (dark) "dark" else "light"}">
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
          <meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src data: https://appassets.androidplatform.net; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'; frame-src 'none'; object-src 'none'">
          $exportHeadMetadata
          <style>
            :root {
              --background: ${palette.background};
              --surface: ${palette.surface};
              --text: ${palette.text};
              --muted: ${palette.mutedText};
              --border: ${palette.border};
              --link: ${palette.link};
              --selection: ${palette.selection};
              --reader-line-height: ${layout.spacing.lineHeightCss};
              --reader-paragraph-margin: ${layout.spacing.paragraphMarginCss};
              --reader-side-margin: ${layout.sideMargin.cssPixels}px;
              --link-hit-pad: 11px;
              font-synthesis: none;
            }
            * { box-sizing: border-box; }
            html { background: var(--background); -webkit-text-size-adjust: 100%; }
            body {
              margin: 0;
              background: var(--background);
              color: var(--text);
              font-family: system-ui, -apple-system, sans-serif;
              font-size: 18px;
              line-height: var(--reader-line-height);
              overflow-wrap: anywhere;
              text-rendering: optimizeLegibility;
            }
            ::selection { background: var(--selection); color: var(--text); }
            .paperreader-highlight {
              background: var(--selection);
              color: inherit;
              padding: 0.04em 0;
              border-bottom: 2px solid var(--link);
              border-radius: 0.12em;
              text-decoration: none;
              -webkit-box-decoration-break: clone;
              box-decoration-break: clone;
            }
            [data-paperreader-speaking] { position: relative; }
            [data-paperreader-speaking]::after {
              content: "";
              position: absolute;
              top: 0.2em;
              bottom: 0.2em;
              left: -12px;
              width: 3px;
              border-radius: 2px;
              background: var(--link);
              pointer-events: none;
            }
            .paperreader-highlight-note {
              border-bottom-style: double;
            }
            a.paperreader-highlight:focus-visible {
              outline: 2px solid var(--link);
              outline-offset: 2px;
            }
            .paperreader-document {
              width: min(100%, 48rem);
              margin: 0 auto;
              padding: ${documentTopPadding}px var(--reader-side-margin) 112px;
            }
            .paperreader-export-provenance {
              width: min(100%, 48rem);
              margin: 0 auto;
              padding: 14px var(--reader-side-margin) 0;
              color: var(--muted);
              font-size: 0.78em;
              line-height: 1.5;
            }
            .paperreader-export-provenance strong { color: var(--text); }
            article, section, nav, figure { display: block; min-width: 0; }
            h1, h2, h3, h4, h5, h6 {
              color: var(--text);
              font-family: ui-serif, Georgia, serif;
              line-height: 1.22;
              letter-spacing: -0.012em;
              text-wrap: balance;
              margin: 1.65em 0 0.62em;
            }
            .paperreader-document [id] { scroll-margin-top: ${toolbarPadding + 16}px; }
            h1 { margin-top: 0; font-size: 1.72rem; line-height: 1.18; letter-spacing: -0.025em; }
            h2 { font-size: 1.55rem; }
            h3 { font-size: 1.28rem; }
            h4, h5, h6 { font-size: 1.08rem; }
            p, li, dd { max-width: 72ch; }
            p { margin: var(--reader-paragraph-margin) 0; text-wrap: pretty; }
            a { color: var(--link); text-decoration-thickness: 1.5px; text-underline-offset: 0.18em; text-decoration-skip-ink: auto; }
            a:focus { outline: 3px solid var(--link); outline-offset: 3px; }
            body a[href]:not(.paperreader-highlight) {
              padding: var(--link-hit-pad);
              margin: 0 calc(var(--link-hit-pad) * -1);
            }
            body a[href]:not(.paperreader-highlight):focus {
              outline-offset: calc(3px - var(--link-hit-pad));
            }
            hr { border: 0; border-top: 1px solid var(--border); opacity: 0.35; margin: 28px 0; }
            .ltx_itemize {
              list-style: none;
              margin: 0.92em 0;
              padding-inline-start: 0;
            }
            .ltx_itemize > .ltx_item {
              display: grid;
              grid-template-columns: 1.1em minmax(0, 1fr);
              column-gap: 0.35em;
              list-style: none;
              margin: 0.55em 0;
            }
            .ltx_itemize > .ltx_item > .ltx_tag_item {
              grid-column: 1;
              grid-row: 1;
              align-self: start;
            }
            .ltx_itemize > .ltx_item > :not(.ltx_tag_item) {
              grid-column: 2;
              min-width: 0;
            }
            .ltx_itemize > .ltx_item > .ltx_para > p { margin: 0; }
            .ltx_itemize > .ltx_item > .ltx_para > p + p { margin-top: var(--reader-paragraph-margin); }
            .ltx_authors {
              display: grid;
              grid-template-columns: repeat(2, minmax(0, 1fr));
              gap: 10px 14px;
              margin: 10px 0 14px;
              color: var(--muted);
            }
            .ltx_author_before { display: none; }
            .ltx_creator, .paperreader-author { display: block; min-width: 0; margin: 0; }
            .ltx_personname, .paperreader-author-name { display: inline; color: var(--text); font-weight: 650; overflow-wrap: anywhere; }
            .ltx_author_notes, .paperreader-author-details {
              display: block;
              margin: 4px 0 0;
              color: var(--muted);
              font-size: 0.84em;
              overflow-wrap: anywhere;
            }
            .ltx_contact { display: block; margin: 2px 0; }
            .ltx_contact_name { font-weight: 600; }
            .ltx_role_footnotemark .ltx_note_outer,
            .ltx_role_footnotemark .ltx_note_content { display: none; }
            .ltx_role_footnotemark .ltx_note_mark { font-size: 0.7em; vertical-align: super; }
            .ltx_date, .ltx_role_affiliationtext { color: var(--muted); }
            .paperreader-author-notes {
              margin: 6px 0 24px;
              border-inline-start: 3px solid var(--border);
              color: var(--muted);
              font-size: 0.88em;
            }
            .paperreader-author-notes > summary {
              min-height: 48px;
              padding: 10px 14px;
              color: var(--link);
              cursor: pointer;
              font-weight: 650;
            }
            .paperreader-author-notes > summary::before { content: attr(data-label); }
            .paperreader-author-notes-content { padding: 0 14px 14px; }
            .ltx_abstract {
              margin: 24px 0 30px;
              padding: 18px 20px;
              border-inline-start: 4px solid var(--link);
              border-start-end-radius: 12px;
              border-end-end-radius: 12px;
              background: var(--surface);
            }
            .ltx_title_abstract { margin-top: 0; }
            figure { margin: 30px 0; }
            img {
              display: ${if (showImages) "block" else "none"};
              max-width: 100%;
              height: auto;
              margin: 0 auto;
            }
            figcaption, caption {
              margin-top: 10px;
              color: var(--muted);
              font-size: 0.9em;
              line-height: 1.5;
              text-align: start;
            }
            .paperreader-figure-unavailable {
              display: block;
              padding: 18px;
              border: 1px dashed var(--border);
              border-radius: 12px;
              color: var(--muted);
              background: var(--surface);
            }
            .paperreader-table-scroll {
              width: 100%;
              max-width: 100%;
              margin: 22px 0;
              overflow-x: auto;
              -webkit-overflow-scrolling: touch;
              overscroll-behavior-x: contain;
              padding-bottom: 6px;
              scrollbar-color: var(--border) transparent;
              scrollbar-width: thin;
            }
            .paperreader-table-scroll::-webkit-scrollbar {
              height: 6px;
            }
            .paperreader-table-scroll::-webkit-scrollbar-track {
              background: transparent;
            }
            .paperreader-table-scroll::-webkit-scrollbar-thumb {
              background: var(--border);
            }
            .paperreader-table-scroll > table {
              width: max-content;
              min-width: 100%;
              max-width: none;
              margin: 0;
              border-collapse: collapse;
              font-variant-numeric: tabular-nums;
            }
            th, td {
              padding: 9px 11px;
              border: 1px solid var(--border);
              text-align: start;
              vertical-align: top;
            }
            td:has(> .ltx_rule:only-child) { border: 0; }
            th {
              background: var(--surface);
              font-weight: 650;
              border-bottom: 2px solid var(--border);
            }
            math {
              max-width: 100%;
              overflow-x: auto;
              overflow-y: hidden;
              padding: 0.16em 0;
            }
            math[display="block"], .ltx_equation, .ltx_equationgroup {
              display: block;
              margin: 1.15em 0;
              overflow-x: auto;
              overflow-y: hidden;
              -webkit-overflow-scrolling: touch;
            }
            pre, code, kbd, samp {
              font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
              font-size: 0.88em;
            }
            pre {
              max-width: 100%;
              padding: 14px;
              overflow-x: auto;
              border: 1px solid var(--border);
              border-radius: 12px;
              background: var(--surface);
              white-space: pre;
              -webkit-overflow-scrolling: touch;
            }
            blockquote {
              margin: 1.2em 0;
              padding-inline-start: 16px;
              border-inline-start: 4px solid var(--border);
              color: var(--muted);
            }
            .ltx_bibliography { font-size: 0.92em; }
            .ltx_bibitem { margin-bottom: 0.75em; }
            sup, sub { line-height: 0; }
            @media (min-width: 720px) {
              body { font-size: 19px; }
              h1 { font-size: 2rem; }
              .paperreader-document {
                width: min(100%, 58rem);
                padding-inline: calc(var(--reader-side-margin) + 16px);
              }
            }
            @media (max-width: 520px) {
              .ltx_authors { gap: 10px 12px; }
            }
            @media (prefers-reduced-motion: reduce) {
              * { scroll-behavior: auto !important; }
            }
          </style>
        </head>
        <body>$exportProvenance
    """.trimIndent()
}

internal fun rewriteBibliographyLinks(sanitizedBodyHtml: String): String =
    BIBLIOGRAPHY_HREF.replace(sanitizedBodyHtml) { match ->
        val quote = match.groupValues[1]
        "href=$quote$CITATION_SCHEME://anchor/${match.groupValues[2]}$quote"
    }

internal fun rewriteInPageLinks(sanitizedBodyHtml: String): String =
    IN_PAGE_HREF.replace(sanitizedBodyHtml) { match ->
        val quote = match.groupValues[1]
        "href=$quote$ANCHOR_SCHEME://anchor/${match.groupValues[2]}$quote"
    }

internal fun rewriteReadableAssetSources(
    sanitizedBodyHtml: String,
    assetUrlForId: (String) -> String,
): String = READABLE_ASSET_SOURCE.replace(sanitizedBodyHtml) { match ->
    val assetId = match.groupValues[2].lowercase()
    "${match.groupValues[1]}${assetUrlForId(assetId)}${match.groupValues[3]}"
}

internal val SAFE_READER_ELEMENT_ID = Regex("[A-Za-z0-9._:-]{1,160}")
