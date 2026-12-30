# Mobile reader

The mobile reader is the primary surface. The PDF viewer is the fidelity fallback. The overflow menu marks a
paper finished or back to reading without leaving the reader. Opening a paper leaves it Unread until it scrolls past
the start. Saving progress then marks it Reading, and keeps a finished paper finished.
The toolbar subtitle shows how far the paper has been scrolled, as a whole percentage rounded down like the library
progress bar. A Reading position slider under the toolbar appears when the paper loads, shows and hides with the
toolbar, and scrolls the paper to the chosen percentage as it moves.
When Turn pages with volume keys is on in Settings > Reader, volume down moves forward 90% of the reading view height
and volume up moves back, without animation, in both the mobile reader and the PDF viewer. It is off by default. The keys change the volume while it is off, before
the paper loads, and while read aloud is playing. When Turn pages by tapping the side edges is on, a tap in the left or
right quarter of the reading view moves back or forward the same distance, unless it lands on a figure, link,
highlight, or control, read aloud is playing, or the tap cannot be checked in time. Long presses still select text, and
a tap elsewhere still shows the toolbar. It is off by default.

Tapping a raster figure opens it full screen on a white background, so transparent figures keep their contrast
in dark mode. Pinch and double tap zoom up to six times. Back or the 48dp close button returns to the same
position. Figures that cannot be decoded as raster images, such as SVG, keep the normal tap behavior.

## Read aloud

The overflow menu starts Listen, which reads the paper with the device's Android `TextToSpeech` engine. No
network request or extra dependency is involved.

- Reading starts at the first paragraph at or below the top of the screen and runs to the end of the paper.
- Each spoken paragraph scrolls into view. A thin accent bar in the left margin marks it and does not change
  the layout.
- A control bar offers Pause or Resume and Stop. The menu item changes to Stop listening.
- The speed button cycles through 0.75×, 1×, 1.25×, 1.5×, and 2×. The rate persists across sessions and applies
  from the current paragraph. A long press opens the system text-to-speech settings.
- Short inline math reads as its MathML symbols. Display math and inline math longer than 24 characters read
  as "equation". TeX source, including LaTeXML `alttext`, is never read.
- Paragraph text comes from the rendered document only. Apart from the accent bar, playback does not modify the
  document.
- A contents, section, figure, citation, or annotation jump restarts reading at the new position. If listening
  was paused, it stays paused.
- Back to reading stops listening. Back stops listening before the reader closes. Speech also stops when the
  reader stops or leaves the foreground. Background playback and a media session are deferred.

The text-selection menu has Share quote beside Highlight. It shares the passage in quotation marks as plain text,
followed by a citation line with the title, the first three authors (then "et al."), the publication year, and a
DOI or arXiv link. Each part appears only when the record has it. The quote is trimmed, its whitespace is
collapsed, and it is capped at 2,000 characters with an ellipsis. Building the share makes no network request.

## Acquisition order

1. Provider-supplied structured full text from a trusted official host.
2. Official arXiv HTML for the exact manifestation and revision.
3. A future isolated TeX conversion result (planned, not shipped).
4. Local PDF extraction into a versioned reflow artifact.
5. The original PDF.

The app keeps provenance, source, version, license disclosure, and the original-PDF fallback when available. It
never describes an unsupported conversion as complete.

## arXiv HTML

Resolve the exact `/html/{id}vN` document. Fetch only trusted arXiv hosts, within byte, time, and concurrency
limits. Sanitize before storage: remove executable markup and unsafe URLs, and keep headings, paragraphs, lists,
tables, citations, MathML, and same-document figures.

- Each raster file or strictly allowlisted SVG file is validated and stored on its own. Strictly sanitized SVG may
  keep embedded raster data, but never scripts or external references.
- No image-count limit applies. Each asset is capped at 8 MiB. SVG complexity checks and a global asset-cache
  quota are the other safety controls.
- Transient throttling or unavailability gets bounded backoff retries. Persistent failures publish a
  caption-preserving unavailable-figure warning.
- The asset manifest is bounded at 256 KiB. That limits metadata size without capping the figure count.
- The offline renderer serves only validated local assets and makes no network request.
- Body and asset metadata are stored app-private, with the sanitizer version and SHA-256 integrity checks.

## Offline copies

After a successful load, the app retains the matching SHA-256-verified app-private artifact before it opens the
optional export picker. Export streams a separate shareable copy to the chosen location. Retention is cache-only
and never fetches a possibly different revision.

The retained pool is capped at 120 MiB, three quarters of the 160 MiB cache. A retention request that does not
fit is rejected, and no retained paper is evicted. The UI reports when only the external file was saved. Read
never renders the mutable copy.

## Layout requirements

- Responsive single-column typography and reversible 85 to 200% text size.
- A native table of contents and a find bar, reachable without scrolling to the top.
- Figures and tables in the overflow menu list every captioned top-level figure and table by caption, as plain
  text without MathML annotations. Choosing one is a jump with "Back to reading".
- Previous section and Next section step through the table of contents from the section at the top of the screen.
  Each step is a jump.
- Scrollable wide tables and math, and responsive figures.
- Two-column author metadata at phone widths. Long names wrap inside each column. An author note with at least 120
  visible characters collapses in the rendered view, and shorter affiliations and emails stay open. Cached content, exports, document hashes, and annotation anchors stay unchanged.
- Tapping an inline citation opens a Reference sheet with the bibliography entry as plain text, so the reading
  position does not move. "Go to reference" jumps to the entry. An entry the reader cannot read jumps directly.
- Inline links, including citation markers, footnote marks, and cross-references, accept taps in a margin of 11 CSS
  px around their glyphs. The margin is padding offset by a negative margin, so layout and appearance stay the
  same. Highlights are not enlarged.
- Every successful jump records its origin on a stack of up to 20 positions. The toolbar and system Back return one
  position at a time, most recent first, before leaving the reader. A visible, full-width "Back to reading" action
  stays while positions remain. The stack survives recreation with its progressions. An in-page link to a figure, table, equation, or
  section is a jump too.
- Stable block and source anchors, selectable text, and exact-hash annotations. Highlight in the text-selection
  menu saves the highlight at once and shows "Highlight saved" with an Add note action. A selection across paragraphs,
  up to 12 blocks, saves one highlight per block and shows how many were saved. Highlighting the exact range
  of an existing highlight opens its editor and keeps its note. Tapping a highlight opens one mobile editor for its
  note or deletion. Note-bearing highlights look different, and their anchor does not change.
  Deleting a highlight there removes it at once and shows "Highlight deleted" with Undo for 5 seconds. Undo re-inserts
  the same highlight with its document hash, anchors, quote, note, and creation time. Undo is refused when a new highlight
  now overlaps that passage or the paper has been removed. If the app closes before Undo, the highlight stays deleted.
  More > Highlights opens the reader at the highlight once, with "Back to reading".
- Offline reopening from the verified cache. Eligible exported versions stay in the bounded offline pool in
  [Offline copies](#offline-copies).
- The original PDF action is always reachable when the file exists.
- Changing spacing or side margins adjusts the existing page and keeps the visible passage anchored when possible.
  If a layout command fails, the reader can reload the verified document.
- A paper starts below the toolbar, so the toolbar does not cover its first line.
- Reader chrome hides on a downward scroll and returns on an upward scroll or a tap. Source and system Back stay
  reachable through native reader actions.

## Cache

Cache keys include the manifestation and version, source URL, extractor and sanitizer version, and content hash.
Writes are atomic and integrity-checked before reuse. Within one app process, a readable asset whose SHA-256 was
checked is served from memory without another hash while its byte size and last-modified time stay unchanged. The
memory is never persisted, and the first use in each process is always checked. A same-size edit that keeps the
last-modified time is not detected until the process restarts. Eviction removes whole least-recently-used artifact groups.
It never removes library metadata, annotations, or the user's original PDF. A failed cache publication does not
discard the verified in-memory document.

Paper Detail shows, per manifestation, whether the HTML is ordinarily cached, explicitly retained offline, or
unavailable, separately from the original PDF. Inspecting readiness checks that each artifact is present with its recorded
size, without fetching, retaining, deleting, or refreshing their timestamps. It
does not hash content. Opening a paper still verifies SHA-256 before use, so a
same-size change shows as cached until the paper opens.
