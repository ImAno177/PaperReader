# PaperReader product specification

Status: pre-1.0 product contract. This file describes the host behavior implemented on the current
branch. Update it when product scope, provider roles, identity, reader behavior, persistence, or
release requirements change.

## Product statement

PaperReader is an Android paper library and mobile-first reader. It finds scholarly work from
installable providers, preserves the original publication and provenance, and turns supported papers
into a readable, navigable layout for a phone without pretending that lossy conversion is exact.

## Current feature set

The following behavior is implemented in the host. Provider implementations are installed separately
and may be unavailable until the corresponding signed extension is installed.

| Area | Implemented behavior |
| --- | --- |
| Discovery | Semantic Scholar, arXiv, and Europe PMC free-text search; Crossref exact DOI enrichment; deterministic exact-identifier routing and citation-aware ranking. |
| Google handoff | A hardened in-app `site:arxiv.org/abs` search surface; explicit `/abs/`, `/html/`, or `/pdf/` URL handoff to exact arXiv ID and version parsing. |
| Library | Room-backed papers, versions and files, list/grid layouts, collections, reading status, history, bookmarks, annotations, saved searches, update snapshots, downloads, local PDF import, metadata/PDF backup, BibTeX/RIS exchange, and Markdown notes export. |
| Mobile reader | Verified arXiv HTML cache, bounded retained offline artifacts, sanitization, offline WebView rendering, table-of-contents navigation, in-document search, citation return, text/layout controls, figures, MathML, and horizontal table scrolling. |
| Paper files | Per-version PDF download and readable HTML export from Paper Detail. After export, PaperReader attempts to retain the exact verified app-private artifact used by Read. |
| Original documents | Bounded PDF download and an in-app PDF reader with search, page navigation, progress, and bookmarks. |
| Extensions | Separate source and theme APKs over versioned AIDL, signed stores, package verification, user-confirmed PackageInstaller flows, update/orphan/untrusted states, and community extension discovery. |
| Appearance and access | English UI, a Neobrutalism preset, five built-in color themes, complete community themes, System/Light/Dark mode, adaptive navigation, and 48 dp semantic touch targets. |
| Privacy and safety | Local-first metadata and reading state, no analytics or advertising SDK, bounded network access, sanitized remote HTML, provenance and license retention, and exact-document annotation anchors. |

## Release scope and status

The host is pre-1.0. The feature table above is the current contract. Work listed in the deferred
sections is not shipped and must not be presented as available in the UI or README.

## Non-goals for 1.0

- Silent, privileged, root, or Shizuku extension installation.
- Loading third-party DEX/JAR/JavaScript in the host process.
- Rendering arbitrary remote HTML or compiling untrusted TeX in the app process.
- Cloud-only paper parsing, fabricated extracted text, or inferred content licenses.
- Fuzzy automatic merging based only on title or authors.
- Full collaboration, social features, or hosted sync.

## Information architecture

Root destinations are Library, Search, Updates, History, and More. More groups settings into branches
rather than one long page:

- Appearance
- Collections
- Reading & imports
- Updates & notifications
- Data & backup
- Sources & extensions
- Download queue
- About

Root titles are large, left aligned, and near the top safe area. They have no decorative divider.
Bottom-navigation outlines align with the content grid, while independent touch targets remain at least
48 dp and extend safely around the visible geometry.

More and Settings are plain text lists. Section headings are unframed text, and each group of rows
sits in one card separated by dividers. Rows have a title, an optional supporting line, and a trailing
chevron, with no leading icons. The More hub lists Personalize, Reading, Data and sources, and App, with
Settings, About, and Help last in that order. A supporting line appears only when it reports state or a
value, such as the selected theme, On or Off, or a count. Descriptive text is not shown; Settings rows
keep their descriptions as search terms, so a query such as "restore" finds Data and backup even though
the word is not in its title.

Appearance has independent controls for visual preset and System/Light/Dark mode. The built-in
Neobrutalism preset is a warm paper variant of the neobrutalism style, modeled on the
[codex-resets.com](https://codex-resets.com/) palette and its color roles: cream paper (`#FFF4DD`)
behind off-white cards (`#FFFDF7`), warm brown-black ink (`#26201A`) for text and 2 dp outlines,
and 12 dp corners. The preset is flat: it draws no offset shadows. Orange (`#FF5C2B`) marks the
main call to action, such as Read, and in-progress or new states such as a paper being read, a
running download, or unread saved-search results; it always carries ink text. Sun yellow (`#FFD84D`)
marks the selected state of navigation items, filters, and segmented choices, and is the text
highlight. Sky blue (`#A5DCFF`) is the secondary accent for informational badges such as unread papers
and highlight counts. Accents too light to read as text fall back to ink for labels, icons,
progress, and Material focus outlines. Text uses DM Sans at its 14 pt optical size (the variable
font defaults to the 9 pt caption design), weight 500 with 700 headings. Dark mode keeps the same
warm hue: near-black paper (`#15110C`), brown cards (`#241E18`), cream ink, and a muted cream
outline so fields and buttons keep 3:1 boundary contrast. Dark mode uses the same roles with
darker orange, sun, and sky tones. The reader's link color is a darker
rust (`#8B3D1F`, peach in dark mode) so links stay readable as body text. Light and dark contrast is
enforced by `app/src/test/kotlin/dev/paperreader/app/ui/theme/PaperThemeContrastTest.kt`: text meets
WCAG AA 4.5:1 and component outlines meet 3:1, for both the Compose tokens and the reader's
`reader_neo_*` color resources. Five additional built-in color themes provide ocean, forest, violet, rose,
and sunset accents. A theme extension supplies a complete semantic icon set with its declarative
tokens; the built-in Neobrutalism type scale does not override community typography. The legacy
`DOODLE` extension decoration remains readable for binary compatibility but is not a built-in
preset. Empty-state headlines are unframed and use an accessible accent.
Library grid cards wrap full titles, omit authors, and use one compact state row instead of
reserving empty rows for status, annotations, and progress.
Library list cards show at most two authors with a compact remainder count. Reading-status filters
show their current counts. When no saved papers match, readers can clear the query, status, and
collection filters together without changing the sort order or layout. Back closes library search.
The list and grid share the first visible paper when switching layouts. Filtering uses a separate
scroll position so clearing the last filter returns to the unfiltered list.
Paper Detail keeps DOI and license labels explicit without turning every metadata value into a
status badge.
Root-tab navigation restores each destination's existing state, including the submitted search and
scroll position. A zero-percent reading state does not reserve space for a progress bar.

The Download queue is a focused branch with a predictable back action. It groups queued/running,
failed/cancelled, and succeeded work; shows an aggregate active-progress indicator plus each task's
own progress/state; and exposes open, cancel, retry, and remove actions according to task state.

## Domain model

### PaperWork

The intellectual work: canonical identifiers, title, authors, abstract, subjects, publication date
or a year-only publication value, and provider observations. A known year never implies January 1.

### PaperManifestation

A concrete representation or revision: provider, upstream version, source URL, content kind, access,
license statement, acquisition time, and original-PDF locator.

### LocalArtifact

An app-private original PDF or generated readable artifact with exact SHA-256, byte size, format,
generator/sanitizer version, provenance, and creation time.

### Identity rules

- Normalize DOI, modern/legacy arXiv identifiers and revisions, PMID, and PMCID.
- Merge automatically only when two records share an exact canonical identifier.
- Keep provider-specific IDs scoped to their authority.
- Preserve distinct arXiv manifestations and exact revisions.
- Treat similar titles as review candidates, never merge proof.
- Keep citation counts as timestamped provider observations; do not overwrite canonical metadata.

Room is the local source of truth. Schema changes increment the version, export the schema, and add a
migration test. Multi-table mutations and identity merges are transactional.

## Provider model

Providers are installed Android APKs from a separate repository and declare one or more roles:

- `SEARCH_ENGINE`: unstructured discovery and ranked result pages.
- `CONTENT_SOURCE`: search/lookup plus a concrete readable or downloadable manifestation.
- `METADATA_ENGINE`: identifier-bound enrichment only.

Official defaults:

| Extension | Roles | Routing policy |
| --- | --- | --- |
| Semantic Scholar | Search engine | Default free-text discovery and citation observations |
| Crossref | Metadata engine | Exact normalized DOI only; never fuzzy discovery |
| arXiv | Content source | Phrase-aware title search plus exact identifier/version lookup and manifestations |
| Europe PMC | Content source | Biomedical discovery, DOI/PMID/PMCID lookup, and manifestations |

The official source repository is
[`ImAno177/PaperReader-sources`](https://github.com/ImAno177/PaperReader-sources). Each extension has
its own package, tests, version, APK, signer, release notes, and registry record. Updating that
repository can publish provider upgrades without rebuilding the host app.

Semantic Scholar is the preferred natural-language search engine. arXiv and Europe PMC may also
contribute discovery results when they advertise the discovery capability; this keeps authoritative
content sources useful when a ranking engine is rate-limited or unavailable. Crossref owns exact DOI
enrichment only.

### Federated search

- Exact DOI/arXiv/PMID/PMCID input routes only to extensions that declare the matching identifier.
- Unstructured queries call enabled providers that advertise `DISCOVERY` and are either `SEARCH_ENGINE`
  or `CONTENT_SOURCE`; Semantic Scholar remains the preferred ranking engine. Metadata-only engines
  remain available for exact supported identifiers.
- Provider requests are cancellable, rate-limited, bounded, and independently fail.
- Results cluster only on exact canonical aliases and preserve provider alternatives.
- Ranking is deterministic: exact identifier match, exact title or main-title segment, anchored title
  phrase, broader text match, Semantic Scholar citation tie-break, publication date, then stable
  provider-record key.
- The search surface keeps the eight most recent submitted queries locally, exposes source-aware
  `All sources` and `Has results` filters, and displays at most five matching recent-query rows. It
  reports loading, success, and failure per provider with a retry action. A source failure never hides
  successful results from another provider.
- Search result cards open the same full metadata preview used by Library before Save/Open.
- Preview content scrolls above a persistent Save/Open action. Provider record aliases remain in
  the underlying result but do not duplicate bibliographic identifiers in the preview.
- Production tests use fixtures and a local server; a separate audit may exercise live APIs.

### Google-to-arXiv handoff

When installed providers return no match, Search may open a Google query constrained to arXiv inside
PaperReader. The WebView runs in the isolated `:google_search` process, uses the installed Android
System WebView User-Agent, permits only allowlisted HTTPS Google navigation/resources, exposes no
JavaScript bridge or local files, and blocks mixed content and popups. JavaScript is enabled only for
this isolated surface because Google no longer serves a usable no-JavaScript search flow. Selecting an
arXiv `/abs/`, `/html/`, or `/pdf/` result, including a validated Google redirect, closes the web
surface, normalizes the exact identifier, and routes it to the installed arXiv source for API metadata
and manifestations. Google may require an interactive anti-abuse challenge. The app does not parse
Google result HTML, embed an API key, bypass that challenge, or treat snippets as paper metadata.

### Network policy

Use official HTTPS APIs with an honest User-Agent/contact where required. Bound request time, body
size, concurrency, redirects, and retry count. Model offline, rate-limited, unavailable, and invalid
responses as typed outcomes. Respect `Retry-After`; never retry a cancellation or create a storm.

## Mobile reader

The reader is the primary product surface. The PDF viewer remains the fidelity fallback.

### Acquisition order

1. Provider-supplied structured full text from a trusted official host.
2. Official arXiv HTML for the exact manifestation and revision.
3. A future isolated TeX conversion result.
4. Local PDF extraction into a versioned reflow artifact.
5. Original PDF.

The app always retains provenance, source/version/license disclosure, and an original-PDF fallback
when available. It never describes an unsupported conversion as complete.

### arXiv HTML

For an arXiv manifestation, resolve the exact `/html/{id}vN` document. Fetch only trusted arXiv hosts
with byte/time/concurrency limits. Sanitize before storage; remove executable markup and unsafe URLs
while retaining headings, paragraphs, lists, tables, citations, MathML, and same-document figures.
The document lane stores opaque asset references; a separate bounded asset lane validates and stores
each raster or strictly allowlisted SVG file independently. The current referenced-asset path has no
image-count limit. Per-asset byte limits, SVG complexity checks, and a global asset-cache quota remain
safety controls, while the offline renderer serves only validated local assets and never needs a
network request.
Transient asset throttling or availability failures are retried with bounded backoff before a
caption-preserving unavailable-figure warning is published. Asset metadata is stored in a bounded
manifest (currently 256 KiB); this bounds metadata size without imposing a figure-count cap. Strictly
sanitized SVG may retain embedded raster data images, but no scripts or external references.
Store the body and asset metadata app-privately with sanitizer version and SHA-256 integrity checks.

After a successful load, retain the matching SHA-256-verified app-private artifact before opening the
optional export picker. Export then streams a separate shareable copy to the user-selected document
location. Retention is cache-only and never fetches a potentially different source revision. The
retained pool is capped at 120 MiB; a new retention request is rejected rather than evicting an
existing retained paper. The UI reports when only the external file was saved. Read never renders
that mutable copy.
Reader chrome hides on a downward document scroll and returns on an upward scroll or tap, while
find, contents, source, and system Back remain reachable through the reader's native actions.

The renderer is a non-exported, network-blocked WebView with a deny-by-default CSP. JavaScript is off
except for short, app-owned commands for bounded find, selection, highlights, navigation, and layout changes,
then disabled again. Changing spacing or side margins adjusts the existing page and keeps the
visible passage anchored when possible. The reader can reload the verified document if the layout
command fails.

The layout must provide:

- Responsive single-column typography and reversible 85-200% text size.
- Native table of contents and a find bar reachable without scrolling to the top.
- Scrollable wide tables/math and responsive figures.
- Two-column author metadata at phone widths, with long names and affiliations wrapping inside each
  column instead of widening the page. Long author details collapse in the rendered presentation;
  cached content, exported content, document hashes, and annotation anchors remain unchanged.
- Citation jumps with a visible full-width Back to reading action. Toolbar and system Back return to
  the previous reading position before leaving the reader.
- Stable block/source anchors, selectable text, and exact-hash annotations. A rendered highlight can
  reopen one mobile editor for its optional note or deletion; note-bearing highlights are visually
  distinct without changing their exact anchor.
- Offline reopening from verified cache, with eligible exported versions retained within the bounded
  offline pool.
- Original PDF action always reachable when the file exists.

### Original PDF

The original viewer supports search, zoom, page position, validated page jump, exact-file progress,
reading sessions, and page bookmarks. Text highlights remain disabled until the PDF renderer exposes
a stable selection/source-map contract.

### Cache

Cache keys include manifestation/version, source URL, extractor/sanitizer version, and content hash.
Writes are atomic and integrity-checked before reuse. Eviction removes complete least-recently-used
artifact groups, never library metadata, annotations, or the user's original PDF. Cache publication
failure must not discard the currently verified in-memory document.
Paper Detail distinguishes ordinary cached HTML, explicitly retained offline HTML, and unavailable
HTML for each manifestation, separately from the original PDF. Inspecting readiness validates local
artifacts without fetching, retaining, deleting, or refreshing their least-recently-used timestamps.

## Extension ecosystem

### Trust model

- Official and user stores are Ed25519-signed strict JSON indexes.
- The host pins the official URL, store ID, and public key.
- Sequence numbers are monotonic; same-sequence different-content indexes are rejected.
- Last-known-good verified data is written atomically.
- User stores require explicit public-key fingerprint confirmation.
- Every APK is checked against signed SHA-256, byte size, package, versionCode, signer certificate,
  extension kind, API compatibility, and exported service descriptor.
- Source extensions run as separate packages/UIDs over bounded AIDL.
- Theme extensions are declarative and include every required semantic icon.

### Update lifecycle

PaperReader exposes installed, available, update, untrusted, and orphaned states. Package-broadcast
reconciliation and cryptographic artifact verification run before installation:

1. Refresh stores on cold start, manual refresh, and constrained periodic work.
2. Compare package name, versionCode, contract compatibility, and signer.
3. Notify about compatible updates; never install automatically.
4. Queue a bounded download after the user chooses Install/Update.
5. Verify the APK and open an Android `PackageInstaller` session.
6. Handle user-confirmation, success, cancel, and failure states explicitly.
7. Rescan packages after add/replace/remove broadcasts and reconcile provider state.

Missing registry entries mark installed extensions orphaned. They are not silently disabled or
uninstalled. A signer mismatch is untrusted and cannot be activated.

### Release repository

The provider repository must publish:

- Four independently signed release APKs.
- A signed registry containing compatibility, roles, identifiers, sorts, APK URL, SHA-256, size, and
  signer certificate fingerprint.
- Deterministic parser/request tests and static analysis.
- An SPDX SBOM, dependency review, secret scanning, and twice-monthly Dependabot updates.
- A release workflow that updates the registry only after signed APK verification succeeds.

## Library, updates, and backup

- Saving a search result is explicit; opening a preview does not write Room.
- Collections are many-to-many and deleting a collection never deletes papers.
- Saved searches persist the exact provider snapshot and isolate per-provider failures.
  Refresh reads search settings separately from stored results. A change to the citation
  observation time alone updates the snapshot without marking the result unread.
- Background saved-search refresh is opt-in, network-constrained, sequential across searches, and
  notifies only for newly unread results. If every attempted provider request fails with a
  rate limit or temporary unavailability, WorkManager schedules one retry after at least
  30 minutes while updates remain enabled. Manual and automatic refreshes skip a provider
  until its latest saved retry deadline across searches. Skipped requests do not change
  stored results or count as attempts.
- Downloads and extraction are persisted tasks. Cancellation wins commit races and cannot be
  overwritten by late completion.
- An interrupted PDF download resumes from the bytes already received when the server returns the
  same strong ETag or Last-Modified validator, using `Range` with `If-Range`. Any other response
  restarts the download, and a download without a validator never resumes. Partial files are
  removed on success, on user cancellation, and when the response is invalid, too large, or a
  non-retryable HTTP error. Partial files older than seven days are removed from every paper
  directory when any download starts, including directories of papers that were removed or whose
  download failed.
- A downloaded PDF is removed only when it is missing or its size or SHA-256 no longer matches. If
  the file cannot be read, for example because another process holds a lock on it, the file and its
  record are kept, the PDF does not open, and a new download is not started until the file can be
  checked. Opening it shows that the local PDF could not be opened, not that it is missing.
- Metadata backup is bounded, versioned, validated, and excludes credentials, caches, extension APKs,
  and filesystem paths. Restore requires preview and confirmation.
- Full library backup adds streamed, hash-verified PDFs to metadata. Restore validates the entire
  archive before preview and confirmation, preserves existing PDFs, and commits metadata and file
  references in one transaction. A staged restore survives process recreation.
- BibTeX/RIS imports require preview and merge only on exact canonical identifiers. Ambiguous records
  are skipped. Markdown exports preserve note text, quotes, and exact document/anchor references.
  [Library transfer](LIBRARY_TRANSFER.md) defines supported formats, exclusions, and size limits.
- Local PDF import copies and validates content into app-private staging before confirmation and
  survives process recreation.

## Accessibility and UX acceptance

- All interactive semantics meet a 48 dp minimum target independent of visible border geometry.
- Navigation remains usable at 130% system font scale; labels do not collide or wrap unexpectedly.
  At very large text scales, primary navigation keeps the same five targets and exposes concise icons
  with complete accessibility labels instead of clipping visible text.
- Light/dark palettes meet WCAG contrast for body/status text and do not encode state by color alone.
- Loading, empty, offline, rate-limited, invalid, permission, cancelled, and unavailable states are
  explicit English copy with a relevant recovery action.
- Search is reachable from every root destination without depending on a fragile bottom-item hitbox.
- Reader find, contents, citation return, text size, and original PDF remain reachable during reading.
- System/Light/Dark mode persists independently from the visual theme.

## Security and privacy

- No analytics, proprietary SDK, credential, paper upload, or private endpoint is added by default.
- Remote content is treated as hostile. Bound size/time, sanitize, and preserve cancellation.
- Never expose host database or storage paths through AIDL.
- Provider API keys, if later supported, use Android-protected storage and are never placed in backup.
- Vulnerabilities are reported through `SECURITY.md`, not public issues containing exploit details.
- Licenses and icon/content attributions are maintained in `THIRD_PARTY_NOTICES.md`.

## Release acceptance

A release candidate is not product-ready until all of the following pass:

- Host unit tests, lint, assemble, dependency review, SBOM generation, and release signing.
- External provider fixture tests, lint, signed APK/registry verification, and SBOM generation.
- Connected UI tests on a declared emulator/API without wiping the existing device.
- Real API audit for Semantic Scholar, Crossref, arXiv, and Europe PMC with rate-limit-safe requests.
- Install/update/cancel/failure/orphaned/untrusted extension flows through Android PackageInstaller.
- Download and mobile-reader audit of at least `arXiv:2501.04510` and `arXiv:1706.03762`.
- English-only copy audit, accessibility scan, dark/light theme review, and navigation hit-target audit.
- Public repositories, CI, Dependabot, LICENSE/NOTICE, README screenshots, tagged APK release, and
  reproducible handoff notes.

Known or deferred behavior must be documented and surfaced honestly. A stub, mock provider, unchecked
APK, placeholder reader, or passing screenshot alone does not satisfy this contract.

## Primary references

- [Android Compose SearchBar guidance](https://developer.android.com/develop/ui/compose/components/search-bar)
- [arXiv API user manual](https://info.arxiv.org/help/api/user-manual.html)
- [arXiv HTML availability](https://info.arxiv.org/about/reports/2023_arXiv_annual_report.pdf)
- [Semantic Scholar Academic Graph API](https://api.semanticscholar.org/api-docs/graph)
- [Crossref REST API](https://www.crossref.org/documentation/retrieve-metadata/rest-api/)
- [Europe PMC REST API](https://europepmc.org/RestfulWebService)
- [Android PackageInstaller](https://developer.android.com/reference/android/content/pm/PackageInstaller)
- [Android app signing](https://developer.android.com/studio/publish/app-signing)
