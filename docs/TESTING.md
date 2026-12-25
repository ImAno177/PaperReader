# Testing

This file defines the verification contract: toolchain, local gate, connected tests, CI, release checks, and the
test-case policy. Results of past runs belong in pull requests. Coverage counters support review but do not define
product readiness.

## Local gate

Use the Gradle wrapper. Toolchain versions, including JDK 21, Android SDK Platform 37.1, and Build-Tools 36.1.0, are pinned in
[`gradle/libs.versions.toml`](../gradle/libs.versions.toml). Java and Kotlin bytecode targets 17.

```powershell
.\gradlew.bat hostUnitTest hostLint :app:assembleDebug
```

A documentation change runs the Markdown gate instead. It must report `Summary: 0 issues`:

```powershell
npx --yes markdownlint-cli2 --config .markdownlint-cli2.jsonc
```

For Android-runtime, Room, reader, or UI changes, reuse an already connected emulator. Do not wipe it, factory-reset it, or
start a duplicate instance. Record its AVD name, Android version, API level, and the exact actions performed, with the results.

```powershell
.\gradlew.bat hostConnectedTest '-PpaperReaderConnectedTestApplicationIdSuffix=.uitest'
```

The isolated suffix keeps the connected run away from a production-signed installation. Without it, the run uninstalls
`dev.paperreader.app` and wipes the user's library, so Gradle stops before any `:app` connected task starts. Connected XML
results are written under each module's `build/outputs/androidTest-results/connected` directory.

### Device and screenshot checks

In Git Bash, prefix `adb` with `MSYS_NO_PATHCONV=1`. Otherwise Git Bash converts arguments that start with `/`, such as
`/sdcard/x.png`, into Windows paths. Capture a screenshot with `screencap -p /sdcard/x.png`, then copy it with `adb pull`. Do not
redirect `exec-out` output in PowerShell, because the redirect corrupts the PNG. Tap an element by its `uiautomator` text, not
by coordinates.

Before you trust a light or dark screenshot, check `theme_mode` in `files/datastore/paper-reader-settings.preferences_pb` in the
app's files directory. A screenshot shows the mode in effect when it was taken. Restore any setting you change.

### Readable-paper asset audit

For readable-paper asset changes, the local audit must confirm that the fresh APK opens Attention, CGP-Tuning, LoRA, Llama,
ResNet, and InstructGPT. Cover figure captions, reader back, find, contents, cache reopen, offline reopen, and one self-contained
HTML export.

Inspect local app-private evidence for separate body and asset files and SHA-256-validated asset counts. Include a large
image-heavy paper and a self-contained SVG with embedded raster data. Confirm that transient 429 and unavailable responses use
bounded retries before they are reported. Record any per-asset, SVG-complexity, cache-quota, or network failure as an explicit
warning. Do not add or modify test sources for this audit, and do not use GitHub as the test runner.

## Memory leak detection

Debug builds include [LeakCanary](https://square.github.io/leakcanary/) 2.14. It watches destroyed
activities, fragments, views, and view models, dumps the heap when an object stays retained, and
shows the leak trace in its own launcher entry. Release builds do not contain it.

Every Compose and activity test in `app/src/androidTest` declares
`DetectLeaksAfterTestSuccess` as its outermost rule. After a test passes, the rule checks for
retained objects and fails the test with the leak trace if one remains. Add the same rule to a new
UI test class. Mark a known third-party leak with `@SkipLeakDetection` and the reason, never by
removing the rule.

## JVM bibliography benchmark

Run [BibliographyBenchmark.kt](../tools/BibliographyBenchmark.kt) from the repository root with
Bash, JDK 21 and the Kotlin compiler version in the [version catalog](../gradle/libs.versions.toml).
The benchmark times complete BibTeX encoding and RIS byte parsing in memory. It excludes fixture
creation, database access and file I/O.

```bash
src=logic/src/main/kotlin/dev/paperreader/logic
mkdir -p build
kotlinc -jvm-target 17 -include-runtime -d build/bibliography.jar \
  "$src"/domain/{Paper,PaperTag,PaperCollection,Reading,ReadingBookmark,LocalPaperArtifact,identity/IdentifierNormalizer}.kt \
  "$src"/interop/{BibTeXCodec,RisCodec,Bibliography}.kt tools/BibliographyBenchmark.kt
for run in 1 2 3; do java -Xms512m -Xmx512m -jar build/bibliography.jar; done
```

Use the same benchmark file for both revisions. Each JVM warms up each input for at least one second
and prints the median of nine calls and an output hash. Check that hashes agree and compare the
median of the three runs for each input separately. The authorless records share the generated key
`paper`, and the long RIS abstract stresses continuation handling. Keep the distinct-author and
short-abstract cases as controls.

## Baseline profile

The release APK ships the Baseline and Startup Profiles in `app/src/release/generated/baselineProfiles`. `profileinstaller` installs
them on sideloaded builds. Regenerate them after a change to startup, Library, navigation, or detail code:

```powershell
$env:ANDROID_SERIAL = 'emulator-5558'
.\gradlew.bat :app:generateReleaseBaselineProfile
```

Use an emulator or device on API 33 or later that does not hold the user's library. The generator installs
`dev.paperreader.app.benchmark`, imports a synthetic 2,000-paper BibTeX file, scrolls Library, visits each tab, and opens a paper. On
Windows, run it from a short path, such as a `subst` drive. `adb pull` fails on output paths over 260 characters, and the task then
reports that no rules were generated.

On the low-end API 36 emulator (two runs of ten alternating rounds, each a fresh install plus eight cold launches), the app profile
cut the median first launch from 394 ms (364 to 507) to 351 ms (313 to 375), faster in all ten rounds, and later launches from 385 ms
to 356 ms. Library scrolling with 2,000 papers stayed at p90 18 ms and p99 19 ms. AndroidX libraries ship their own profiles either way.

## UI performance benchmarks

[UiPerformanceBenchmark.kt](../baselineprofile/src/main/kotlin/dev/paperreader/baselineprofile/UiPerformanceBenchmark.kt) measures
cold startup, tab switching, Library scrolling, and opening a paper on `dev.paperreader.app.benchmark` with the same 2,000-paper seed
library. The frame benchmarks report frame CPU time and overrun, plus the summed `Choreographer#doFrame`, `Recomposer`, measure,
RenderThread `DrawFrame`, GC, and lock contention trace sections. Install both benchmark APKs, then run one method:

```powershell
.\gradlew.bat :app:assembleBenchmarkRelease :baselineprofile:assembleBenchmarkRelease
adb install -r -t app\build\outputs\apk\benchmarkRelease\app-benchmarkRelease.apk
adb install -r -t baselineprofile\build\outputs\apk\benchmarkRelease\baselineprofile-benchmarkRelease.apk
adb shell am instrument -w -e class 'dev.paperreader.baselineprofile.UiPerformanceBenchmark#switchTabs' -e androidx.benchmark.suppressErrors EMULATOR -e targetAppId dev.paperreader.app.benchmark dev.paperreader.baselineprofile/androidx.test.runner.AndroidJUnitRunner
```

Results and Perfetto traces stay on the device in `/storage/emulated/0/Android/media/dev.paperreader.baselineprofile/`. To compare
two revisions, alternate their APKs (before, after, before, after) and discard any run that overlapped a Gradle build, because the
emulator shares the host's CPUs. On an emulator without host GPU acceleration, RenderThread time is mostly software rendering, so
compare frame counts and main-thread sums, not only percentiles.

## JVM search clustering benchmark

[SearchClusterBenchmark.kt](../tools/SearchClusterBenchmark.kt) times grouping by exact aliases.
The page cases model three sources with overlapping DOIs. The stress cases add records that connect
pairs of groups in reverse order, so each merge joins a growing group to an earlier one. These are
synthetic inputs. The timing excludes provider requests, ranking and rendering.

Use Bash, HotSpot JDK 21 with thread allocation tracking, and the Kotlin compiler from the
[version catalog](../gradle/libs.versions.toml). Set `COROUTINES_JAR` to the matching
`kotlinx-coroutines-core-jvm` JAR. From the repository root, run the same benchmark file against
each revision.

```bash
src=logic/src/main/kotlin/dev/paperreader/logic
mkdir -p build
kotlinc -jvm-target 17 -classpath "$COROUTINES_JAR" -include-runtime -d build/clusters.jar \
  "$src"/domain/{Paper,PaperTag,PaperCollection,Reading,ReadingBookmark,LocalPaperArtifact,identity/IdentifierNormalizer}.kt \
  "$src"/provider/{ProviderContract,ProviderManager}.kt \
  "$src"/usecase/FederatedPaperSearch.kt tools/SearchClusterBenchmark.kt
for run in 1 2 3; do
  java -Xms1g -Xmx1g -cp "build/clusters.jar:$COROUTINES_JAR" SearchClusterBenchmarkKt
done
```

Each JVM warms up each case for two seconds and reports the median of 11 batches of at least
5 ms each. Compare the median time and bytes allocated per call across the three JVMs.
Check that the hash of the ordered groups of provider and record IDs matches between revisions.

## Fuzz tests

Coverage-guided fuzz tests use [Jazzer](https://github.com/CodeIntelligenceTesting/jazzer) 0.30.0 through its JUnit integration.
They run on the JUnit Platform. The JUnit 4 tests in `:logic` and `:app` run through the vintage engine. Each fuzz method asserts
that an arbitrary input either parses or fails with the parser's typed error. A typed error is a `BibliographyParseResult.Failure`
for the bibliography codecs and a `PdfFormatException` for the PDF reader. Any other exception fails the test. Each input is capped
at 64 KiB, and the parsers enforce their own record, field, and nesting limits. A hang is reported by libFuzzer's per-input
timeout. A JUnit `@Timeout` cannot bound a fuzzing session, because JUnit fails the whole session when the timeout elapses.

| Fuzz method | Parser under test |
| --- | --- |
| `logic`: `RisCodecFuzzTest.fuzzRisParse` | RIS import through `BibliographyCodec.parse` |
| `logic`: `BibTeXCodecFuzzTest.fuzzBibTeXParse` | BibTeX import through `BibliographyCodec.parse` |
| `app`: `PdfDocumentReaderFuzzTest.fuzzDocumentStructure` | Cross-reference tables, object streams, and page trees in `PdfDocumentReader` |
| `app`: `PdfDocumentReaderFuzzTest.fuzzOutlineTraversal` | Outline traversal through `readPdfOutline`, which reports every failure as `PdfOutline.Unreadable` |

`hostUnitTest` runs the fuzz methods in regression mode. Each method runs the empty input, every seed under
`src/test/resources/<package>/<TestClass>Inputs`, and every crash input committed there. The seeds are small PDF, RIS, and BibTeX
files. Keep crash inputs in the same directories so each one stays a regression test. Regression mode also replays the local
`.cifuzz-corpus` directories when a coverage agent is attached, and the debug unit-test config attaches JaCoCo. CI starts from a
clean checkout, so it runs only the seeds. Delete `logic/.cifuzz-corpus` and `app/.cifuzz-corpus` before a local regression run
that you time.

To fuzz a target for a fixed time, set `JAZZER_FUZZ` and `JAZZER_MAX_DURATION`, then run one method. Fuzzing mode runs a single fuzz
method per JVM, and `--rerun` forces Gradle to execute the task although its inputs are unchanged:

```powershell
$env:JAZZER_FUZZ = '1'
$env:JAZZER_MAX_DURATION = '10m'
.\gradlew.bat :logic:testDebugUnitTest --rerun --tests 'dev.paperreader.logic.interop.RisCodecFuzzTest.fuzzRisParse'
Remove-Item Env:JAZZER_FUZZ, Env:JAZZER_MAX_DURATION
```

Jazzer writes each new coverage-increasing input to `.cifuzz-corpus/` in the module directory, which Git ignores. It writes
each crashing input under the matching `src/test/resources/.../Inputs` directory. Fix the parser at its root cause, then commit the
crash input with the fix. Do not commit `.cifuzz-corpus/`.

## Coverage

```powershell
.\gradlew.bat coverageReport
.\gradlew.bat coverageConnectedReport '-PpaperReaderConnectedTestApplicationIdSuffix=.uitest'
```

Reports are XML, CSV, and HTML under `build/reports/jacoco`. The merged report combines deterministic JVM tests with connected
Android coverage. Only generated Android classes, Room implementation classes, serializers, Composable singleton holders, and AIDL
stubs are filtered. Each merged report depends on its connected-test task, so tests complete before the report reads
coverage data. Handwritten transport, repository, parser, and task code stays in the denominator. A coverage claim must cite
the exact XML counters and test result files. Do not add a broad exclusion or a tautological test to make a percentage pass.

`:extension-api` enforces 100% merged line and branch coverage, because the module is a versioned public contract. `:logic` and `:app`
publish reports and stay report-only until their Android framework seams can be measured deterministically. Combined reports fail when
connected coverage or compiled production classes are missing. Unit-only execution is not merged coverage. Use the same sources, build
variant, and isolated test package for both.

## CI responsibilities

The repository is public, so GitHub-hosted runners cost nothing. `ci.yml` runs on every pull request to `main` except those that
Dependabot opens, and on every push to `main`. A Dependabot pull request gets no automatic run, so its rebases after each push to
`main` cost nothing. Before merging one, dispatch `ci.yml` on its branch as shown below, and merge after that run passes on the head
commit. `codeql.yml` runs every Monday at 02:17 UTC. Both workflows also run on dispatch and are called by the release workflow. A pull
request merges after its checks pass on the head commit and a code review finds no open problems. No GitHub status check is required
for merging. Follow a pull request's checks with `gh pr checks <number> --watch`. A newer push to the same pull request cancels the
older run; runs on `main` are never cancelled. Every run executes the full gate, including documentation-only changes. To run a
workflow without a pull request, for example CodeQL before merging a dependency, permission, network, or extension-trust change:

```powershell
gh workflow run ci.yml --ref <branch>
gh workflow run codeql.yml --ref <branch>
```

The root Gradle tasks `hostUnitTest` and `hostLint` are the single command definitions for the host unit-test and lint gates. `hostLint`
first runs three repository checks:

- `checkNoSourceComments` rejects comments in Kotlin, Kotlin script, Java, and AIDL sources. XML, ProGuard, and catalog files may carry comments.
- `checkMaxFileLines` rejects production Kotlin files over 600 lines.
- `checkRepoRules` rejects `Utils` files, destructive migrations, lint baselines, analytics SDK dependencies, em dashes in Markdown, and
  broken relative Markdown links. It checks that link targets exist, not anchors.

Every workflow that builds Android code uses [the Android setup action](../.github/actions/setup-android/action.yml), which reads tool
versions from the Gradle catalog. Third-party actions are pinned by commit.

Maven Central answers HTTP 429 when the shared address of a GitHub-hosted runner exceeds its consumption limit, so Gradle and
Robolectric download Maven Central artifacts from Google's Cloud Storage mirror, which `paperreader.mavenCentralMirror` in
`gradle.properties` sets. Gradle falls back to Maven Central for an artifact that the mirror does not have yet. Google does not
officially support the mirror; pass `-Ppaperreader.mavenCentralMirror=https://repo.maven.apache.org/maven2/` to bypass it. The `gradle`
job caches the Robolectric Android runtime jars for each Robolectric version, so a run does not download them again.

| Workflow or job | Owns |
| --- | --- |
| `ci.yml` / `gradle` | One job runs `hostUnitTest hostLint :app:assembleDebug :app:cyclonedxDirectBom --continue`, so the code compiles once. Test and lint reports are uploaded on failure, and the SBOM on success; 25-minute limit |
| `ci.yml` / `static` | Gradle wrapper validation, Markdown lint, actionlint, zizmor, and Semgrep 1.190.0 in a container pinned by image digest: `semgrep --test` on `.semgrep/`, then a scan of the tracked tree that fails on ERROR findings and uploads SARIF |
| `ci.yml` / `dependencies` | On `main`, submits the resolved Gradle dependencies to GitHub's dependency graph, which Dependabot alerts read. On a pull request that changes a Gradle build file, `gradle/`, or a workflow or action, submits the pull request's graph and fails on a newly added vulnerable dependency. Fork pull requests have no write token, so they are reviewed without their own submission. A dispatched run outside `main` neither submits nor reviews, so a Dependabot branch's build never runs with this job's write token |
| `codeql.yml` | Java/Kotlin CodeQL extraction from the debug Kotlin and Java compilation, analyzed with `security-extended` |
| `release.yml` | Input validation, `ci.yml` and `codeql.yml` (both required), then release lint, signed APK, signature verification, SBOM, provenance and SBOM attestations, and publishing |

Releases must be dispatched from `main` with a valid semantic version and an Android version code from 1 to 2100000000. Input validation
runs first. The release workflow then calls `ci.yml` and `codeql.yml` on the release commit and publishes only when both pass. Signing
material is restored only after both pass, and the keystore is removed even when a later step fails.

### SBOM and attestations

The CycloneDX Gradle plugin writes `app/build/reports/cyclonedx-direct/bom.json`, a CycloneDX 1.6 SBOM of the app's
`releaseRuntimeClasspath`: every library packaged into the release APK, with its package URL, license, hashes when the repository
publishes them, and the dependency graph. Build tools, test libraries, and debug-only libraries are excluded. The task fails when a
dependency does not resolve, so an incomplete SBOM is never written. Generate it locally with
`.\gradlew.bat :app:cyclonedxDirectBom`.

Each release publishes `paperreader-<version>.apk` and `paperreader-<version>.cdx.json`, plus two Sigstore attestations for the APK: SLSA
build provenance and the SBOM. Verify a downloaded APK with:

```powershell
gh attestation verify paperreader-<version>.apk --repo ImAno177/PaperReader
```

A dry run (`dry_run=true`) may be dispatched from any branch. It runs input validation, `ci.yml`, and `codeql.yml` on the
branch head, then skips the release job, so no tag, release, asset, or signing secret is used. Pass `0.0.0-dry-run` as `version_name` and
`1` as `version_code`. The dry run checks their format only.

### Host and source release order

The host workflow creates a GitHub prerelease and leaves the current stable release marked latest. It does not promote the candidate
automatically. The source workflow then verifies the signed candidate before a new contract channel is published.

For an extension contract upgrade:

1. Merge the reviewed host and source changes. Confirm each exact main commit passed `ci.yml`, which runs on every push to
   `main`, before building a candidate.
2. Build the host candidate from that main commit. Set the source repository's `PAPERREADER_SDK_REF` variable to the same immutable host
   commit.
3. Dispatch the source release with that SDK commit, the candidate's tag, and a version code above all published source and catalog
   versions. A stale source checkout must be redispatched.
4. Verify the signed API 2 catalog and its APK URLs, hashes, sizes, certificates, and descriptors. On a fresh test installation, refresh the
   store, install a source through Android confirmation, search, and open a paper. Also verify upgrading an existing installation and cached
   offline reading.
5. Promote the exact tested host candidate only after those checks succeed:

   ```powershell
   gh release edit $env:PAPERREADER_RELEASE_TAG --repo ImAno177/PaperReader --prerelease=false --latest
   ```

The API 2 public catalog is not yet published. A candidate cannot provide official source installation on a fresh device until that
catalog exists. Local development-source smoke tests do not prove this public delivery path. Never promote a candidate using only those
results.

Coverage reports and connected tests remain local release-readiness checks on the declared emulator. CI does not claim device coverage
that it does not run.

Kotlin stays below the newest version CodeQL can extract (below 2.4.30 for CodeQL 2.27), and Dependabot ignores newer Kotlin releases
until CodeQL supports them. CodeQL does not extract Kotlin in `build-mode: none`, so `codeql.yml` compiles `:app:compileDebugKotlin` and
`:app:compileDebugJavaWithJavac` with the build cache off, which compiles every module without dexing or packaging. GitHub's Default setup
stays disabled so it cannot replace this build-and-query policy. CodeQL does not run on pull requests; the weekly run and the release
gate keep Code Scanning current.

Semgrep runs in the `semgrep/semgrep:1.190.0` container image, pinned by digest. It runs `semgrep --test` on the project rules in
`.semgrep/rules/paperreader.yml`, then scans the tracked tree with those rules and the registry rulesets `p/kotlin`, `p/java`,
`p/secrets`, and `p/github-actions`. Registry rules are fetched at run time and are not vendored, because the Semgrep Rules License v1.0
allows internal use only. The scan covers the current tree, not git history; GitHub secret scanning with push protection covers pushes.
Semgrep's default `.semgrepignore` skips test source sets such as `src/test/` and `src/androidTest/`. Source comments are not allowed, so
a reviewed false positive gets a rule-scoped `pattern-not-inside` in `.semgrep/rules/paperreader.yml` and is listed in SECURITY.md. The
scan adds only the path exclusions `external/`, `.semgrep/`, and build outputs.

zizmor audits the workflows for template injection, excessive permissions, credential persistence, and unpinned actions, and fails the
`static` job on a finding.

Only runs on `main` write Gradle's enhanced cache; pull request runs read it. Every push to `main` rewrites the cache, so pull requests
start warm unless `main` sat idle past GitHub's seven-day limit. Successful writes run Gradle's built-in cleanup.

The `gradle` job restores a `.gradle/configuration-cache` entry, so Gradle skips task-graph calculation when the build is unchanged.
Only runs on `main` save it, and only when the exact key is missing. The key combines the runner OS, the catalog JDK version, and a
hash of the Gradle build, wrapper, and property files.

Each pull request run uses three jobs, so several pull requests from parallel agents fit within the account's concurrent-job limit.

## Test-case policy

The repository uses a focused suite, not a blanket 100% target. Fast JVM tests cover deterministic domain, provider, parser, and state
transitions. Connected tests cover Room, Binder, WebView, Compose semantics, and real Android lifecycles. Coverage percentages are review
evidence, not a reason to add getter-only or tautological tests. The 100% gate on `:extension-api` is the one exception; see
[Coverage](#coverage).

Keep the smallest stable contract test for regression-prone domain, persistence, migration, trust, and security behavior. Extend the nearest
existing test before adding another Kotlin test case or test file.

Do not keep one-off tests that mirror an implementation detail or a closed visual bug once the durable behavior is covered elsewhere. Remove
obsolete, tautological, and duplicate tests during the fix. Verify UI polish and device-specific behavior through the connected or local smoke
flow in this file, not with one Kotlin test per pixel-level defect.

Tests use local fixtures and MockWebServer for provider and network behavior. Live provider APIs and Play Protect are release smoke checks, never
deterministic unit-test dependencies.
