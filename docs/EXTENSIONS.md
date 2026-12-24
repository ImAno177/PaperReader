# Extension SDK

Status: implemented host contract. Extensions are separate Android apps under their own Linux UID that
talk to the host through the versioned `dev.paperreader:extension-api` AIDL. This file defines that
wire contract, the signed-store schema, the trust checks, and the runtime limits.

## Scope and repositories

| Kind | Supplies | Host-owned boundary |
| --- | --- | --- |
| Source | Search, exact lookup, metadata, and paper manifestations | Signed APK, bounded Binder calls, and Android `PackageInstaller` confirmation |
| Theme | Declarative palettes, typography, shapes, decorations, and semantic icons | Validation and host-owned rendering |

### Workspace checkouts

The workspace pins related repositories as Git submodules under `external/` without combining their
Android modules, Git histories, or release permissions. Host-only builds do not need them. From an
existing checkout:

```powershell
git submodule update --init --recursive
git submodule status
```

| Checkout | Repository and purpose |
| --- | --- |
| `external/sources` | [Official sources](https://github.com/ImAno177/PaperReader-sources), the official Semantic Scholar, Crossref, arXiv, and Europe PMC source APKs and the signed registry |
| `external/source-sample` | [Source sample](https://github.com/ImAno177/PaperReader-source-sample), an exact-DOI Crossref source example |
| `external/theme-sample` | [Theme sample](https://github.com/ImAno177/PaperReader-theme-sample), a declarative light and dark theme with a complete semantic icon set |
| `external/site` | [Product site](https://github.com/ImAno177/paperreader-site), the public website and user guides |

Use each repository's own instructions and checks. Commit and push a related repository's changes
there first, then update its gitlink in PaperReader. Do not advance every submodule to an unreviewed
remote head or add provider modules to the host's `settings.gradle.kts`.

### Verify Android compatibility

With the JDK and SDK from the [host testing guide](TESTING.md#local-gate), these commands run JVM
tests, debug lint, and debug assembly in the three extension repositories against this checkout's
SDK:

```bash
./tools/verify-extensions.sh
```

On Windows PowerShell:

```powershell
.\tools\verify-extensions.ps1
```

The scripts do not install APKs or use release signing keys, and default extension builds trust no
host certificate. The host and each extension verify the other package's actual certificate
([trust boundary](#trust-and-data-boundary)). For a runnable debug pair, follow
[local host development](#local-host-development).

The site has its own package manager and deployment workflow in its README. Host Markdown lint
excludes `external/`, because each repository owns its docs.

## Build against the local API

The SDK is not published to a remote Maven repository yet. Extension repositories use a composite
build that substitutes `dev.paperreader:extension-api:0.2.0` with the local `:extension-api` project.

Place a PaperReader checkout in a directory named `PaperReader` under the extension repository, then
run:

```powershell
.\gradlew.bat :app:assembleDebug
```

For a checkout elsewhere, set `PAPERREADER_SDK_PATH` to its absolute path:

```powershell
.\gradlew.bat :app:assembleDebug `
  -PpaperReaderSdkPath=$env:PAPERREADER_SDK_PATH
```

The current contract requires Android 9 (API 28) or newer and JVM target 17. The composite SDK build
needs the host [build prerequisites](TESTING.md#local-gate), even when the extension app uses an older
compile SDK.

## Contract upgrade

Contract API 2 adds readable-document Binder operations. API 1 used a different transaction number for
cancellation, so the host rejects API 1 packages before binding instead of treating them as
compatible. Rebuild source and theme APKs against SDK 0.2.0, and declare API 2.

The host reads the official `registry/v2/index.signed.json` channel. The original
`registry/index.signed.json` stays the API 1 channel for older app releases. Before you publish a
source, verify that its signed registry capabilities, manifest API, and Binder descriptor agree.

The public API 2 catalog is not yet published. Follow the
[candidate-first release order](TESTING.md#host-and-source-release-order) before promoting the host.

## Source extensions

A source APK exports one service for `dev.paperreader.extensions.api.action.PAPER_SOURCE`. Its
manifest metadata declares API version 2 and kind `source`. The descriptor contains:

- a stable provider ID and display name;
- a minimum request interval;
- capabilities: `search`, `details`, `pdf_link`, `readable_document`, and `citation_graph`;
- roles: `search_engine`, `content_source`, and `metadata_engine`;
- supported exact identifiers: DOI, arXiv, PMID, and PMCID;
- supported search sorts: relevance, newest, and oldest.

Requests are asynchronous, bounded, and cancellable. Responses use neutral extension records, not host
database or domain objects. A source preserves provider record IDs and provenance, validates URLs,
returns at most 50 records per page, and reports rate limiting through `retryAfterMillis`.

Official provider roles and routing are in [`SPEC.md`](SPEC.md#provider-model).

### Readable document capability

`readable_document` is an opt-in capability for an exact provider manifestation. The host calls
`IPaperSourceService.getReadableDocument()` with a provider record ID and version. The source returns
sanitized document metadata and sends the UTF-8 body through `IPaperReadableDocumentCallback` in
request-correlated, ordered chunks of at most 384 KiB. The full document is capped at 4 MiB. Both sides
validate hashes, source URL, version, sections, warnings, and asset references.

The source owns structural HTML parsing and provider-specific cleanup. The host owns the final safety
gate, app-private cache publication, and a separate asset lane. The arXiv source returns opaque
`paperreader-asset://` references. The host independently fetches only validated same-document HTTPS
assets. A missing asset keeps its caption as a warning. The contract sets no figure-count limit.

### Citation graph capability

`citation_graph` is opt-in. The host calls `IPaperSourceService.getRelatedPapers()` with a
`SourceRelatedPapersRequest`: the relation (`references` or `citations`), a page limit of at most 50,
an optional cursor, and either the source's own record ID or exactly one DOI, arXiv, PMID, or PMCID
identifier. The source answers with a `SourceSearchPage` of neutral records under the same limits as
search, and reports rate limits through `retryAfterMillis`. An unknown paper is an empty page.

The method is appended after `cancel`, so the transaction numbers of earlier methods are unchanged.
The host calls it only for a source whose verified descriptor declares the capability. A host built
before the capability existed rejects a descriptor that declares it, so publish a source with
`citation_graph` only for hosts at or after this contract.

## Theme extensions

A theme APK exports one service for `dev.paperreader.extensions.api.action.PAPER_THEME`. Its manifest
metadata declares API version 2 and kind `theme`.

A theme supplies complete declarative data:

- light and dark semantic color palettes;
- title, body, and label font families;
- corner, border, shadow, and decoration tokens;
- every `ThemeSemanticIcon` as bounded ASCII path data.

A non-zero shadow offset draws an opaque, unblurred copy of each card and button outline in the
hard-shadow color, shifted down and right by that offset. Pressed controls move into it. With a border
width of at least 2 dp, status badges use the border color for their outline.

The current sample uses a `2400 x 2400` icon viewport and a 64 KiB per-icon limit. The host parses and
renders the paths. An extension cannot inject Compose code, layouts, arbitrary resources, JavaScript,
or host file paths. A missing, oversized, or malformed icon rejects the whole theme.

## Local host development

The host can describe a local source or theme to a debug build through Gradle properties.

Source properties use the `paperReaderDevSource*` prefix. They include the package, service, provider
ID, display name, signer SHA-256, version code, minimum request interval, capabilities, roles,
identifier types, and supported sorts. Theme properties use the `paperReaderDevTheme*` prefix. They
include the package, service, display name, theme ID, signer SHA-256, and version code.

For the local arXiv readable-document path, add `readable_document` to the comma-separated capability
property. Use the same debug certificate digest for the host and the source APK. The signed release
registry is updated separately, so a local debug capability does not change the published catalog.

Get the debug certificate SHA-256 with this command, then replace `<debug-cert-sha256>` in the install
command below with its output:

```powershell
keytool -list -v -keystore "$env:USERPROFILE\.android\debug.keystore" -alias androiddebugkey -storepass android -keypass android
```

This example installs a debug host that trusts the local arXiv source:

```powershell
.\gradlew.bat :app:installDebug `
  -PpaperReaderDevSourcePackage=dev.paperreader.extensions.sources.arxiv `
  -PpaperReaderDevSourceService=dev.paperreader.extensions.sources.arxiv.ArxivService `
  -PpaperReaderDevSourceProviderId=arxiv `
  -PpaperReaderDevSourceDisplayName=arXiv `
  -PpaperReaderDevSourceSignerSha256=<debug-cert-sha256> `
  -PpaperReaderDevSourceVersionCode=1 `
  -PpaperReaderDevSourceMinimumIntervalMillis=3000 `
  -PpaperReaderDevSourceCapabilities=search,details,pdf_link,readable_document `
  -PpaperReaderDevSourceIdentifierTypes=arxiv
```

All signer values must be 64 hexadecimal characters. A missing or invalid signer configuration must fail
closed. Do not commit keys, passwords, API credentials, or private signing material.

## Trust and data boundary

Before binding, PaperReader verifies the exact package and exported service, version range, signing
certificate SHA-256, API metadata, extension kind, descriptor, and separate UID. Services also verify
the PaperReader package and signing certificate on every Binder entry point.

The host verifies the installed package before every request and checks the descriptor once per
binding. It keeps a verified binding for 30 seconds after the last request. It binds again when the
binder dies or the service disconnects. The host uses explicit Binder intents, bounded parcels and file
descriptors, request timeouts, cancellation propagation, and strict decoders. It never sends an
extension its Room database, private-storage root, arbitrary host path, global credential, or
unrestricted intent.

The host never loads third-party DEX, JAR, or JavaScript. A source or theme package cannot corrupt the
Library by failing inside its own process.

## Signed stores

The store envelope holds Base64-encoded exact UTF-8 index bytes and an Ed25519 signature over those
bytes:

```json
{
  "payload": "BASE64_OF_INDEX_BYTES",
  "signature": "BASE64_OF_64_BYTE_ED25519_SIGNATURE"
}
```

The decoded index uses schema version 1. Increment `sequence` whenever signed content changes. The host
rejects rollback, same-sequence equivocation, duplicate packages, unknown fields or values, oversized
data, non-HTTPS URLs, incompatible API ranges, and indexes beyond the clock-skew allowance. The tracked
[extension index fixture](examples/extension-index.json) documents the fields. The runtime decoder
remains authoritative.

`apkSha256` and `apkSizeBytes` are required together for every newly published installable release.
They bind the signed catalog to exact APK bytes. A legacy entry without both values may stay visible
from a last-known-good catalog, but it is catalog-only and cannot be installed. `minimumVersionCode`
can revoke vulnerable older builds. Theme entries use `kind: theme` and `themeIds`. Source-only fields
are not accepted on theme entries.

## Install and update lifecycle

The official store URL, store ID, and Ed25519 public key are pinned in the host. The host verifies a
store document before parsing its releases and writes the last-known-good copy atomically. A
user-managed store requires independent confirmation of its displayed public-key SHA-256 fingerprint.

Contract API 2 uses `registry/v2/index.signed.json`. The host recognizes the previous official
`registry/index.signed.json` URL when it upgrades an existing installation. It replaces the cached URL
only after it verifies the new catalog: same store ID and public key, monotonic sequence, and
same-sequence payload checks. A failed migration keeps the last verified catalog and retries the
configured new URL on the next refresh. User stores cannot redirect a pinned store.

The visible states are available, installed, update available, pending or downloading, awaiting
Android confirmation, installing, cancelled or failed, untrusted, and orphaned (installed but no longer
in a trusted store).

On cold start, manual refresh, and constrained periodic work, the host refreshes each trusted store
independently. If a store fails a network, signature, schema, rollback, or equivocation check, the host
keeps its last verified index. It still compares package, version, API, and signer information for the
other stores. Updates are never installed automatically.

After the user chooses `Install` or `Update`, the host downloads the APK into bounded app-private
staging. It enforces the signed size while streaming, verifies SHA-256, and preflights the package
name, version code, signer, service class, extension kind, and API compatibility. Source and theme APKs
use the same verified queue. Only then does the host create an Android `PackageInstaller` session.

Android presents the final consent surface. Pending downloads and open sessions can be cancelled.
Installer callbacks are accepted only for the exact active session. Package add, replace, and remove
broadcasts trigger a complete source and theme rescan, followed by trust reconciliation. The host
persists the session ID and expected version before commit. It validates restored sessions after
process recreation.

## Sign an index

Keep the Ed25519 private key outside Git. Sign the exact index bytes with the repository tool:

```bash
openssl genpkey -algorithm ED25519 -out extension-store-private.pem
python tools/sign_extension_index.py \
  --index extension-index.json \
  --private-key extension-store-private.pem \
  --output extension-index.signed.json
```

Publish the Base64 raw public key and its SHA-256 fingerprint through the trusted distribution path.

## Verification checklist

Before you propose an extension change, run the extension repository's unit tests, lint, and APK
build, with recorded fixtures for provider parsing and routing; live API calls are manual diagnostics
only. Confirm that cancellation, response-size limits, rate gating, caller verification, and
separate-process behavior still hold. Before a release, verify the APK signature, registry digest,
exact byte size, API range, package, and service descriptor.
