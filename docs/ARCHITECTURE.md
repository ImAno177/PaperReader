# Architecture

Status: enforced by Gradle dependencies and `LogicBoundaryTest`. This file describes the current
host boundary; deferred work is listed at the end.

```text
PaperReader app repository                 PaperReader-sources repository

:app ---> :logic ---> :extension-api <--- external source APKs
                    ^                 <--- external theme APKs
                    |
              bounded AIDL IPC
```

The host contains no provider implementation. Official and community providers are separate Android
packages, run under separate UIDs, and communicate through the versioned `:extension-api` contract.
The official provider repository is
[`ImAno177/PaperReader-sources`](https://github.com/ImAno177/PaperReader-sources).

The [development workspace](WORKSPACE.md) pins related repositories as Git submodules under
`external/`. They retain separate Git histories and release workflows. The host settings do not
include their modules; extension builds consume only `:extension-api` through composite substitution.

## Module ownership

| Module | Owns | Must not own |
| --- | --- | --- |
| `:extension-api` | Published AIDL, bounded source/theme descriptors, records, requests, and result codes | Host storage, networking, UI, trust policy, or provider implementations |
| `:logic` | Domain models, exact identity, Room, repositories, provider orchestration, signed extension-store verification, reader artifacts, cache policy, and persisted tasks | Compose, Activities, navigation, visual resources, or concrete provider parsers |
| `:app` | Compose UI, adaptive navigation, presentation state, Android lifecycle, accessibility, WorkManager entry points, installer UI, themes, and icons | DAO access, provider HTTP/parsing, identity merging, or extraction internals |
| `:baselineprofile` | Macrobenchmark generator for the app's Baseline and Startup Profiles | Production code; it never ships in the app |
| External source APK | One upstream API, its request/rate policy, parser, fixtures, and provider tests | Host database, host files, host UI, another provider, or in-process code loading |
| External theme APK | Declarative semantic palette, typography, shape tokens, and a complete icon set | Executable UI code or access to host data |

Dependency direction never reverses. `:logic` has no Compose, Activity, Fragment, ViewModel, View, or
Widget imports. `:app` talks to one application-scoped `PaperReaderLogic` facade and may not import
Room, network, parser, or Binder implementations.

## Current host capabilities

| Capability | Host owns | External package owns |
| --- | --- | --- |
| Search and metadata | Exact identity, provider routing, clustering, ranking, failure state, and persistence | Upstream API requests, parsers, rate policy, and provider records |
| Mobile reading | Sanitization, cache integrity, WebView isolation, layout controls, annotations, and export | Full-text or manifestation data supplied through the extension contract |
| Extensions | Signed-store verification, package preflight, installation consent, lifecycle state, and reconciliation | One source or theme APK, its descriptor, tests, and release artifacts |
| UI and storage | Compose screens, navigation, Room repositories, local files, tasks, backups, and preferences | No host database, filesystem, or executable code access |

## Code organization

```text
app/ui/PaperReaderApp.kt           adaptive shell and route wiring
app/ui/screen/<Feature>Screen.kt   one root destination or More branch
app/ui/components/                 behavior shared by at least two features
app/reader/                        renderer Activities and security boundary
logic/domain/                      immutable domain models and identity
logic/usecase/                     application behavior
logic/data/                        Room and repository implementations
logic/plugin/                      extension trust, discovery, and bounded IPC
```

Root screen functions are the UI test seam. A helper remains feature-private until a second real
consumer needs the same behavior. `checkMaxFileLines` keeps production Kotlin files at or below 600 lines. Split a large file at an existing
feature, state-machine, or lifecycle seam without growing its public or package interface, and
without pass-through wrappers.

## Presentation state

Each root destination and More branch owns a focused screen-level `ViewModel` (or the smallest
feature controller when Android lifecycle state is not required). Screens collect one immutable
`UiState` and send user intents upward; they do not read Room, network, parser, or Binder classes.
The `ScreenViewModelFactory` creates the screen models from the application-scoped logic facade,
while `PaperReaderApp` only wires navigation, shared effects, and one-way callbacks. This keeps
Library, Search, More, Download queue, Appearance, Detail, and Reader state isolated and makes
recreation/resume behavior explicit.

Incoming PDF sharing follows the same boundary: `MainActivity` accepts and consumes intents,
`PaperReaderLocalPdfImportController` owns the recover/prepare/confirm state machine, and the logic
use cases own durable staging. A share arriving while recovery is still running is queued by source
URI and either reuses the matching durable candidate or starts a new preparation, so a later share
cannot overwrite the earlier import session.

Root tabs save and restore their destination state. Data & backup owns its metadata and library
transfer document launchers; Reading & imports owns its PDF launcher. Activity results invoke the
destination ViewModel directly instead of a composition-local pending callback. Commands arriving
during durable-session recovery wait for recovery before starting another operation.

Theme tokens remain presentation-only. The built-in Neobrutalism typography scale is selected by
preset, not inferred from a community theme's font choice. Search previews omit provider aliases
only in their display model; records used for identity and saving remain complete.

## Domain and persistence

- `PaperWork`, `PaperManifestation`, provider records, and local/generated artifacts are distinct.
- DOI and arXiv identifiers are canonicalized. PMID and PMCID are normalized independently.
- Automatic merging requires an exact canonical alias. Similar titles are review candidates only.
- Citation counts are timestamped provider observations, not canonical Work metadata.
- Room is the local source of truth. Multi-table mutations and identity merges are transactional.
- WorkManager executes persisted tasks; it is not a second queue database.
- An annotation belongs to one exact sanitized document hash and stable source/text anchor. It is
  never silently moved across revisions, renderers, sanitizers, or files.
- Room schema 5 adds nullable year-only publication metadata. Migration 4 to 5 preserves existing
  dates; metadata backup appends an optional protobuf field while retaining its existing wire version.
- Saving identifiers that already belong to multiple works rejects the write transaction. An import
  cannot silently select one owner and join unrelated records.

## Library transfer

`logic/interop` owns bounded BibTeX/RIS codecs and Markdown rendering. Use cases obtain library
snapshots and run parsing/rendering off Main. The app owns file pickers, preview, confirmation, and
user-facing progress. [Library transfer](LIBRARY_TRANSFER.md) is the format and limit reference.

`logic.archives` exposes prepared export/restore tokens through the application-scoped facade.
`RoomLibraryArchiveRepository` serializes archive operations, takes transactional metadata snapshots,
and stages ZIPs in private no-backup storage. The codec validates central-directory entries, bounded
sizes, CRCs, SHA-256 values, and generated child paths before metadata mutation. PDFs stream through
fixed-size buffers rather than whole-document byte arrays.

Restore publishes unique private PDF paths before one Room transaction commits metadata and file
references. Cleanup checks committed references before removing unreferenced files; startup sweeps
only owned unpack directories and orphan `restored-UUID.pdf` files. Existing local PDFs are preserved.
Ordinary readable HTML cache and extension packages are outside the backup format.

## Provider roles

Provider capabilities are explicit and independently selectable:

| Provider | Role | Default |
| --- | --- | --- |
| Semantic Scholar | Free-text search and citation observations | Search engine |
| Crossref | Exact DOI metadata enrichment | Metadata engine |
| arXiv | Phrase-aware arXiv search and content manifestations | Content source with discovery capability |
| Europe PMC | Biomedical search and licensed content manifestations | Content source with discovery capability |

Crossref is never used for fuzzy discovery. Exact DOI/arXiv/PMID/PMCID requests route only to an
extension that declares that identifier type. Free-text discovery uses the `DISCOVERY` capability;
`SEARCH_ENGINE` identifies the preferred ranking owner, while content sources can contribute
authoritative records as a fallback. A provider failure remains isolated and cannot cancel successful
providers. Ranking is deterministic: exact identifier, exact title or main-title segment, anchored
title phrase, broader text match, then a Semantic Scholar citation tie-break, publication date, and
stable record key.

The Google fallback is a hardened host-owned WebView in the isolated `:google_search` process, not a
provider implementation. It opens one constrained `site:arxiv.org/abs` query, allows only HTTPS
Google navigation and resources from exact Google-owned hosts, and intercepts an explicit arXiv
`/abs/`, `/html/`, or `/pdf/` selection or validated Google redirect target. The normal import path
then normalizes the identifier and lets the installed arXiv extension call its API. The WebView uses
the installed Android System WebView User-Agent and JavaScript because Google's current result surface
does not provide a usable no-JavaScript flow. It exposes no host bridge, popup, local-file access, or
shared WebView data; the host never parses Google result HTML or stores Google credentials. Google may
show an anti-abuse challenge, so this remains an explicit fallback rather than the default provider.

Installed providers are enabled by default. A user may disable an engine without uninstalling it;
the disabled provider remains available for saved-record provenance and direct access but is excluded
from new federated discovery and identifier-resolution calls. This selection is persisted by the app.

## Extension trust and updates

PaperReader keeps observable extension lifecycle states and APK verification at the host trust
boundary:

```text
refresh signed store
  -> compare package + versionCode + API compatibility
  -> expose available/update/orphaned/untrusted state
  -> user requests install
  -> bounded download queue
  -> verify size + SHA-256 + package + version + signer + service descriptor
  -> Android PackageInstaller confirmation
  -> package broadcast
  -> rescan installed packages and reconcile state
```

The host pins the official store URL, store ID, and Ed25519 public key. Store documents are verified
before parsing releases and are persisted atomically as last-known-good data. Sequence numbers cannot
move backward or equivocate. User stores require explicit fingerprint confirmation.

The host never loads third-party DEX, JAR, or JavaScript. Each source is a separate Android package
and UID over bounded AIDL. Before installation, the host verifies the signed release's APK SHA-256,
declared byte size, package name, version, signer certificate, service action, contract version, and
extension kind. Android owns the final user-consent surface. Package add/replace/remove broadcasts
trigger a fresh scan; missing store entries are shown as orphaned, not silently removed.

The first release intentionally excludes silent/background APK installation, Shizuku, root, and
private class loaders. Update checks may run at cold start, on manual refresh, and through constrained
periodic work; installing or upgrading always requires the platform-mediated user action.

## Reader boundary

Readable content uses this order:

1. Verified provider full text, with official arXiv HTML preferred for an exact manifestation.
2. A future isolated TeX conversion service.
3. Local PDF extraction into a versioned, provenance-bearing artifact.
4. Immutable original-PDF fallback.

Remote HTML is fetched with byte/time/host limits, while same-document assets use a separate bounded
concurrent asset lane. The document lane stores sanitized HTML with opaque asset IDs; the asset lane
validates and stores each raster or strictly allowlisted self-contained SVG file independently in a
hash-checked cache group. The current referenced-asset path has no image-count limit: per-asset bytes,
SVG complexity, and global asset-cache quotas are the safety bounds. The older inline compatibility
path remains a separate bounded path for legacy callers. The result is rendered in a non-exported, network-blocked
WebView with a deny-by-default CSP, which serves only validated local asset streams.
For plugin-backed documents, the trusted source declares `readable_document` and owns exact-version
structural parsing and sanitization. The host requests the neutral document record through
`getReadableDocument`, receives a request-correlated sequence of bounded Binder chunks, verifies the
document hash and metadata, then runs a final deny-by-default safety gate before rendering. Asset
references are materialized by the independent host asset lane and never become network requests in
the WebView.
Transient 429/unavailable asset responses use bounded retry and backoff; persistent failures become
caption-preserving placeholders. The manifest has a bounded 256 KiB metadata budget rather than a
figure-count limit. SVG sanitization permits only embedded raster data images in addition to the
strict element/attribute allowlist; scripts and external references remain rejected.
The UI never renders an unsanitized provider response. Figures, math, tables, citations, source,
version, and license remain explicit. Bibliography jumps provide a native return action; find and
table-of-contents controls remain reachable without scrolling to the top.

Readable HTML load publishes one verified app-private body plus its asset group, which is retained
before the optional export flow. Export reads one verified asset at a time, writes bounded UTF-8
text ranges and Base64 data through a 64 KiB buffer, and counts the encoded bytes against the 64 MiB
output limit. The storage picker owns the separate shareable file. Retention is cache-only and never
refetches while satisfying that request. Retained entries have a separate 120 MiB body quota and the
asset cache has its own bounded quota; ordinary LRU pruning skips retained groups. When a quota or
app-private storage is unavailable, the external file stays saved and the UI reports that no offline
app copy was kept. A successful Room removal triggers non-cancellable, best-effort body and asset
cleanup; rejected removals leave artifacts untouched. A reconciliation pass that runs after launch,
not during it, removes orphan groups and invalid entries. Reads validate artifacts independently of
that pass.
Read always validates and opens the app-private body and asset streams; it never trusts the mutable
exported copy.

The reader derives candidate file keys from the source identity, readable contract and renderer.
A complete scan records the observed contract versions only if the cache directory stayed unchanged.
Writes invalidate that index. If the directory changes, a lookup can discover versions while scanning
manifests and stop as soon as the exact requested entry passes validation. Startup cleanup and
readiness checks preserve the last-read times used for eviction.

While the save picker is open, saved UI state contains only the expected document SHA-256. After
screen recreation, export reloads that exact cache entry through the existing logic facade and
checks its hash before writing. A missing or changed entry reports failure without fetching a new
document or switching revisions.

## Supported host surface

The app creates one process-scoped instance:

```kotlin
val logic = PaperReaderLogic.open(
    context = applicationContext,
    configuration = PaperReaderConfiguration(
        userAgent = "PaperReader/0.1 (Android; +https://github.com/ImAno177/PaperReader)",
        contactEmail = null,
    ),
    builtInProviders = emptyList(),
)
```

Supported access is through `logic.useCases`, `logic.providers`, `logic.extensionStores`,
`logic.tasks`, `logic.downloads`, and `logic.archives`. UI code receives immutable state and invokes commands through
these facades. Room entities are public only where code generation requires visibility and are not an
app API.

## Verification

Host gate:

```powershell
.\gradlew.bat hostUnitTest hostLint :app:assembleDebug
```

When a production-signed host is already installed on the shared emulator, connected UI tests use
`-PpaperReaderConnectedTestApplicationIdSuffix=.uitest`. This installs an isolated debug test host
without replacing the release app or deleting its data; it is not set for normal debug/release builds.

Provider parser, fixture, lint, signed-APK, registry, and SBOM checks run in the external provider
repository. Android-runtime and UI changes also run connected tests on a declared emulator.

`LogicBoundaryTest` rejects provider modules in the host repository, reverse dependencies, UI imports
inside logic, and app code that bypasses the public facade.

## Deferred work, not shipped

- Production-grade isolated TeX and PDF reflow extraction beyond the verified arXiv HTML path.
- OCR and cross-revision annotation re-anchoring. Markdown note export is implemented.
- Publisher signing-key rotation and a public extension review/moderation process.
- Automatic backup/sync, resumable downloads, and user-selectable storage locations.

Deferred behavior must remain explicit in UI and typed failures; the app never invents paper text,
licenses, successful installs, or provider data.
