# PaperReader product specification

Status: pre-1.0 product contract. The [implemented features](#implemented-features) table is the release
scope. Nothing under [Planned and deferred](#planned-and-deferred) ships or may appear as available in the UI or README.

## Product statement

PaperReader is an Android paper library and mobile-first reader. It finds scholarly work from installable
providers, keeps each original publication with its provenance, and turns supported papers into a readable
phone layout. Lossy conversion is never presented as exact.

## Implemented features

Providers install separately. A provider is unavailable until its signed extension is installed.

| Area | Implemented behavior |
| --- | --- |
| Discovery | Semantic Scholar, arXiv, and Europe PMC free-text search; Crossref exact DOI enrichment; exact-identifier routing; citation-aware ranking; references and citing papers; open-access PDF lookup by exact DOI or PMID from enabled content sources, never by title. |
| Google handoff | In-app `site:arxiv.org/abs` search. `/abs/`, `/html/`, or `/pdf/` URLs resolve to an exact arXiv ID and version. |
| Library | Room-backed papers, versions, and files; list and grid; collections; tags; reading status; history; bookmarks; annotations; saved searches; update snapshots; downloads; local PDF import; metadata and PDF backup; BibTeX and RIS; Markdown notes export. |
| Mobile reader | Verified arXiv HTML cache; bounded offline artifacts; sanitization; offline WebView rendering; table of contents; in-document search; return to the reading position after jumps; text and layout controls; figures; MathML; wide-table scrolling; read aloud with the on-device text-to-speech engine. |
| Paper files | Per-version PDF download and readable HTML export from Paper Detail. Opening Paper Detail looks up an open-access PDF for a provider-sourced saved paper without an `https` PDF, from its identifiers. Papers imported from a local PDF or a bibliography file are never looked up on open. A lookup that finds nothing is not repeated until the app restarts, and a failed lookup is retried on the next open. Find open-access PDF runs on demand and retries at any time. A found PDF is saved as a new manifestation beside the existing ones, with the license its source returned, or none. After export, the exact verified artifact that Read uses is retained when possible. |
| Original documents | Bounded PDF download; in-app PDF reader with search, page navigation, progress, bookmarks, a Contents outline, and a two-page layout on wide windows. |
| Extensions | Separate source and theme APKs over versioned AIDL; signed stores; package verification; user-confirmed PackageInstaller flows; update, orphaned, and untrusted states; community discovery. |
| Appearance and access | English and Vietnamese UI (`values/`, `values-vi/`); App language under Appearance, Default follows the system; Warm paper default preset; Neobrutalism preset; five built-in color themes; complete community themes; System, Light, and Dark mode; adaptive navigation; 48 dp semantic touch targets. |
| Privacy and safety | Local-first metadata and reading state; no analytics or advertising SDK; bounded network access; sanitized remote HTML; provenance and license retention; exact-document annotation anchors. |

## Information architecture

### Navigation

Root destinations are Library, Search, Updates, History, and More. More groups settings into branches:

- Personalize: Appearance, Collections, and Tags.
- Reading: Import PDF, Download queue, Stats, and Highlights.
- Data and sources: Background updates, Backup, Sources, and Marketplace.
- App: Settings, About, and Help and feedback.

Root titles are large, left aligned, and near the top safe area, with no decorative divider.

### More and Settings

More and Settings are plain text lists. Each group of rows sits in one card with dividers. A row has a
title, an optional supporting line, and a trailing chevron, and no leading icon.

- A supporting line appears only for state or a value, such as the selected theme, On or Off, or a count.
- Settings row descriptions are search terms, so "restore" finds Data and backup.

### App language

App language is the first row of More > Appearance. Its supporting line names the current choice. The
list starts with Default, which follows the system language, then lists every locale generated from the
`values-<tag>/` folders. Each locale shows its own name, with its name in the current language underneath.
Choosing a row applies it at once. Dates, times, relative times, and file sizes follow the app language. BibTeX, RIS, and
backups do not change with it.

### Visual preset

Appearance sets the visual preset and System, Light, or Dark mode independently. Warm paper is the default
preset. Its neutrals are warm and low in chroma, so color belongs to content.

- Neutrals are defined in OKLCH and converted to sRGB by `ui/theme/Oklch.kt`. Light paper is
  `oklch(97.5% .012 85)` with ink `oklch(26% .02 55)`. Dark paper is `oklch(20.5% .012 60)` with ink
  `oklch(94% .01 85)`.
- Selected chips and the primary action use an ink fill with paper-colored text. Raised surfaces, not
  outlines, separate controls from the page.
- Corners are 14 dp. Screens use 24 dp side margins and 32 dp between sections.
- Paper titles use Fraunces. Interface text, including Stats totals, uses Figtree.
- Research-field colors are planned, and no screen uses them yet. `ui/model/ResearchField.kt` maps arXiv
  categories and subject names to ten fields, each with one hue. A paper without a known subject has no
  field color. The app never guesses one. `OklchTest` checks each field's container, text, progress track,
  and label at 4.5:1 contrast in both modes.
- The reader uses the `reader_warm_*` color resources, checked by `PaperThemeContrastTest`.

The Neobrutalism preset is a flat, warm paper variant modeled on the color roles of the
[codex-resets.com](https://codex-resets.com/) palette. It has no offset shadows.

- Corners are 12 dp. Outlines are 2 dp.
- Text is DM Sans with its optical-size axis set to 14. Body weight is 500, and headings are 700.
- Orange marks the main call to action, such as Read, and in-progress or new states, such as a running
  download or unread saved-search results. Orange text is always ink.
- Sun yellow marks selected navigation items, filters, segmented choices, and the text highlight.
- Sky blue marks informational badges, such as unread papers and highlight counts.
- Accents too light to read as text fall back to ink for labels, icons, progress, and focus outlines.
- Reader links use a darker rust, which is peach in dark mode.

| Role | Light | Dark |
| --- | --- | --- |
| Paper | Cream `#FFF4DD` | Near-black `#15110C` |
| Cards | Off-white `#FFFDF7` | Brown `#241E18` |
| Ink (text and 2 dp outlines) | Warm brown-black `#26201A` | Cream |
| Orange | `#FF5C2B` | Darker orange |
| Sun yellow | `#FFD84D` | Darker sun yellow |
| Sky blue | `#A5DCFF` | Darker sky blue |
| Outlines on fields and buttons | Ink | Muted cream, for 3:1 boundary contrast |
| Reader link | Rust `#8B3D1F` | Peach |

`PaperThemeContrastTest` enforces WCAG AA in both modes: 4.5:1 for text and 3:1 for component outlines. It
covers the Compose tokens and the reader's `reader_neo_*` color resources.

Five more built-in themes (ocean, forest, violet, rose, and sunset) add accents. The Neobrutalism type scale
never overrides community typography. Community themes are described in
[EXTENSIONS.md](EXTENSIONS.md#theme-extensions). The legacy `DOODLE` decoration stays readable for binary
compatibility but is not a built-in preset. Empty-state headlines are unframed and use an accessible accent.

### Library and paper views

- Tapping a saved paper opens the mobile arXiv version if one exists, otherwise the downloaded PDF. A paper
  with neither opens Paper details. Each card has a Paper details button, and a long press also opens it.
  History and Updates open saved papers the same way.
- Grid cards wrap full titles, omit authors, and show one compact state row. List cards show at most two
  authors and a remainder count. Reading-status filters show counts.
- The Downloaded filter shows papers with a stored local PDF.
- Tag chips filter to papers with any selected tag and show only tags attached to saved papers. Tag filters
  combine with status, collection, and search filters.
- With two or more papers in the whole library, a Continue reading card resumes the most recently read paper
  that is in progress and not finished. Searching or filtering hides it.
  The card reopens the version, and the HTML or PDF, that holds the saved progress. If that PDF copy is gone, it opens
  the paper as a normal tap does.
- Recently read sorts by the last reading-state change. Never-opened papers come last, newest saved first.
- When no paper matches, one action clears the query, status, collection, and tag filters. Sort and layout stay.
- Back closes library search. Root tabs restore their state, including the submitted search and scroll position.
- List and grid keep the first visible paper when the layout changes. Clearing the last filter returns to the
  unfiltered list at its own scroll position.
- Paper Detail shows DOI and license labels as text, not status badges.
- A zero-percent reading state reserves no space for a progress bar.

### Download queue

The Download queue groups queued and running work, failed and cancelled work, and succeeded work. An
aggregate indicator shows active progress. Each task shows its own progress and state. Open, cancel, retry,
and remove depend on task state. Back is predictable.

## Domain model

- **PaperWork**: the intellectual work, with canonical identifiers, title, authors, abstract, subjects,
  publication date or year-only value, and provider observations. A known year never implies January 1.
- **PaperManifestation**: a concrete representation or revision, with provider, upstream version, source
  URL, content kind, access, license statement, acquisition time, and original-PDF locator.
- **LocalArtifact**: an app-private original PDF or generated readable artifact, with exact SHA-256, byte size,
  format, generator and sanitizer version, provenance, and creation time.

### Identity rules

- Normalize DOI, modern and legacy arXiv identifiers and revisions, PMID, and PMCID.
- Merge automatically only when two records share an exact canonical identifier. Similar titles are review
  candidates, never merge proof. Fuzzy merging on title or authors is a non-goal.
- Keep provider-specific IDs scoped to their authority. Preserve distinct arXiv manifestations and exact revisions.
- Keep citation counts as timestamped provider observations. Never overwrite canonical metadata.
- Saving an identifier that belongs to more than one work rejects the whole transaction.

Room is the local source of truth. Multi-table mutations and identity merges are transactional.

## Provider model

Providers are Android APKs from a separate repository. Each declares one or more roles:

- `SEARCH_ENGINE`: unstructured discovery and ranked result pages.
- `CONTENT_SOURCE`: search or lookup plus a concrete readable or downloadable manifestation.
- `METADATA_ENGINE`: identifier-bound enrichment only.

| Extension | Roles | Routing policy |
| --- | --- | --- |
| Semantic Scholar | Search engine | Default free-text discovery, citation observations, and the citation graph |
| Crossref | Metadata engine | Exact normalized DOI only; never fuzzy discovery |
| arXiv | Content source | Phrase-aware title search plus exact identifier and version lookup, and manifestations |
| Europe PMC | Content source | Biomedical discovery, DOI, PMID, and PMCID lookup, and manifestations |

Each extension ships its own signed APK, version, release notes, and registry record from
[`PaperReader-sources`](https://github.com/ImAno177/PaperReader-sources), so a provider upgrade needs no host
rebuild. Semantic Scholar is the preferred natural-language engine. arXiv and Europe PMC also answer
discovery, so search works when Semantic Scholar is rate-limited or unavailable.

### Federated search

- Exact DOI, arXiv, PMID, and PMCID requests go only to an extension that declares that identifier type.
  Metadata-only engines serve exact identifiers only.
- Free-text discovery uses the `DISCOVERY` capability. `SEARCH_ENGINE` owns preferred ranking, and content
  sources add authoritative records as a fallback. One provider's failure never cancels or hides another's
  results.
- Ranking order: exact identifier, exact title or main-title segment, anchored title phrase, broader text
  match, Semantic Scholar citation count, publication date, and stable record key.
- Results cluster only on exact canonical aliases and keep provider alternatives.
- Search keeps the eight most recent queries. The `All sources` and `Has results` filters show at most five
  matching recent-query rows.
- Each provider shows loading, success, or failure, with a retry action.
- A result card opens the same metadata preview as Library. Save or Open stays pinned below the scrolling
  preview. Provider aliases stay in the result and are not repeated in the preview.

### Citation graph

A source that declares `citation_graph` lists a paper's references and the papers that cite it. Paper details
show a Citations section, with References and Cited by, only while such a source is installed and enabled.
If several are, the search engine is used.

- The host names the paper by the source's record ID when the saved paper has one. Otherwise it uses its DOI,
  arXiv ID, PMID, or PMCID, in that order. A paper with none of them says so and makes no request.
- Each list loads 20 papers at a time and shows the source. Load more asks for the next page.
- A result opens the same preview as Search. Opening a list writes nothing to Room.
- Rate-limited, unavailable, and invalid responses show the source name and a Retry action. An empty list says
  the source has no records for the paper.

### Google-to-arXiv handoff

When installed providers return no match, Search may open a Google query limited to arXiv inside PaperReader.
Selecting an arXiv result closes the web surface and imports the exact identifier through the installed arXiv
source. The WebView's isolation is in [ARCHITECTURE.md](ARCHITECTURE.md#google-search-webview). The app never
embeds an API key, bypasses Google's anti-abuse challenge, or treats snippets as paper metadata.

### Network policy

Treat all remote content as hostile. Use official HTTPS APIs, with an honest User-Agent and a contact where
required. Bound request time, body size, concurrency, redirects, and retries. Model offline, rate-limited,
unavailable, and invalid responses as typed outcomes. Respect `Retry-After`. Never retry a cancellation or
create a request storm.

Named constants in the code hold these bounds:

- Source extension requests time out after 35 s.
- Extension store fetches time out after 20 s and follow at most 3 redirects.
- APK downloads follow at most 5 redirects.
- Readable-paper assets run 4 requests at a time and retry up to 3 times. Backoff starts at 3 s, doubles per
  retry, and stops at 30 s.

## Mobile reader

The mobile reader is the primary surface. The PDF viewer is the fidelity fallback. The overflow menu marks a
paper finished or back to reading without leaving the reader. Saving progress keeps a finished paper finished.

Tapping a raster figure opens it full screen on a white background, so transparent figures keep their contrast
in dark mode. Pinch and double tap zoom up to six times. Back or the 48dp close button returns to the same
position. Figures that cannot be decoded as raster images, such as SVG, keep the normal tap behavior.

### Read aloud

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

### Acquisition order

1. Provider-supplied structured full text from a trusted official host.
2. Official arXiv HTML for the exact manifestation and revision.
3. A future isolated TeX conversion result (planned, not shipped).
4. Local PDF extraction into a versioned reflow artifact.
5. The original PDF.

The app keeps provenance, source, version, license disclosure, and the original-PDF fallback when available. It
never describes an unsupported conversion as complete.

### arXiv HTML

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

### Offline copies

After a successful load, the app retains the matching SHA-256-verified app-private artifact before it opens the
optional export picker. Export streams a separate shareable copy to the chosen location. Retention is cache-only
and never fetches a possibly different revision.

The retained pool is capped at 120 MiB, three quarters of the 160 MiB cache. A retention request that does not
fit is rejected, and no retained paper is evicted. The UI reports when only the external file was saved. Read
never renders the mutable copy.

### Layout requirements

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
- Stable block and source anchors, selectable text, and exact-hash annotations. Tapping a highlight opens one
  mobile editor for its note or deletion. Note-bearing highlights look different, and their anchor does not change.
  More > Highlights opens the reader at the highlight once, with "Back to reading".
- Offline reopening from the verified cache. Eligible exported versions stay in the bounded offline pool in
  [Offline copies](#offline-copies).
- The original PDF action is always reachable when the file exists.
- Changing spacing or side margins adjusts the existing page and keeps the visible passage anchored when possible.
  If a layout command fails, the reader can reload the verified document.
- A paper starts below the toolbar, so the toolbar does not cover its first line.
- Reader chrome hides on a downward scroll and returns on an upward scroll or a tap. Source and system Back stay
  reachable through native reader actions.

### Original PDF

Search, zoom, page position, validated page jump, exact-file progress, reading sessions, and page bookmarks.

The PDF opens at once from the stored file, and its full SHA-256 check runs in the background. Until that check
passes, reading progress, reading sessions, and bookmarks are not saved, and the saved page is restored only after it
passes. A file that fails the check closes the reader with the invalid-request message, and nothing is saved for it.

Contents lists the PDF's own outline, the bookmark tree in the file's `/Outlines` dictionary, with
nested entries indented under their parents. Entries resolve through direct page destinations, named
destinations, and GoTo actions. The app reads the file itself on a background thread, so the outline
works on every supported Android version. Entries whose destination does not resolve to a page are
listed but disabled. A PDF without an outline says so, and an outline that cannot be read says that
the PDF is unchanged. The app never builds an outline from headings.

On windows at least 840 dp wide, the reader menu's Page layout chooses Single page or Two pages. Two
pages show neighboring pages side by side, paired from page 1 as 1 and 2, then 3 and 4. The current
page is the left page of the spread for progress, the page indicator, bookmarks, and page jumps.
Search and page navigation use the viewer's own layout. The choice persists across launches. Page 1
is not shown alone as a cover.

### Cache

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

## Extension ecosystem

Store signing, APK verification, process isolation, and the install lifecycle are in
[EXTENSIONS.md](EXTENSIONS.md#install-and-update-lifecycle). The app shows installed, available, update, untrusted,
and orphaned states, with these product rules:

- Marketplace lists every release from all trusted stores in one list, with search by extension or store name and a
  Sources or Themes filter. Installs use the same verified queue as Sources. Its Manage stores button opens Sources, where
  stores are added and removed.
- Compatible updates trigger a notification. The app never installs them automatically.
- A missing store entry marks an installed extension as orphaned. The app does not silently disable or uninstall it.
- A signer mismatch is untrusted and cannot be activated.

The provider repository must publish:

- Four independently signed release APKs.
- A signed registry with compatibility, roles, identifiers, sorts, APK URL, SHA-256, size, and signer certificate fingerprint.
- Deterministic parser and request tests, and static analysis.
- An SPDX SBOM, dependency review, secret scanning, and Dependabot updates twice a month.
- A release workflow that updates the registry only after signed APK verification succeeds.

## Library, updates, and backup

- Saving a search result is explicit. Opening a preview does not write to Room.
- Discover keeps the action to clear an active source filter outside the horizontally scrolling row.
- Collections are many-to-many. Deleting a collection never deletes papers.
- Tags are many-to-many labels, separate from collections. A tag name is normalized to Unicode NFC, then trimmed.
  It is 1 to 64 characters, has no control characters, and is unique ignoring case. A paper has at most 50 tags.
  Adding a name that matches an existing tag attaches it. Renaming a tag to another tag's name merges the two.
  Deleting a tag removes it from every paper and never deletes papers.
- Paper details show a Tags section. Edit tags adds a tag by typing a name or choosing one, and removes a tag by
  tapping it again. More > Tags renames and deletes tags, and deleting asks for confirmation.
- Library search matches titles, authors, subjects, identifiers, abstracts, publication years, tag names, and the
  quotes and notes of highlights. A query with several words also matches a phrase across authors, subjects,
  identifiers, or highlight text. Matching ignores case, and the query is trimmed.
- Paper details can copy or share a plain-text citation with available authors, year, title, and primary identifier.
  Sharing attaches no files or notes.
- Saved searches persist the exact provider snapshot and isolate per-provider failures. Refresh reads search settings
  separately from stored results. A citation observation time change alone updates the snapshot without marking the
  result unread.
- Refresh asks each provider for newest results when it lists that sort. Otherwise it asks for the first sort the
  provider lists, in the order relevance, newest, oldest.
- Background refresh is opt-in, network-constrained, and sequential across searches. It notifies only about newly
  unread results. If every attempted provider request fails with a rate limit or temporary unavailability, WorkManager
  schedules one retry after at least 30 minutes. Updates stay enabled.
- Manual and automatic refreshes skip a provider until its latest saved retry deadline across searches. Skipped
  requests change no stored results and do not count as attempts.
- Downloads and extraction are persisted tasks. Cancellation wins commit races, and a late completion cannot overwrite it.
- An interrupted PDF download resumes only when the server returns the same strong ETag or Last-Modified validator and
  the full remaining byte range with a known total size. The request uses `Range` with `If-Range`. An inconsistent range
  or byte count starts a fresh request. A download without a validator never resumes.
- Partial files are removed on success, on user cancellation, and when the response is invalid, too large, or a
  non-retryable HTTP error. Starting any download also removes partial files older than seven days from every paper
  directory, including those of removed papers and failed downloads.
- A downloaded PDF is removed only when it is missing or its size or SHA-256 no longer matches. If the file cannot be
  read, for example because another process holds a lock, the file and its record stay. The app reports that the PDF
  could not be opened, not that it is missing. No new download starts until the file is checked. A worker that rechecks
  a completed download stops after three attempts if the file stays unreadable. The download stays complete.
- Metadata backup is bounded, versioned, and validated. Formats and limits are in [Library transfer](#library-transfer).
- Local PDF import copies and validates content into app-private staging before confirmation. Staging survives process
  recreation.

### Stats

More > Stats shows the library totals and a This week section. The section has one bar for each of the last seven days,
ending today, with the minutes read that day in the device's local time zone, the week's total, and the reading streak.
The streak counts consecutive days with reading, ending today or, when today has none yet, yesterday. The streak line
appears only when the streak is at least one day, and it counts every recorded day, not only the seven shown.

- A reading session adds its duration to its local day in the same transaction as its history entry. A zero-duration
  session adds no day.
- Removing a history entry does not change the minutes already recorded for past days.
- Daily minutes are not part of the metadata or full library backup. Restoring a backup neither creates nor changes them.

### Highlights

More > Highlights lists every saved highlight in the library, newest first by the time it was made. Each entry shows the paper title, the
quote, and the note when one exists. The screen only reads annotations, and it shows "No highlights yet" when none exist.

Tapping an entry opens the paper in the mobile reader at the highlight, using the same return point as other jumps. A
highlight is bound to its exact document hash. When the reader opens a different version, or the highlight is no longer in
the document, the reader says so, does not move the annotation, and leaves the reading position where it was.

## Library transfer

More > Backup holds these formats. Every import shows a preview and changes the library only after confirmation.

### Backup formats

**Metadata backup** holds library metadata, collections, tags, reading state, bookmarks, and annotations. Its existing format
stays supported. Each work lists its tag names. The year-only date field is optional, so the wire version does not change.
A backup without tag data restores with no tags. A restore reuses a tag whose name matches ignoring case. A paper already at
its 50-tag limit keeps its tags, and each restored tag that does not fit is reported as a `tag_limit_reached` restore conflict.
Metadata backup excludes PDFs, readable HTML caches, extension APKs, credentials, and local filesystem paths.

**Full library backup** contains `library.json`, `metadata.backup`, and generated `documents/*.pdf` entries. PDFs are streamed
and checked against their recorded byte length and SHA-256. Restore validates the whole archive before the preview, then commits
metadata and PDF references in one database transaction. Existing local PDFs are kept even when the incoming hash differs. A
stored path whose file no longer exists is repaired from the backup. A path whose existence cannot be determined is kept.
Annotations keep their exact hash and anchors and work only with the matching document. Readable HTML and its assets are
excluded and may need to be fetched again.

Full backups allow at most 1,000 PDFs, 200 MiB per PDF, 512 KiB of manifest data, 10 MiB of metadata, and 2 GiB each of
compressed and expanded archive data. Retained staging ZIPs share a 4 GiB quota. One active extraction can additionally require
up to 2 GiB. A staged restore expires after 24 hours and survives process recreation. Keep enough app-private storage free for
this staging.

Android's document picker selects the destination. A failed write can leave an incomplete file, because the app cannot replace
a document provider's file atomically. Remove it before retrying. Backup archives are not encrypted.

### Bibliographies

BibTeX and RIS exchange titles, authors, canonical DOI, arXiv, PMID, and PMCID identifiers, abstracts, publication dates, and safe
HTTP(S) source links. Exports write paper tags as the BibTeX `keywords` field and as repeated RIS `KW` lines. Imports do not read
keywords. Imports and exports are bounded to 8 MiB and 20,000 records. They transfer no PDFs, annotations, or tags on import.

The BibTeX subset uses literal field values. It does not execute TeX or expand macros, string concatenation, or external resources.
Malformed, conflicting, oversized, or unsupported input fails before import. RIS supports repeated authors, multiline abstracts, and
consistent alternate title and date fields. RIS fields that the import does not read may repeat and are ignored. RIS dates may use
the `YYYY/MM/DD/other` form with empty trailing parts. A leading UTF-8 byte order mark is ignored. RIS export joins a title or
author name that contains line breaks into one line. A round trip does not preserve unknown fields.

Exact canonical aliases determine matches. Similar titles never merge automatically. Records whose aliases refer to multiple
existing works are skipped. Records without scholarly identifiers get a stable local import identity, so re-importing creates no
copy. Imports recheck identity at confirmation and process records one at a time. A failure after partial progress reports that
state and can be retried.

Full publication dates and year-only values are preserved. A month without a day is reduced to its known year with a preview
warning, because the domain does not store month-only dates. No missing date component is invented.

### Notes

Markdown export includes annotated papers, note text, exact quotes, canonical identifiers, document SHA-256, block and offset anchors,
page numbers when known, and surrounding quote context. Text is escaped as literal blocks. It is a read-only export, not a note-import
or cross-revision re-anchoring format.

The destination picker follows [Android document access](https://developer.android.com/training/data-storage/shared/documents-files).
The BibTeX subset follows the [BibTeX documentation](https://mirror.math.princeton.edu/pub/CTAN/biblio/bibtex/base/btxdoc.pdf) only
where stated above. ZIP extraction uses bounded generated paths in a private empty directory, per
[Android's ZIP path traversal guidance](https://developer.android.com/privacy-and-security/risks/zip-path-traversal).

## Accessibility and UX acceptance

- Every interactive element has a 48 dp minimum target that extends beyond its visible border.
- Navigation stays usable at 130% system font scale without label collisions or unexpected wrapping. At very large
  scales, primary navigation keeps its five targets and shows concise icons with full accessibility labels.
- State is never shown by color alone.
- Loading, empty, offline, rate-limited, invalid, permission, cancelled, and unavailable states use explicit copy in each
  shipped language, with a relevant recovery action.
- Search is reachable from every root destination without a fragile bottom-item hitbox.

## Release acceptance

A release candidate is not product-ready until all of these pass:

- Host unit tests, lint, assemble, Semgrep, CodeQL, dependency review, a CycloneDX SBOM of the release runtime classpath,
  release signing, and build provenance and SBOM attestations.
- External provider fixture tests, lint, signed APK and registry verification, and SBOM generation.
- Connected UI tests on a declared emulator or API level, without wiping the existing device.
- A real API audit for Semantic Scholar, Crossref, arXiv, and Europe PMC, with rate-limit-safe requests.
- Install, update, cancel, failure, orphaned, and untrusted extension flows through Android PackageInstaller.
- A download and mobile-reader audit of at least `arXiv:2501.04510` and `arXiv:1706.03762`.
- A copy audit of the English and Vietnamese UI resources, an accessibility scan, a dark and light theme review, and a
  navigation hit-target audit.
- Public repositories, CI, Dependabot, LICENSE and NOTICE, README screenshots, a tagged APK release, and reproducible handoff notes.

Document known limitations and surface them honestly in the UI. A stub, mock provider, unchecked APK, placeholder reader, or
passing screenshot alone does not satisfy this contract. Report vulnerabilities through [`SECURITY.md`](../SECURITY.md).
Attributions are in [`THIRD_PARTY_NOTICES.md`](../THIRD_PARTY_NOTICES.md).

## Planned and deferred

Nothing in this section ships. Deferred behavior stays explicit in the UI and in typed failures. The app never invents paper
text, licenses, successful installs, or provider data.

### Non-goals for 1.0

- Silent, privileged, root, or Shizuku extension installation.
- Loading third-party DEX, JAR, or JavaScript in the host process.
- Rendering arbitrary remote HTML or compiling untrusted TeX in the app process.
- Cloud-only paper parsing, fabricated extracted text, or inferred content licenses.
- Fuzzy automatic merging based only on title or authors.
- Full collaboration, social features, or hosted sync.

### Deferred features

- Text highlights in the original PDF viewer, until the PDF renderer exposes a stable selection or source-map contract.
- Page 1 alone as a cover in two-page spreads, until the PDF viewer exposes a layout hook. The viewer 1.0.0-beta01 pairs
  pages from page 1 and offers no public way to change that.
- Provider API keys, if later supported. They would use Android-protected storage and never enter backups.
- Isolated TeX conversion and PDF reflow extraction beyond the verified arXiv HTML path.
- OCR and cross-revision annotation re-anchoring.
- Publisher signing-key rotation and a public extension review and moderation process.
- Automatic backup or sync, and user-selectable storage locations.
- Background playback and a media session for read aloud.

### Planned topic classification service

Topic classification on Cloudflare will run as an independent service with its own deployment and release cycle. PaperReader
may request a topic suggestion through an optional API when on-device classification is inconclusive. The Android app will
generate covers and store results locally, so browsing and reading work without the service.

## Primary references

- [Android Compose SearchBar guidance](https://developer.android.com/develop/ui/compose/components/search-bar)
- [arXiv API user manual](https://info.arxiv.org/help/api/user-manual.html)
- [arXiv HTML availability](https://info.arxiv.org/about/reports/2023_arXiv_annual_report.pdf)
- [Semantic Scholar Academic Graph API](https://api.semanticscholar.org/api-docs/graph)
- [Crossref REST API](https://www.crossref.org/documentation/retrieve-metadata/rest-api/)
- [Europe PMC REST API](https://europepmc.org/RestfulWebService)
- [Android PackageInstaller](https://developer.android.com/reference/android/content/pm/PackageInstaller)
- [Android app signing](https://developer.android.com/studio/publish/app-signing)
