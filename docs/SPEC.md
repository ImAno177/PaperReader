# PaperReader product specification

Status: pre-1.0 product contract. The [implemented features](#implemented-features) table is the release
scope. Nothing under [Planned and deferred](spec/planned.md) ships or may appear as available in the UI or README.

## Product statement

PaperReader is an Android paper library and mobile-first reader. It finds scholarly work from installable
providers, keeps each original publication with its provenance, and turns supported papers into a readable
phone layout. Lossy conversion is never presented as exact.

## Implemented features

Providers install separately. A provider is unavailable until its signed extension is installed.

| Area | Implemented behavior |
| --- | --- |
| Discovery | Semantic Scholar, arXiv, Europe PMC, OpenAlex, dblp, OpenReview, and INSPIRE-HEP free-text search; Crossref exact DOI enrichment; exact-identifier routing; citation-aware ranking; references and citing papers; open-access PDF lookup by exact DOI or PMID from enabled content sources, never by title. |
| Google handoff | In-app `site:arxiv.org/abs` search. `/abs/`, `/html/`, or `/pdf/` URLs resolve to an exact arXiv ID and version. |
| Library | Room-backed papers, versions, and files; list and grid; collections; tags; reading status; paper notes; read later queue; history; bookmarks; annotations; saved searches; update snapshots; downloads; local PDF import; metadata and PDF backup; BibTeX and RIS; Markdown notes export. |
| Mobile reader | Verified arXiv HTML cache; bounded offline artifacts; sanitization; offline WebView rendering; table of contents; in-document search; return to the reading position after jumps; text and layout controls; figures; MathML; wide-table scrolling; read aloud with the on-device text-to-speech engine. |
| Paper files | Per-version PDF download and readable HTML export from Paper Detail. Opening Paper Detail looks up an open-access PDF for a provider-sourced saved paper without an `https` PDF, from its identifiers. Papers imported from a local PDF or a bibliography file are never looked up on open. A lookup that finds nothing is not repeated until the app restarts, and a failed lookup is retried on the next open. Find open-access PDF runs on demand and retries at any time. A found PDF is saved as a new manifestation beside the existing ones, with the license its source returned, or none. After export, the exact verified artifact that Read uses is retained when possible. |
| Entry points | `https://arxiv.org/abs`, `/pdf`, and `/html` links (also `www.arxiv.org`) and `https://doi.org` links (also `dx.doi.org`) open PaperReader through the same exact-identifier routing as shared text, without fetching the link. A link that is not an exact identifier shows the invalid-input message. Static Search shortcut; dynamic Continue reading shortcut; home-screen Continue reading widget showing the title and progress of the paper the Library card resumes. |
| Original documents | Bounded PDF download; in-app PDF reader with search, page navigation, progress, bookmarks, a Contents outline, and a two-page layout on wide windows. |
| Extensions | Separate source and theme APKs over versioned AIDL; signed stores; package verification; user-confirmed PackageInstaller flows; update, orphaned, and untrusted states; community discovery. |
| Appearance and access | English and Vietnamese UI (`values/`, `values-vi/`); App language under Appearance, Default follows the system; Warm paper default preset; Neobrutalism preset; five built-in color themes; complete community themes; System, Light, and Dark mode; adaptive navigation; 48 dp semantic touch targets. |
| Privacy and safety | Local-first metadata and reading state; no analytics or advertising SDK; bounded network access; sanitized remote HTML; provenance and license retention; exact-document annotation anchors. |

## Feature specifications

Each feature has one file. Change the file of the feature you change.

- [Navigation and screens](spec/interface.md): root destinations, More and Settings, library views, the download queue, and accessibility.
- [Appearance](spec/appearance.md): app language and visual presets.
- [Domain model](spec/domain-model.md): works, manifestations, artifacts, and identity rules.
- [Providers](spec/providers.md): roles, federated search, the citation graph, the Google handoff, and network policy.
- [Mobile reader](spec/reader.md): read aloud, acquisition order, arXiv HTML, offline copies, layout, and cache.
- [Original PDF](spec/pdf-reader.md): the PDF reader, its outline, and two-page layout.
- [Extension ecosystem](spec/extension-store.md): Marketplace, updates, and provider repository duties.
- [Library, updates, and backup](spec/library.md): saving, tags, library search, saved searches, downloads, Stats, and Highlights.
- [Library transfer](spec/library-transfer.md): backup formats, bibliographies, and notes.
- [Release acceptance](spec/release.md): what a release candidate must pass.
- [Planned and deferred](spec/planned.md): non-goals and deferred work.

## Primary references

- [arXiv API user manual](https://info.arxiv.org/help/api/user-manual.html)
- [Semantic Scholar Academic Graph API](https://api.semanticscholar.org/api-docs/graph)
- [Crossref REST API](https://www.crossref.org/documentation/retrieve-metadata/rest-api/)
- [Europe PMC REST API](https://europepmc.org/RestfulWebService)
- [Android PackageInstaller](https://developer.android.com/reference/android/content/pm/PackageInstaller)
- [Android app signing](https://developer.android.com/studio/publish/app-signing)
