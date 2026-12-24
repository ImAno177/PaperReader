# Architecture

Status: implemented. Gradle dependencies and `LogicBoundaryTest` enforce these boundaries. This file
names the module that owns each concern. Product behavior and limits are in [SPEC.md](SPEC.md).

```text
PaperReader app repository                 PaperReader-sources repository

:app ---> :logic ---> :extension-api <--- external source APKs
                    ^                 <--- external theme APKs
                    |
              bounded AIDL IPC
```

The host contains no provider implementation. Official and community providers are separate Android
packages under separate UIDs, and they reach the host only through the versioned `:extension-api`
contract. Official providers live in
[`ImAno177/PaperReader-sources`](https://github.com/ImAno177/PaperReader-sources). The
[workspace](EXTENSIONS.md#workspace-checkouts) pins related repositories under `external/`. The host build includes none of
their modules, and extension builds consume `:extension-api` through composite substitution.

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
Widget imports. `:app` talks to one application-scoped `PaperReaderLogic` facade and does not import
Room, network, parser, or Binder implementations.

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

Root screen functions are the UI test seam. Placement and file-size rules are in
[AGENTS.md](../AGENTS.md#code-organization).

## Presentation state

Each root destination and More branch has one screen-level `ViewModel`, or the smallest feature
controller when it needs no Android lifecycle state. `ScreenViewModelFactory` creates them from the
logic facade. A screen collects one immutable `UiState` and sends intents upward.
`PaperReaderApp` wires only navigation, shared effects, and callbacks. Root tabs save and restore their
state. Activity results call the destination `ViewModel` directly. Data & backup owns the metadata and
library transfer document launchers, and Reading & imports owns the PDF launcher.

For an incoming PDF share, `MainActivity` accepts the intent, `PaperReaderLocalPdfImportController`
owns the recover, prepare, and confirm states, and logic use cases own durable staging. A share that
arrives during recovery is queued by source URI, so it cannot overwrite an earlier import session.
Other commands that arrive during recovery wait for it to finish. The share decoder accepts a single
`Uri`, an `ArrayList`, or `ClipData`.

Theme tokens are presentation-only. The Neobrutalism type scale follows the preset, not a community
theme's font. Search previews drop provider aliases only in the display model; identity and saving
use the complete records.

## Domain and persistence

Identity rules are in [SPEC.md](SPEC.md#identity-rules). Persistence adds these constraints:

- `PaperWork`, `PaperManifestation`, provider records, and local or generated artifacts are separate
  types.
- WorkManager runs persisted tasks. It is not a second queue database.
- An annotation belongs to one exact sanitized document hash and a stable source or text anchor. It is
  never moved silently across revisions, renderers, sanitizers, or files.
- Saving identifiers that already belong to more than one work rejects the whole transaction, so an
  import cannot pick one owner and join unrelated records.
- Schema 5 added nullable year-only publication dates, and migration 4 to 5 keeps existing dates. The
  metadata backup carries them in an optional protobuf field without changing its wire version.
- Schema 6 adds `reading_days`, one row per local day with its total read time. Migration 5 to 6
  creates the table only, and the daily rows stay out of backups.
- Schema 7 adds `tags` and `work_tags`. Migration 6 to 7 creates both tables and keeps existing rows.
  A tag's unique key is its lowercase name, and the metadata backup stores tag names on each work.

## Library transfer

`logic/interop` owns the bounded BibTeX and RIS codecs and Markdown rendering. Use cases parse and
render off the main thread; the app owns file pickers, preview, confirmation, and progress. Formats and
limits are in [SPEC.md](SPEC.md#library-transfer).

`logic.archives` exposes prepared export and restore tokens. `RoomLibraryArchiveRepository` runs one
archive operation at a time, takes transactional metadata snapshots, and stages ZIPs in private
no-backup storage. Before any metadata change, the codec validates central-directory entries, sizes,
CRCs, SHA-256 values, and generated child paths. PDFs stream through fixed-size buffers.

Restore publishes unique private PDF paths, then one Room transaction commits metadata and file
references. Cleanup removes a file only when no committed reference points to it. Startup sweeps only
owned unpack directories and orphan `restored-UUID.pdf` files. Existing local PDFs are kept. The
readable HTML cache and extension packages are not part of the backup.

## Provider roles

Provider roles and defaults are in [SPEC.md](SPEC.md#provider-model). Exact DOI, arXiv, PMID, and
PMCID requests go only to an extension that declares that identifier type; Crossref is never used
for fuzzy discovery. Free-text discovery uses the `DISCOVERY` capability. `SEARCH_ENGINE` marks the
preferred ranking owner, and content sources can add authoritative records as a fallback. One provider
failure cannot cancel the others. Ranking order is exact identifier, exact title or main-title segment,
anchored title phrase, broader text match, Semantic Scholar citation count, publication date, and
stable record key.

The Google fallback is a host-owned WebView in the isolated `:google_search` process, not a provider.
It opens one `site:arxiv.org/abs` query, loads only HTTPS pages and resources from exact Google-owned
hosts, and intercepts an arXiv `/abs/`, `/html/`, or `/pdf/` selection or a validated Google redirect.
The normal import path then normalizes the identifier and the arXiv extension calls its API.
JavaScript is on because Google's result page has no usable flow without it. The WebView uses the
system WebView User-Agent and has no host bridge, popups, local-file access, or shared WebView data.
The host never parses Google result HTML or stores Google credentials. Google can show an anti-abuse
challenge, so this stays an explicit fallback.

Installed providers start enabled. A disabled provider keeps serving saved-record provenance and
direct access but leaves new discovery and identifier resolution. The app persists this choice.

## Extension trust and updates

`:logic` owns store verification and package checks, and `:app` owns the installer UI. The host never
loads third-party DEX, JAR, or JavaScript, and Android PackageInstaller owns the final consent. The
store format, pinned keys, and every install check are in
[EXTENSIONS.md](EXTENSIONS.md#install-and-update-lifecycle).

## Reader boundary

The acquisition order, size limits, and renderer rules are in [SPEC.md](SPEC.md#mobile-reader). The
host splits reading into two lanes. The document lane fetches remote HTML within byte, time, and host
limits and stores sanitized HTML with opaque asset IDs. The asset lane fetches same-document assets
concurrently and stores each raster or allowlisted SVG in a hash-checked cache group. The WebView only
receives validated local asset streams. An older inline path stays bounded and separate for legacy
callers.

For an extension-backed document, the source declares `readable_document` and owns structural parsing
and sanitization for its exact version. The host calls `getReadableDocument`, receives bounded Binder
chunks correlated to the request, verifies the document hash and metadata, and applies its own
deny-by-default safety gate before rendering. Asset references go through the host asset lane and never
become WebView network requests.

Export reads one verified asset at a time through a 64 KiB buffer and counts encoded bytes against a
64 MiB output limit. Reading always opens the app-private body and assets, never the exported copy.
While the save picker is open, saved UI state holds only the expected document SHA-256; after
recreation, export reloads that exact entry and fails rather than fetching a different revision. A
successful Room removal starts non-cancellable, best-effort body and asset cleanup; a rejected removal
leaves artifacts in place. A reconciliation pass after launch removes orphan groups and invalid
entries, and reads validate artifacts without relying on it.

Cache lookups derive candidate keys from the source identity, readable contract, and renderer. A
complete scan records the observed contract versions only if the cache directory stayed unchanged,
and any write invalidates that index.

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

UI code uses `logic.useCases`, `logic.providers`, `logic.extensionStores`, `logic.tasks`,
`logic.downloads`, and `logic.archives`, receives immutable state, and sends commands through them.
Room entities are public only where code generation requires it; they are not an app API.

## Verification

`LogicBoundaryTest` rejects provider modules in the host repository, reverse dependencies, UI imports
in `:logic`, and app code that bypasses the facade. Provider parser, fixture, signed-APK, registry, and
SBOM checks run in the provider repository. Gate commands are in [TESTING.md](TESTING.md#local-gate).
