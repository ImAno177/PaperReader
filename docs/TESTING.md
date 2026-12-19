# Testing

Status: current. This file defines the verification contract: toolchain, local gate, connected
tests, CI, release checks, and the test-case policy. Dated sections record past runs. Coverage
counters support review but do not define product readiness.

## Local gate

Versions are pinned in [`gradle/libs.versions.toml`](../gradle/libs.versions.toml). Use the Gradle
wrapper with JDK 21, Android SDK Platform 37.1, and Build-Tools 36.1.0. Java and Kotlin bytecode
target 17.

```powershell
.\gradlew.bat hostUnitTest hostLint :app:assembleDebug
```

A documentation change also needs the Markdown gate to report `Summary: 0 issues`:

```powershell
npx --yes markdownlint-cli2 --config .markdownlint-cli2.jsonc
```

For Android-runtime, Room, reader, or UI changes, reuse an already connected emulator. Do not wipe
it, factory-reset it, or start a duplicate instance. Record its AVD name, Android version, API
level, and the exact actions performed, with the results.

```powershell
.\gradlew.bat hostConnectedTest '-PpaperReaderConnectedTestApplicationIdSuffix=.uitest'
```

The isolated suffix keeps the connected run away from a production-signed installation. Without
it, the run uninstalls `dev.paperreader.app` and wipes the user's library, so Gradle stops before
any `:app` connected task starts. Connected XML results are kept under each module's
`build/outputs/androidTest-results/connected` directory.

### Readable-paper asset audit

For readable-paper asset changes, the local audit must confirm that the fresh APK can open
Attention, CGP-Tuning, LoRA, Llama, ResNet, and InstructGPT, including figure captions, reader back,
find, contents, cache reopen, offline reopen, and one self-contained HTML export.

Inspect local app-private evidence for separate body and asset files and SHA-256-validated asset
counts. Include a large image-heavy paper and a self-contained SVG with embedded raster data. Confirm
that transient 429 and unavailable responses use bounded retries before they are reported.

A paper's image count is not capped. Record any per-asset, SVG-complexity, cache-quota, or network
failure as an explicit warning. Do not add or modify test sources for this audit, and do not use
GitHub as the test runner.

## Local verification (2026-11-09)

The existing `Pixel_10` AVD (`emulator-5554`, Android 17, API 37, x86_64) passed all 155 connected
tests: extension API 15, logic 50, and app 90. The local host gate passed all 370 JVM tests:
extension API 15, logic 267, and app 88. These final runs had no failures, errors, or skipped
cases. Host lint and debug assembly also passed. No new merged-coverage result is claimed.

The reviewed normal debug APK has SHA-256
`5E5A29CB40739D0FAD1B2652FE6458A7F36236931D9C788508ACC3EA7E0A8B42`. It was installed without
clearing the existing library. Manual checks covered:

- Live arXiv exact search, retained search state across tabs, and a preview action visible
  immediately at 100% and 150% system font size.
- Neobrutalism light and dark surfaces, full Library grid titles, collapsed CARE-LoRA author
  details, single source-supplied list markers, and Contents navigation that leaves Introduction
  below the reader toolbar. A separate browser layout check covered multi-paragraph and nested
  ordered lists.
- A useful search failure with Wi-Fi and mobile data disabled, followed by a cached CARE-LoRA
  reopen with the network still disabled.
- An isolated `.uitest` restore from a previously exported three-paper, one-PDF archive. Killing the
  background process during the document picker still delivered its result. Killing it again during
  preview restored the same confirmation after relaunch. The confirmation restored all three papers
  and the three-page PDF. The result scrolled into view, and the restored PDF opened successfully.

Network, font scale, color mode, and Library layout were returned to their original settings. Only
the existing API 37 emulator was used. TalkBack, other Android versions, and a production-signed
host and source pair were not verified. Live search used the documented local certificate
configuration with the API 2 arXiv source. This is not evidence that the public signed API 2 store
has been released.

The [extension workspace gate](WORKSPACE.md#verify-android-compatibility) passed JVM tests, debug
lint, and debug assembly in the three pinned Android extension repositories. Markdown lint and
GitHub Actions syntax validation also passed.

The README screenshots show the reviewed Library, live search, and cached reader on this emulator.
They are runtime captures of the unreleased branch, not design mockups or a signed-release claim.

## Historical local verification (2026-11-06)

The existing `Pixel_10` AVD (`emulator-5554`, Android 17, API 37, x86_64) passed 347 JVM and 144
connected tests with no failures, errors, or skipped cases. Debug and release lint and APK assembly
passed. Merged extension API coverage remained 690/690 lines and 468/468 branches.

The HTML-export restoration regression failed before the fix and passed after it. In a separate
manual Storage Access Framework (SAF) export, the background host process stopped while the save
picker remained open. Saving relaunched the host and wrote a complete 2,034,632-byte HTML file with
eight embedded images and the original cached document hash. HTML figures and the original PDF also
reopened with no active network.

Manual checks also covered PDF import with a title preserved through rotation, three-page PDF
search, page navigation, bookmarks, progress reopening, history, collection assignment, metadata
backup and exact-match restore, theme selection, and More at 150% system font size. Network and
display settings were restored after these checks.

Live arXiv checks used source commit `27616dc1044e09085fc6553fea850702a9e90870` with the documented
[local development configuration](EXTENSIONS.md#local-host-development). The published source v0.1.4
rejects the local debug host certificate and does not advertise readable HTML. Production signer
checks and signed-store records were unchanged. This audit does not verify a signed release pair.

## Historical local audit (2026-09-07)

The release APK was assembled, installed, and exercised only on the shared API 36 emulator. The host
gate and source gate both passed locally. The final host debug artifact is
`app/build/outputs/apk/debug/app-debug.apk`, with SHA-256
`6DD91CD086B5D5E92E069AC49AD791C45EDE496B56196A7D5A15A69B27C0EAA1`.

The manual matrix covered:

- Library, Search, Paper Detail, More, Stats, Appearance, Download queue, and predictable branch
  Back.
- Appearance with the unchanged Neobrutalism preset plus Ocean, Forest, Violet, Rose, and Sunset.
  Light and Dark mode selection remained independent.
- Attention search with 20 results, detail actions, a live download percentage, queue completion,
  and the reader's find, contents, and Back controls.
- Attention and CGP-Tuning readable documents with visible figure assets and captions. The broader
  local paper audit also covered LoRA, Llama 2, ResNet, and InstructGPT for HTML, PDF, and cache
  paths.
- The compact 540×1200 viewport. More preference titles and summaries ellipsize without splitting
  words, and the original Neobrutalism visual tokens remain unchanged.
- Reader chrome hiding in Light/Neobrutalism. Hidden toolbar and provenance slots leave no canvas gap
  or document reflow, and a document tap restores both controls. The WebView bounds remain unchanged
  while the overlay is hidden during a slow swipe.

The 2026-09-07 emulator captures for More and Stats verified the refreshed surfaces before the
current README captures were recorded. The readable pipeline still has separate HTML/document and
same-document asset lanes and no arbitrary image-count limit. Per-asset bytes, SVG complexity,
manifest size, retries, and cache quotas remain the safety bounds.

The 2026-09-07 app XML result reports `85` tests, `0` failures, `0` errors, and `0` skipped. The
share/import/status lifecycle flow and `MainNavigationAndroidTest.everyMoreBranchHidesPrimaryNavigationAndReturnsToTheHub`
pass on the API 36 emulator. API 36 also logs a framework warning for a malformed single-stream
`ACTION_SEND` extra. The production decoder accepts a single `Uri`, an `ArrayList`, or `ClipData`
and handles the flow. The warning does not affect the green suite, and no GitHub-only test was added.

## Baseline profile

The release APK ships the Baseline and Startup Profiles in
`app/src/release/generated/baselineProfiles`, and `profileinstaller` installs them on sideloaded
builds. Regenerate them after a change to startup, Library, navigation, or detail code:

```powershell
$env:ANDROID_SERIAL = 'emulator-5558'
.\gradlew.bat :app:generateReleaseBaselineProfile
```

Use an emulator or device on API 33 or later that does not hold the user's library. The generator
installs `dev.paperreader.app.benchmark`, imports a synthetic 300-paper BibTeX file through the
picker, scrolls Library, visits each tab, and opens a paper. On Windows, run it from a short path
(for example a `subst` drive). `adb pull` fails on output paths over 260 characters, and the task
then reports that no rules were generated.

Without these files, the release APK still carries the profiles that AndroidX libraries ship, so
the app's own rules add Library, navigation, and detail code on top of them. On the low-end emulator
(API 36, 2 cores, empty library), ten alternating rounds of fresh install plus eight cold launches,
from two independent runs, gave these medians:

| Build | First launch | First-launch range | Later launches |
| --- | --- | --- | --- |
| Without the app profile | 394 ms | 364 to 507 ms | 385 ms |
| With the app profile | 351 ms | 313 to 375 ms | 356 ms |

The first launch was faster with the app profile in all ten rounds. Library scroll frame times with
2,000 papers were unchanged at p90 18 ms and p99 19 ms.

## Coverage

Generate deterministic JVM coverage, or run connected tests and enforce merged coverage:

```powershell
.\gradlew.bat coverageReport
.\gradlew.bat coverageConnectedReport '-PpaperReaderConnectedTestApplicationIdSuffix=.uitest'
```

Reports are XML, CSV, and HTML under `build/reports/jacoco`. The merged report combines
deterministic JVM tests with connected Android coverage. Only generated Android classes, Room
implementation classes, serializers, Composable singleton holders, and AIDL stubs are filtered.
Handwritten transport, repository, parser, and task code stays in the denominator. A coverage claim
must cite the exact XML counters and test result files. Do not add a broad exclusion or a
tautological test to make a percentage pass.

`:extension-api` enforces 100% merged line and branch coverage. That guard stays because the module
is a versioned public contract. `:logic` and `:app` publish reports and stay report-only until their
Android framework seams can be measured deterministically. Combined reports fail when connected
coverage or compiled production classes are missing. Do not treat unit-only execution as merged
coverage. Each merged report depends on its connected-test task, so tests complete before the report
reads coverage data. Use the same sources, build variant, and isolated test package for both.

## CI responsibilities

PaperReader runs CI on demand. Pushes and pull requests do not start workflows. A pull request
merges after the local gate in this file passes on its head commit and a code review finds no open
problems. No GitHub status check is required for merging. To run the CI gate on a branch:

```powershell
gh workflow run android-ci.yml --ref <branch>
gh workflow run security.yml --ref <branch>
```

A dispatched run checks out the branch head. Follow it with `gh run watch` or the Actions page, and
dispatch again after each push that needs CI evidence. A newer run on the same branch cancels the
older one.

On a branch other than `main`, the gate compares the branch with `main`. When only top-level
Markdown, `docs/`, `.github/*.md`, issue templates, the license, or the Markdown lint configuration
changed, it runs `checkRepoRules` instead of the unit tests, lint, and build. Runs on `main`, the
weekly run, and the release gate always run the full gate.

`android-ci.yml` is the everyday gate. `security.yml` holds the slower security and supply-chain
checks. Run it before merging a dependency, permission, network, or extension-trust change. The
release workflow always runs it.

The root Gradle tasks `hostUnitTest` and `hostLint` are the single command definitions for the host
unit-test and lint gates. `hostLint` first runs three repository checks:

- `checkNoSourceComments` rejects comments in Kotlin, Kotlin script, Java, and AIDL sources. XML,
  ProGuard, and catalog files may carry comments.
- `checkMaxFileLines` rejects production Kotlin files over 600 lines.
- `checkRepoRules` rejects `Utils` files, destructive migrations, lint baselines, analytics SDK
  dependencies, em dashes in Markdown, and broken relative Markdown links.

All three workflows that build Android code share
[the Android setup action](../.github/actions/setup-android/action.yml), which reads tool versions
from the Gradle catalog. Third-party actions remain pinned by commit.

| Workflow or job | Owns |
| --- | --- |
| `android-ci.yml` / `gate` | `hostUnitTest hostLint :app:assembleDebug`, with JUnit XML, unit-test HTML and lint reports uploaded on failure |
| `android-ci.yml` / `documentation` | Markdown and GitHub Actions lint |
| `security.yml` / `dependency-review` | Dependency diff between `main` and the dispatched commit |
| `security.yml` / `secret-scan` | Full-history Gitleaks scan |
| `security.yml` / `mobsfscan` | MobSF source scan and SARIF upload |
| `security.yml` / `codeql` | Java/Kotlin CodeQL extraction and analysis |
| `security.yml` / `sbom` | SPDX SBOM for the dispatched commit |
| `release.yml` | Input validation, `android-ci.yml` and `security.yml` (both required), then release lint, signed APK, signature verification, release SBOM, and publishing |

Releases must be dispatched from `main` with a valid semantic version and an Android version code
from 1 to 2100000000. Input validation runs first. The release workflow then calls the same Android
gate as `android-ci.yml` and the same `security.yml` checks. It publishes only when both pass for
the release commit. The gate runs with `release-gate: true`, so it reads the Gradle cache without
writing it. Signing material is restored only after both pass, and the keystore is removed even when
a later step fails.

A dry run (`dry_run=true`) may be dispatched from any branch. It runs input validation, the Android
gate, and the security checks on the branch head, then skips the release job, so no tag, release,
asset, or signing secret is used. Pass `0.0.0-dry-run` as `version_name` and `1` as `version_code`.
The dry run checks their format only.

### Host and source release order

The host workflow creates a GitHub prerelease and leaves the current stable release marked latest.
It does not promote the candidate automatically. The source workflow then verifies the signed
candidate before a new contract channel is published.

For an extension contract upgrade:

1. Merge the reviewed host and source changes. Confirm each exact main commit passed the local gate,
   or dispatch `android-ci.yml` on it, before building a candidate.
2. Build the host candidate from that main commit. Set the source repository's
   `PAPERREADER_SDK_REF` variable to the same immutable host commit.
3. Dispatch the source release with that SDK commit, the candidate's tag, and a version code above
   all published source and catalog versions. A stale source checkout must be redispatched.
4. Verify the signed API 2 catalog and its APK URLs, hashes, sizes, certificates, and descriptors.
   On a fresh test installation, refresh the store, install a source through Android confirmation,
   search, and open a paper. Also verify upgrading an existing installation and cached offline
   reading.
5. Promote the exact tested host candidate only after those checks succeed:

   ```powershell
   gh release edit $env:PAPERREADER_RELEASE_TAG --repo ImAno177/PaperReader --prerelease=false --latest
   ```

The API 2 public catalog is not yet published. A candidate cannot provide official source
installation on a fresh device until that catalog exists. Local development-source smoke tests do
not prove this public delivery path. Never promote a candidate using only those results.

Coverage reports and connected tests remain local release-readiness checks on the declared
emulator. CI does not claim device coverage that it does not run.

CodeQL Advanced scans the Java/Kotlin build only in `security.yml`, so each release commit is
scanned before it is published. GitHub's Default setup remains disabled so it cannot replace that
pinned build-and-query policy. Code Scanning alerts update when `security.yml` runs.

MobSF scans Kotlin, Java, and Android XML and uploads a SARIF report to GitHub Code Scanning. The
scan uses `--no-fail` so existing findings stay visible for triage without turning an informational
baseline into a false-green security waiver. Repository configuration suppresses no findings.

Only main runs of `android-ci.yml` write Gradle's enhanced cache. Runs on other branches and the
release gate read it without writing. CodeQL and the release job are read-only consumers too.
A weekly scheduled run on `main` (Monday 02:17 UTC) runs the gate so the cache is written before
GitHub's seven-day idle limit removes it. Successful writes run Gradle's built-in cleanup. GitHub evicts
least-recently-used entries at the repository quota.

## Test-case policy

The repository uses a focused suite, not a blanket 100% target. Fast JVM tests cover deterministic
domain, provider, parser, and state transitions. Connected tests cover Room, Binder, WebView,
Compose semantics, and real Android lifecycles. Coverage percentages are review evidence, not a
reason to add getter-only or tautological tests. The 100% gate on `:extension-api` is the one
exception; see [Coverage](#coverage).

Keep the smallest stable contract test for regression-prone domain, persistence, migration, trust,
and security behavior. Extend the nearest existing test before adding another Kotlin test case or
test file.

Do not keep one-off tests that mirror an implementation detail or a closed visual bug once the
durable behavior is covered elsewhere. Remove obsolete, tautological, and duplicate tests during the
fix. Verify UI polish and device-specific behavior through the connected or local smoke flow in this
file, not with one Kotlin test per pixel-level defect.

Tests use local fixtures and MockWebServer for provider and network behavior. Live provider APIs and
Play Protect are release smoke checks, never deterministic unit-test dependencies.
