# PaperReader product specification

Status: pre-1.0 product contract for the host. The implemented-features table is the release scope;
nothing under [Planned and deferred](#planned-and-deferred) ships or may appear as available in the
UI or README. Update this file when scope, provider roles, identity, reader behavior, persistence, or
release requirements change.

## Product statement

PaperReader is an Android paper library and mobile-first reader. It finds scholarly work from
installable providers, keeps each original publication with its provenance, and turns supported papers
into a readable phone layout. Lossy conversion is never presented as exact.

## Implemented features

Providers install separately. A provider is unavailable until its signed extension is installed.

| Area | Implemented behavior |
| --- | --- |
| Discovery | Semantic Scholar, arXiv, and Europe PMC free-text search; Crossref exact DOI enrichment; exact-identifier routing; citation-aware ranking; references and citing papers from a citation graph source; open-access PDF lookup by exact DOI or PMID from enabled content sources, never by title. |
| Google handoff | Hardened in-app `site:arxiv.org/abs` search. `/abs/`, `/html/`, or `/pdf/` URLs resolve to an exact arXiv ID and version. |
| Library | Room-backed papers, versions, and files; list and grid layouts; collections; tags; reading status; history; bookmarks; annotations; saved searches; update snapshots; downloads; local PDF import; metadata and PDF backup; BibTeX and RIS exchange; Markdown notes export. |
| Mobile reader | Verified arXiv HTML cache; bounded offline artifacts; sanitization; offline WebView rendering; table of contents; in-document search; a return to the reading position after citation, contents, section-step, and highlight jumps; text and layout controls; figures; MathML; horizontal table scrolling; read aloud with the on-device text-to-speech engine. |
| Paper files | Per-version PDF download and readable HTML export from Paper Detail. Opening Paper Detail looks up an open-access PDF for a provider-sourced saved paper without an `https` PDF, from its identifiers. Papers imported from a local PDF or a bibliography file are never looked up on open. A lookup that finds nothing is not repeated until the app restarts, and a failed lookup is retried on the next open. Find open-access PDF runs on demand and retries at any time. A found PDF is saved as a new manifestation beside the existing ones, with the license the source returned or none. After export, the exact verified artifact that Read uses is retained when possible. |
| Original documents | Bounded PDF download; in-app PDF reader with search, page navigation, progress, bookmarks, a Contents outline, and a two-page layout on wide windows. |
| Extensions | Separate source and theme APKs over versioned AIDL; signed stores; package verification; user-confirmed PackageInstaller flows; update, orphaned, and untrusted states; community discovery. |
| Appearance and access | English and Vietnamese UI in `values/` and `values-vi/`; App language under Appearance, with Default following the system; Warm paper default preset; Neobrutalism preset; five built-in color themes; complete community themes; System, Light, and Dark mode; adaptive navigation; 48 dp semantic touch targets. |
| Privacy and safety | Local-first metadata and reading state; no analytics or advertising SDK; bounded network access; sanitized remote HTML; provenance and license retention; exact-document annotation anchors. |

## Information architecture

### Navigation

Root destinations are Library, Search, Updates, History, and More. More groups settings into branches
rather than one long page: Appearance, Collections, Tags, Reading & imports, Updates & notifications,
Data & backup, Sources & extensions, Download queue, and About.

Root titles are large, left aligned, and near the top safe area, with no decorative divider. Bottom
navigation outlines align with the content grid.

### More and Settings

More and Settings are plain text lists. Section headings are unframed. Each group of rows sits in one
card, separated by dividers. A row has a title, an optional supporting line, and a trailing chevron,
and no leading icon.

- The More hub lists Personalize, Reading, Data and sources, and App, then Settings, About, and Help.
- A supporting line appears only when it reports state or a value, such as the selected theme, On or
  Off, or a count. Descriptive text is not shown.
- Settings rows keep their descriptions as search terms, so "restore" finds Data and backup.

### App language

App language is the first row of More > Appearance, and its supporting line names the current choice.
The list starts with Default, which follows the system language, then lists every locale generated from
the `values-<tag>/` folders. Each locale shows its own name, with its name in the current language
underneath. Choosing a row applies it at once. Dates, times, relative times, and file sizes follow the
app language. Machine-readable exports such as BibTeX, RIS, and backups do not change with it.

### Visual preset

Appearance controls the visual preset and System, Light, or Dark mode independently.

Warm paper is the default preset. Its neutrals are warm and low in chroma, so color belongs to
content. Research-field colors are planned: the mapping below exists, but no screen uses it yet.

- Neutrals are defined in OKLCH and converted to sRGB by `ui/theme/Oklch.kt`. Light paper is
  `oklch(97.5% .012 85)` with ink `oklch(26% .02 55)`; dark paper is `oklch(20.5% .012 60)` with ink
  `oklch(94% .01 85)`.
- Selected chips and the primary action use an ink fill with paper-colored text. Raised surfaces,
  not outlines, separate controls from the page.
- Corners are 14 dp. Screens use 24 dp side margins and 32 dp between sections.
- Paper titles use Fraunces. Interface text, including large figures such as Stats totals, uses
  Figtree.
- `ui/model/ResearchField.kt` maps arXiv categories and subject names to ten research fields, each
  with one hue. A paper without a known subject has no field color; the app never guesses one.
- Each field hue yields a container, its text, a progress track, and a label, all checked for 4.5:1
  contrast in both modes by `OklchTest`.
- The reader uses the `reader_warm_*` color resources, checked by `PaperThemeContrastTest`.

The built-in Neobrutalism preset is a flat, warm paper variant modeled on the color roles of the
[codex-resets.com](https://codex-resets.com/) palette. It has no offset shadows.

- Corners are 12 dp. Outlines are 2 dp.
- Text is DM Sans at its 14 pt optical size. The variable font defaults to the 9 pt caption design.
  Body weight is 500, and headings are 700.
- Orange marks the main call to action, such as Read. It also marks in-progress or new states, such as
  a paper being read, a running download, or unread saved-search results. Orange text is always ink.
- Sun yellow marks selected navigation items, filters, and segmented choices. It is also the text
  highlight.
- Sky blue marks informational badges, such as unread papers and highlight counts.
- Accents too light to read as text fall back to ink for labels, icons, progress, and Material focus
  outlines.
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

`app/src/test/kotlin/dev/paperreader/app/ui/theme/PaperThemeContrastTest.kt` enforces WCAG AA in both
modes: 4.5:1 for text and 3:1 for component outlines. It covers the Compose tokens and the reader's
`reader_neo_*` color resources.

Five more built-in color themes (ocean, forest, violet, rose, and sunset) add accents. A theme extension
supplies a complete semantic icon set with its declarative tokens. The built-in Neobrutalism type scale
never overrides community typography. The legacy `DOODLE` decoration stays readable for binary
compatibility, but it is not a built-in preset. Empty-state headlines are unframed and use an
accessible accent.

### Library and paper views

- Tapping a saved paper opens it for reading: the mobile arXiv version when one exists, otherwise the
  downloaded PDF. A paper with neither opens Paper details. Each card has a Paper details button, and a
  long press also opens Paper details. History and Updates open saved papers the same way.
- Grid cards wrap full titles, omit authors, and use one compact state row with no reserved empty rows.
- List cards show at most two authors and a compact remainder count. Reading-status filters show counts.
- The Downloaded filter shows papers with a stored local PDF, so they can be read offline.
- The tag chips filter the library to papers that have any selected tag. Tag filters combine with the
  status, collection, and search filters. Tags listed in the chips are those attached to saved papers.
- While browsing the whole library with two or more papers, a Continue reading card above the list
  resumes the most recently read paper that is in progress and not finished. Searching or filtering
  hides it.
- The Recently read sort orders papers by their last reading-state change. Papers never opened and
  still unread come last, newest saved first.
- When no saved paper matches, one action clears the query, status, collection, and tag filters. The sort
  order and layout stay unchanged.
- Back closes library search.
- List and grid keep the first visible paper when the layout changes. Filtering has its own scroll
  position, so clearing the last filter returns to the unfiltered list.
- Paper Detail keeps DOI and license labels explicit, without turning metadata into status badges.
- Root tabs restore their state, including the submitted search and scroll position.
- A zero-percent reading state reserves no space for a progress bar.

### Download queue

The Download queue has a predictable back action. It groups queued and running work, failed and
cancelled work, and succeeded work. An aggregate indicator shows active progress. Each task shows its
own progress and state. Open, cancel, retry, and remove depend on task state.

## Domain model

### PaperWork

The intellectual work: canonical identifiers, title, authors, abstract, subjects, publication date or
year-only value, and provider observations. A known year never implies January 1.

### PaperManifestation

A concrete representation or revision: provider, upstream version, source URL, content kind, access,
license statement, acquisition time, and original-PDF locator.

### LocalArtifact

An app-private original PDF or generated readable artifact, with exact SHA-256, byte size, format,
generator and sanitizer version, provenance, and creation time.

### Identity rules

- Normalize DOI, modern and legacy arXiv identifiers and revisions, PMID, and PMCID.
- Merge automatically only when two records share an exact canonical identifier.
- Keep provider-specific IDs scoped to their authority.
- Preserve distinct arXiv manifestations and exact revisions.
- Treat similar titles as review candidates, never as merge proof.
- Keep citation counts as timestamped provider observations. Never overwrite canonical metadata.

Room is the local source of truth. Schema changes increment the version, export the schema, and add a
migration test. Multi-table mutations and identity merges are transactional.

## Provider model

Providers are Android APKs from a separate repository. Each declares one or more roles:

- `SEARCH_ENGINE`: unstructured discovery and ranked result pages.
- `CONTENT_SOURCE`: search or lookup plus a concrete readable or downloadable manifestation.
- `METADATA_ENGINE`: identifier-bound enrichment only.

Official defaults:

| Extension | Roles | Routing policy |
| --- | --- | --- |
| Semantic Scholar | Search engine | Default free-text discovery, citation observations, and the citation graph |
| Crossref | Metadata engine | Exact normalized DOI only; never fuzzy discovery |
| arXiv | Content source | Phrase-aware title search plus exact identifier and version lookup, and manifestations |
| Europe PMC | Content source | Biomedical discovery, DOI, PMID, and PMCID lookup, and manifestations |

Each extension ships its own package, version, signed APK, release notes, and registry record from
[`PaperReader-sources`](https://github.com/ImAno177/PaperReader-sources), so a provider upgrade needs no
host rebuild. Semantic Scholar is the preferred natural-language engine; arXiv and Europe PMC also
answer discovery, so search still works when it is rate-limited or unavailable.

### Federated search

- Identifier routing, `DISCOVERY` selection, and the ranking order are defined in
  [Provider roles](ARCHITECTURE.md#provider-roles). Metadata-only engines serve exact identifiers only.
- Results cluster only on exact canonical aliases and keep provider alternatives.
- Search keeps the eight most recent queries. The `All sources` and `Has results` filters show at most
  five matching recent-query rows.
- Each provider reports loading, success, and failure, with a retry action. One provider's failure
  never stops or hides another's results.
- A result card opens the same metadata preview that Library uses. Save or Open stays pinned below the
  scrolling preview. Provider record aliases remain in the result and are not repeated in the preview.

### Citation graph

A source that declares `citation_graph` lists a paper's references and the papers that cite it.
Paper details show a Citations section with References and Cited by only while such a source is
installed and enabled. When several are, the search engine is used.

- The host names the paper by that source's record ID when the saved paper has one, otherwise by its
  DOI, arXiv ID, PMID, or PMCID, in that order. A paper with none of them says so and makes no request.
- Each list loads 20 papers at a time and shows the source. Load more asks for the next page.
- A result opens the same preview as Search, with Save or Open. Opening a list writes nothing to Room.
- Rate-limited, unavailable, and invalid responses show the source name and a Retry action. An empty
  list says the source has no records for the paper.

### Google-to-arXiv handoff

When installed providers return no match, Search may open a Google query limited to arXiv inside
PaperReader. Selecting an arXiv result closes the web surface and imports the exact identifier
through the installed arXiv source. The WebView's isolation, navigation limits, and JavaScript use
are defined in [Provider roles](ARCHITECTURE.md#provider-roles); it also blocks mixed content. The
app never embeds an API key, bypasses Google's anti-abuse challenge, or treats snippets as paper
metadata.

### Network policy

Treat all remote content as hostile. Use official HTTPS APIs, with an honest User-Agent and a contact where required. Bound request time,
body size, concurrency, redirects, and retries. Model offline, rate-limited, unavailable, and invalid
responses as typed outcomes. Respect `Retry-After`. Never retry a cancellation, and never create a
request storm.

## Mobile reader

The reader is the primary product surface. The PDF viewer remains the fidelity fallback.

The mobile reader's overflow menu marks a saved paper as finished, or back to reading, without
leaving the reader. Saving reading progress keeps a finished paper finished.

Tapping a raster figure in the mobile reader opens it full screen on a white background, so
transparent figures keep their original contrast in dark mode. Pinch and double tap zoom up to six
times; Back or the 48dp close button returns to the same reading position. Figures that cannot be
decoded as raster images, such as SVG, keep the normal tap behavior.

The mobile reader's overflow menu starts Listen, which reads the paper aloud with the Android
`TextToSpeech` engine on the device. No network request and no extra dependency are involved.
Reading starts at the first paragraph at or below the top of the screen and continues paragraph by
paragraph to the end of the paper. Each spoken paragraph scrolls into view, and a thin accent bar in
the left margin marks it until listening stops; the bar does not change the layout. A control bar offers
Pause or Resume and Stop, and the menu item changes to Stop listening. The bar's speed button cycles
the speech rate through 0.75×, 1×, 1.25×, 1.5×, and 2×. The rate is kept across reader sessions, and a
change takes effect from the current paragraph while speaking. A long press on the speed button opens
the system text-to-speech settings, where the voice and engine are chosen. Back stops listening before it
leaves the reader. Short inline math reads as its MathML symbols. Display math, and inline math longer
than 24 characters, reads as the word "equation". TeX source, including LaTeXML `alttext`, is never
read. Paragraph text is read from the rendered document only. Apart from that mark, the reader does
not modify the document for playback. A contents, section, figure, citation, or annotation jump while listening restarts
reading from the new position; if listening was paused, it stays paused there. Back to reading
stops listening. Speech stops when the reader stops or leaves the foreground. Background
playback and a media session are not supported; they are deferred.

The text-selection menu in the mobile reader has Share quote beside Highlight. It shares the selected
passage in quotation marks through the Android share sheet as plain text, followed by a citation line
with the paper title, its first three authors (then "et al."), the publication year, and a DOI or arXiv
link. Each part appears only when the paper record has it, so missing metadata is omitted rather than
filled in. The quote is trimmed, its whitespace is collapsed, and it is capped at 2,000 characters
with an ellipsis. The reader makes no network request to build the share.

### Acquisition order

1. Provider-supplied structured full text from a trusted official host.
2. Official arXiv HTML for the exact manifestation and revision.
3. A future isolated TeX conversion result (planned, not shipped).
4. Local PDF extraction into a versioned reflow artifact.
5. The original PDF.

The app keeps provenance, source, version, license disclosure, and the original-PDF fallback when
available. It never describes an unsupported conversion as complete.

### arXiv HTML

For an arXiv manifestation, resolve the exact `/html/{id}vN` document. Fetch only trusted arXiv hosts,
with byte, time, and concurrency limits. Sanitize before storage: remove executable markup and unsafe
URLs, and keep headings, paragraphs, lists, tables, citations, MathML, and same-document figures.

The document lane stores opaque asset references. A separate bounded asset lane validates and stores
each raster file or strictly allowlisted SVG file on its own. The referenced-asset path has no
image-count limit. Per-asset byte limits, SVG complexity checks, and a global asset-cache quota are the
safety controls. The offline renderer serves only validated local assets and makes no network request.

Transient throttling or unavailability gets bounded backoff retries. Persistent failures publish a
caption-preserving unavailable-figure warning. The asset manifest is bounded at 256 KiB, which limits
metadata size without capping the figure count. Strictly sanitized SVG may keep embedded raster data
images, but never scripts or external references.

Store the body and asset metadata app-private, with the sanitizer version and SHA-256 integrity checks.

### Offline copies

After a successful load, the app retains the matching SHA-256-verified app-private artifact before it
opens the optional export picker. Export streams a separate shareable copy to the chosen location.
Retention is cache-only and never fetches a possibly different source revision.

The retained pool is capped at 120 MiB. A new retention request is rejected rather than evicting a
retained paper. The UI reports when only the external file was saved. Read never renders the mutable
copy.

### Renderer

The renderer is a non-exported, network-blocked WebView with a deny-by-default CSP. JavaScript is off
except for short, app-owned commands for bounded find, selection, highlights, navigation, and layout
changes. It turns off again after each command.

Changing spacing or side margins adjusts the existing page and keeps the visible passage anchored when
possible. If a layout command fails, the reader can reload the verified document.

Reader chrome hides on a downward scroll and returns on an upward scroll or a tap. Source and system
Back stay reachable through native reader actions.

### Layout requirements

The layout must provide:

- Responsive single-column typography and reversible 85 to 200% text size.
- A native table of contents and a find bar, reachable without scrolling to the top.
- Figures and tables in the overflow menu lists every captioned top-level figure and table by its
  caption, read as plain text without MathML annotations. Choosing one is a jump with "Back to
  reading".
- Previous section and Next section in the overflow menu step through the table of contents from the
  section at the top of the screen. A step is a jump, so "Back to reading" returns to where the
  steps started.
- Scrollable wide tables and math, and responsive figures.
- Two-column author metadata at phone widths. Long names and affiliations wrap inside each column, and
  long author details collapse in the rendered presentation. Cached content, exported content, document
  hashes, and annotation anchors stay unchanged.
- Tapping an inline citation opens a Reference sheet with the bibliography entry as plain text, so the
  reading position does not move. "Go to reference" jumps to the entry; an entry the reader cannot
  read jumps directly.
- Inline links in the reader body, including citation markers, footnote marks, and cross-references,
  accept taps in a margin of 11 CSS px around their glyphs. The margin is padding offset by a negative
  margin, so text layout, link appearance, and the focus outline stay the same. Highlights are not
  enlarged.
- Citation jumps with a visible, full-width "Back to reading" action. Every successful jump records its
  origin on a stack of up to 20 positions, and the toolbar and system Back return one position at a
  time, most recent first, before leaving the reader. The action stays visible while positions remain.
  The stack survives recreation with its progressions. An in-page link to a figure, table, equation,
  or section is a jump too, so it records its origin and offers "Back to reading".
- Stable block and source anchors, selectable text, and exact-hash annotations. Tapping a rendered
  highlight opens one mobile editor for its optional note or deletion. Note-bearing highlights look
  different, and their anchor does not change. Entries in More > Highlights open the reader at the
  highlight once, with the "Back to reading" action.
- Offline reopening from the verified cache. Eligible exported versions stay in the bounded offline pool.
- The original PDF action, always reachable when the file exists.

### Original PDF

The original viewer supports search, zoom, page position, validated page jump, exact-file progress,
reading sessions, and page bookmarks.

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

Cache keys include manifestation and version, source URL, extractor and sanitizer version, and content
hash. Writes are atomic and integrity-checked before reuse.

Eviction removes whole least-recently-used artifact groups. It never removes library metadata,
annotations, or the user's original PDF. A failed cache publication does not discard the verified
in-memory document.

Paper Detail shows, for each manifestation, whether the HTML is ordinary cached, explicitly retained
offline, or unavailable, separately from the original PDF. Inspecting readiness validates local
artifacts without fetching, retaining, deleting, or refreshing their least-recently-used timestamps.

## Extension ecosystem

Store signing, APK verification, process isolation, and the install lifecycle are defined in
[EXTENSIONS.md](EXTENSIONS.md#install-and-update-lifecycle). PaperReader shows installed, available,
update, untrusted, and orphaned states, with these product rules:

- Compatible updates trigger a notification. The app never installs them automatically.
- A missing store entry marks an installed extension as orphaned. The app does not silently disable or
  uninstall it.
- A signer mismatch is untrusted and cannot be activated.

The provider repository must publish:

- Four independently signed release APKs.
- A signed registry with compatibility, roles, identifiers, sorts, APK URL, SHA-256, size, and signer
  certificate fingerprint.
- Deterministic parser and request tests, and static analysis.
- An SPDX SBOM, dependency review, secret scanning, and Dependabot updates twice a month.
- A release workflow that updates the registry only after signed APK verification succeeds.

## Library, updates, and backup

- Saving a search result is explicit. Opening a preview does not write to Room.
- Discover keeps the action to clear an active source filter outside the horizontally scrolling row.
- Collections are many-to-many. Deleting a collection never deletes papers.
- Tags are many-to-many labels that are separate from collections. A tag name is normalized to Unicode
  NFC, then trimmed. It is 1 to 64 characters, has no control characters, and is unique ignoring case. A paper has at most 50
  tags. Adding a name that matches an existing tag attaches that tag. Renaming a tag to the name of
  another tag merges the two. Deleting a tag removes it from every paper and never deletes papers.
- Paper details show a Tags section. Edit tags adds a tag by typing a name or choosing an existing tag,
  and removes a tag by tapping it again. More > Tags renames and deletes tags, and deleting asks for
  confirmation first.
- Library search matches titles, authors, subjects, identifiers, abstracts, publication years, tag
  names, and the quotes and notes of a paper's highlights. Text matching ignores case, and the query is
  trimmed.
- Paper details can copy or share a plain-text citation with available authors, publication year,
  title, and primary identifier. Sharing opens the Android chooser without attaching files or notes.
- Saved searches persist the exact provider snapshot and isolate per-provider failures. Refresh reads
  search settings separately from stored results. A citation observation time change alone updates the
  snapshot without marking the result unread.
- Refresh asks each provider for newest results when it lists that sort, and otherwise for the first
  sort it lists, in the order relevance, newest, oldest.
- Background refresh is opt-in, network-constrained, and sequential across searches. It notifies only
  about newly unread results. If every attempted provider request fails with a rate limit or temporary
  unavailability, WorkManager schedules one retry after at least 30 minutes, while updates stay enabled.
- Manual and automatic refreshes skip a provider until its latest saved retry deadline across searches.
  Skipped requests change no stored results and do not count as attempts.
- Downloads and extraction are persisted tasks. Cancellation wins commit races, and a late completion
  cannot overwrite it.
- An interrupted PDF download resumes from the received bytes only when the server returns the same
  strong ETag or Last-Modified validator and the full remaining byte range with a known total size.
  The request uses `Range` with `If-Range`. An inconsistent range or byte count triggers a fresh
  request. A download without a validator never resumes.
- Partial files are removed on success, on user cancellation, and when the response is invalid, too
  large, or a non-retryable HTTP error. Starting any download also removes partial files older than seven
  days from every paper directory, including those of removed papers and failed downloads.
- A downloaded PDF is removed only when it is missing or its size or SHA-256 no longer matches. If the
  file cannot be read, for example because another process holds a lock, the file and its record stay.
  The PDF does not open, and no new download starts until the file is checked. The app reports that the
  PDF could not be opened, not that it is missing. When a worker rechecks a completed download,
  it stops after three attempts if the file remains unreadable. The download stays complete.
- Metadata backup is bounded, versioned, and validated. Formats and limits are in
  [Library transfer](#library-transfer).
- Local PDF import copies and validates content into app-private staging before confirmation. Staging
  survives process recreation.

### Stats

More > Stats shows the library totals and a This week section. The section has one bar for each of
the last seven days, ending today, with the minutes read on that day in the device's local time zone,
the total for the week, and the reading streak. The streak counts consecutive days with reading,
ending today or, when today has no reading yet, yesterday. The streak line appears only when the
streak is at least one day, and it counts every recorded day, not only the seven shown.

- Each reading session adds its duration to the local day on which it was recorded, in the same
  transaction as its history entry. A session with zero duration adds no day.
- Removing a history entry does not change the minutes already recorded for past days.
- Daily minutes are not part of the metadata backup or the full library backup. Restoring a backup
  neither creates nor changes them.

### Highlights

More > Highlights lists every saved highlight in the library, newest first by the time it was made.
Each entry shows the paper title, the highlighted quote, and the note when one exists. The screen
only reads annotations, and it shows "No highlights yet" when none exist.

Tapping an entry opens the paper in the mobile reader and jumps to the highlight. The jump uses the
same return point as other reader jumps, so "Back to reading" returns to the previous position. A
highlight is bound to its exact document hash. When the reader opens a different version, or the
highlight is no longer in the document, the reader says the highlight is not in the current document,
does not move the annotation, and leaves the reading position where it was.

### Library transfer

More > Backup holds these formats. Every import shows a preview and changes the library only after
confirmation.

#### Backup formats

Metadata backup holds library metadata, collections, tags, reading state, bookmarks, and annotations,
and its existing format stays supported. Each work lists its tag names. A backup without tag data
restores with no tags. A restore reuses an existing tag whose name matches ignoring case. A paper
already at 50 tags keeps its tags, and each restored tag that does not fit is reported as a
`tag_limit_reached` restore conflict instead of being added. It excludes PDFs, readable HTML caches, extension APKs,
credentials, and local filesystem paths.

Full library backup contains `library.json`, `metadata.backup`, and generated `documents/*.pdf`
entries. PDFs are streamed and checked against their recorded byte length and SHA-256. Restore
validates the entire archive before showing a preview, then commits metadata and PDF references in
one database transaction. Existing local PDFs are kept even when the incoming hash differs. A stored
path whose file no longer exists is repaired from the backup; a path whose existence cannot be
determined is kept. Annotations keep their exact hash and anchors and work only with the matching
document. Readable HTML and its assets are excluded and may need to be fetched again.

Full backups allow at most 1,000 PDFs, 200 MiB per PDF, 512 KiB of manifest data, 10 MiB of metadata,
and 2 GiB each of compressed and expanded archive data. Retained staging ZIPs share a 4 GiB quota;
one active extraction can additionally require up to 2 GiB. A staged restore expires after 24 hours
and survives process recreation. Keep enough app-private storage free for this staging.

Android's document picker selects the destination. A failed write may leave an incomplete file,
because the app cannot replace a document provider's file atomically; remove it before retrying.
Backup archives are not encrypted.

#### Bibliographies

BibTeX and RIS exchange titles, authors, canonical DOI/arXiv/PMID/PMCID identifiers, abstracts,
publication dates, and safe HTTP(S) source links. Exports write paper tags as the BibTeX `keywords`
field and as repeated RIS `KW` lines. Imports do not read keywords. Imports and exports are bounded to
8 MiB and 20,000 records. These are metadata exchanges; they do not transfer PDFs, annotations, or tags
on import.

The supported BibTeX subset uses literal field values. It does not execute TeX or expand macros,
string concatenation, or external resources. Malformed, conflicting, oversized, or unsupported input
fails before import. RIS supports repeated authors, multiline abstracts, and consistent alternate
title/date fields. Unknown fields are not preserved by a round trip.

Exact canonical aliases determine matches. Similar titles never cause an automatic merge; records
whose aliases refer to multiple existing works are skipped. Records without scholarly identifiers
receive a stable local import identity, so importing the same record again does not create a copy.
Imports recheck identity at confirmation and process records individually; a failure after partial
progress reports that state and can be retried.

Full publication dates and year-only values are preserved. A month without a day is reduced to its
known year with a preview warning because the domain does not store month-only dates. No missing
date component is invented.

#### Notes

Markdown export includes annotated papers, note text, exact quotes, canonical identifiers, document
SHA-256, block/offset anchors, page numbers when known, and surrounding quote context. Text is escaped
as literal blocks. It is a read-only export, not a note-import or cross-revision re-anchoring format.

The destination picker follows [Android document access](https://developer.android.com/training/data-storage/shared/documents-files).
The BibTeX subset follows the [BibTeX documentation](https://mirror.math.princeton.edu/pub/CTAN/biblio/bibtex/base/btxdoc.pdf)
only where stated above. ZIP extraction uses bounded generated paths in a private empty directory, per
[Android's ZIP path traversal guidance](https://developer.android.com/privacy-and-security/risks/zip-path-traversal).

## Accessibility and UX acceptance

- Every interactive element has a 48 dp minimum target that extends beyond its visible border.
- Navigation stays usable at 130% system font scale without label collisions or unexpected wrapping. At
  very large text scales, primary navigation keeps its five targets and shows concise icons with full
  accessibility labels instead of clipped text.
- State is never shown by color alone.
- Loading, empty, offline, rate-limited, invalid, permission, cancelled, and unavailable states use
  explicit copy in each shipped language with a relevant recovery action.
- Search is reachable from every root destination without a fragile bottom-item hitbox.

## Release acceptance

A release candidate is not product-ready until all of these pass:

- Host unit tests, lint, assemble, dependency review, SBOM generation, and release signing.
- External provider fixture tests, lint, signed APK and registry verification, and SBOM generation.
- Connected UI tests on a declared emulator or API level, without wiping the existing device.
- A real API audit for Semantic Scholar, Crossref, arXiv, and Europe PMC, with rate-limit-safe requests.
- Install, update, cancel, failure, orphaned, and untrusted extension flows through Android PackageInstaller.
- A download and mobile-reader audit of at least `arXiv:2501.04510` and `arXiv:1706.03762`.
- A copy audit of the English and Vietnamese UI resources, accessibility scan, dark and light theme review, and navigation hit-target audit.
- Public repositories, CI, Dependabot, LICENSE and NOTICE, README screenshots, a tagged APK release, and
  reproducible handoff notes.

Document known limitations and surface them honestly in the UI. A stub, mock provider, unchecked
APK, placeholder reader, or passing screenshot alone does not
satisfy this contract. Report vulnerabilities through [`SECURITY.md`](../SECURITY.md); attributions are
in [`THIRD_PARTY_NOTICES.md`](../THIRD_PARTY_NOTICES.md).

## Planned and deferred

Nothing in this section ships. Deferred behavior stays explicit in the UI and in typed failures. The app
never invents paper text, licenses, successful installs, or provider data.

### Non-goals for 1.0

- Silent, privileged, root, or Shizuku extension installation.
- Loading third-party DEX, JAR, or JavaScript in the host process.
- Rendering arbitrary remote HTML or compiling untrusted TeX in the app process.
- Cloud-only paper parsing, fabricated extracted text, or inferred content licenses.
- Fuzzy automatic merging based only on title or authors.
- Full collaboration, social features, or hosted sync.

### Deferred features

- Text highlights in the original PDF viewer, until the PDF renderer exposes a stable selection or
  source-map contract.
- Page 1 alone as a cover in two-page spreads, until the PDF viewer exposes a layout hook. The viewer
  1.0.0-beta01 pairs pages from page 1 and offers no public way to change that.
- Provider API keys, if later supported. They would use Android-protected storage and never enter
  backups.
- Isolated TeX conversion and PDF reflow extraction beyond the verified arXiv HTML path.
- OCR and cross-revision annotation re-anchoring.
- Publisher signing-key rotation and a public extension review and moderation process.
- Automatic backup or sync, and user-selectable storage locations.

### Planned topic classification service

Topic classification on Cloudflare will run as an independent service with its own deployment and
release cycle. PaperReader may request a topic suggestion through an optional API when on-device
classification is inconclusive. The Android app will generate covers and store results locally so
that browsing and reading work without the service.

## Primary references

- [Android Compose SearchBar guidance](https://developer.android.com/develop/ui/compose/components/search-bar)
- [arXiv API user manual](https://info.arxiv.org/help/api/user-manual.html)
- [arXiv HTML availability](https://info.arxiv.org/about/reports/2023_arXiv_annual_report.pdf)
- [Semantic Scholar Academic Graph API](https://api.semanticscholar.org/api-docs/graph)
- [Crossref REST API](https://www.crossref.org/documentation/retrieve-metadata/rest-api/)
- [Europe PMC REST API](https://europepmc.org/RestfulWebService)
- [Android PackageInstaller](https://developer.android.com/reference/android/content/pm/PackageInstaller)
- [Android app signing](https://developer.android.com/studio/publish/app-signing)
