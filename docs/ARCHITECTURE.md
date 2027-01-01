# Architecture

Gradle dependencies and `LogicBoundaryTest` enforce these boundaries. Product behavior and limits are in
[SPEC.md](SPEC.md).

```text
:app ---> :logic ---> :extension-api <--- external source APKs
                    ^                 <--- external theme APKs
                    |
              bounded AIDL IPC
```

The host contains no provider implementation. Official and community providers are separate Android packages
under separate UIDs. They reach the host only through the versioned `:extension-api` contract. Official providers
live in [`ImAno177/PaperReader-sources`](https://github.com/ImAno177/PaperReader-sources). The
[workspace](EXTENSIONS.md#workspace-checkouts) pins related repositories under `external/`. The host build includes
none of their modules.

## Module ownership

| Module | Owns | Must not own |
| --- | --- | --- |
| `:extension-api` | Published AIDL, bounded source and theme descriptors, records, requests, and result codes | Host storage, networking, UI, trust policy, provider implementations |
| `:logic` | Domain models, exact identity, Room, repositories, provider orchestration, signed-store verification, reader artifacts, cache policy, persisted tasks | Compose, Activities, navigation, visual resources, concrete provider parsers |
| `:app` | Compose UI, adaptive navigation, presentation state, Android lifecycle, accessibility, WorkManager entry points, installer UI, themes, icons | DAO access, provider HTTP and parsing, identity merging, extraction internals |
| `:baselineprofile` | Macrobenchmark generator for the Baseline and Startup Profiles | Production code |
| External source APK | One upstream API, its request policy, parser, fixtures, and provider tests | Host database, host files, host UI, another provider, in-process code loading |
| External theme APK | Declarative palette, typography, shape tokens, and a complete icon set | Executable UI code, host data |

Dependency direction never reverses. `:logic` has no Compose, Activity, Fragment, ViewModel, View, or Widget
imports. `:app` talks to the single `PaperReaderLogic` facade and imports no Room, network, parser, or Binder
implementation. Placement rules for `:app` code are in [AGENTS.md](../AGENTS.md#code-organization).

## Presentation state

Each root destination and More branch has one screen-level `ViewModel`, or the smallest feature controller when it
needs no Android lifecycle state. `ScreenViewModelFactory` creates them from the logic facade. A screen collects one
immutable `UiState` and sends intents upward. `PaperReaderApp` wires navigation, shared effects, and callbacks.
Activity results call the destination `ViewModel` directly. Data & backup owns the metadata and library transfer
document launchers, and Reading & imports owns the PDF launcher.

For an incoming PDF share, `MainActivity` accepts the intent, `PaperReaderLocalPdfImportController` owns the recover,
prepare, and confirm states, and logic use cases own durable staging. A share that arrives during recovery is queued by
source URI, so it cannot overwrite an earlier import session. Other commands wait for recovery to finish. The share
decoder accepts a single `Uri`, an `ArrayList`, or `ClipData`.

Theme tokens are presentation-only. The Neobrutalism type scale follows the preset, not a community theme's font.
Search previews drop provider aliases only in the display model. Identity and saving use the complete records.

## Domain and persistence

- `PaperWork`, `PaperManifestation`, provider records, and local or generated artifacts are separate types.
- WorkManager runs persisted tasks. It is not a second queue database.
- Room schema JSON is exported to `logic/schemas`. Migrations are in `LibraryDatabaseMigrations.kt`, and each one keeps
  existing rows.

## Library transfer

`logic/interop` owns the bounded BibTeX and RIS codecs and Markdown rendering. Use cases parse and render off the main
thread. The app owns file pickers, preview, confirmation, and progress. Formats and limits are in
[library transfer](spec/library-transfer.md).

`logic.archives` exposes prepared export and restore tokens. `RoomLibraryArchiveRepository` runs one archive operation at
a time, takes transactional metadata snapshots, and stages ZIPs in private no-backup storage. Before any metadata change,
the codec validates central-directory entries, sizes, CRCs, SHA-256 values, and generated child paths. PDFs stream through
fixed-size buffers.

Restore publishes unique private PDF paths, then commits metadata and file references in one Room transaction. Cleanup
removes a file only when no committed reference points to it. Startup sweeps only owned unpack directories and orphan
`restored-UUID.pdf` files.

## Provider calls

Provider roles, routing, and ranking are in [the provider spec](spec/providers.md). Installed providers start enabled. The
app persists the enabled or disabled choice. A disabled provider keeps serving saved-record provenance and direct access but leaves new discovery and identifier
resolution.

## Google search WebView

The Google fallback is a host-owned WebView in the isolated `:google_search` process, not a provider. It runs one
`site:arxiv.org/abs` query. It navigates only to HTTPS pages on the exact hosts `google.com` and `www.google.com`. It loads
HTTPS resources only from `google.com`, `gstatic.com`, and `googleusercontent.com` and their subdomains. It intercepts an arXiv
`/abs/`, `/html/`, or `/pdf/` selection, or a validated Google redirect. The WebView passes canonical HTTPS arXiv URLs to the native importer. The normal import path normalizes
the identifier, and the arXiv extension calls its API.

JavaScript is on because Google's result page has no usable flow without it. The WebView uses the system WebView
User-Agent. It has no host bridge, popups, local-file access, mixed content, third-party cookies, or shared WebView
data. The host never parses Google result HTML or stores Google credentials. Google can show an anti-abuse challenge, so
this stays an explicit fallback.

## Reader boundary

The document lane fetches remote HTML within byte, time, and host limits. It stores sanitized HTML with opaque asset IDs.
The asset lane fetches same-document assets concurrently. It stores each raster or allowlisted SVG in a hash-checked cache
group. The WebView receives only validated local asset streams. An older inline path stays bounded and separate for legacy
callers.

The renderer is a non-exported, network-blocked WebView with a deny-by-default CSP. JavaScript is off except for short,
app-owned commands for bounded find, selection, highlights, navigation, and layout changes. It turns off again after each
command.

For an extension-backed document, the source declares `readable_document` and owns structural parsing and sanitization for
its exact version. The host calls `getReadableDocument`, receives bounded Binder chunks correlated to the request, verifies
the document hash and metadata, and applies its own deny-by-default safety gate before rendering. Asset references go
through the host asset lane and never become WebView network requests.

Export reads one verified asset at a time through a 64 KiB buffer, and it counts encoded bytes against the 64 MiB output
limit. Reading always opens the app-private body and assets, never the exported copy. While the save picker is open, saved
UI state holds only the expected document SHA-256. After recreation, export reloads that exact entry and fails rather than
fetching a different revision.

Room captures the manifestations in the transaction that removes the paper. A rejected removal leaves its artifacts in
place. After commit, non-cancellable, best-effort cleanup checks each source, record, and version for a remaining owner.
A separate transaction per version keeps saves and restores from claiming that entry while cleanup deletes its body
and assets. A reconciliation pass after launch removes orphan groups and invalid
entries, and reads validate artifacts without relying on it.

Cache lookups derive candidate keys from the source identity, readable contract, and renderer. A complete cache scan
records the observed contract versions only if the cache directory stayed unchanged. Any write invalidates that index.

## Extension trust

`:logic` owns store verification and package checks. `:app` owns the installer UI. Android PackageInstaller owns the final
consent. The store format, pinned keys, and install checks are in
[EXTENSIONS.md](EXTENSIONS.md#install-and-update-lifecycle).

## Supported host surface

The app creates one process-scoped `PaperReaderLogic` instance with `PaperReaderLogic.open`. The call site is in the app
module. UI code uses `logic.useCases`, `logic.providers`, `logic.extensionStores`, `logic.tasks`, `logic.downloads`, and
`logic.archives`. It receives immutable state and sends commands through them. Room entities are not an app API.

## Verification

`LogicBoundaryTest` rejects provider modules in the host repository, reverse dependencies, UI imports in `:logic`, and app
code that bypasses the facade. Provider parser, fixture, signed-APK, registry, and SBOM checks run in the provider
repository. Gate commands are in [TESTING.md](TESTING.md#local-gate).
