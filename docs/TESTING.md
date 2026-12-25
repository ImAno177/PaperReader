# Testing

This file defines the verification contract: the local gate, connected tests, manual checks, CI, and the test-case policy.
Results of past runs belong in pull requests.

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

For readable-paper asset changes, the local audit must confirm that the fresh APK opens Attention, CGP-Tuning, LoRA, Llama,
ResNet, and InstructGPT. Cover figure captions, reader back, find, contents, cache reopen, offline reopen, and one self-contained
HTML export. Include a large image-heavy paper and a self-contained SVG with embedded raster data, and confirm that transient 429
and unavailable responses use bounded retries before they are reported.

## Manual checks

Run these only when a change reaches them. They are not part of the gate.

- **Leaks.** Debug builds include LeakCanary. Every Compose and activity test in `app/src/androidTest` declares
  `DetectLeaksAfterTestSuccess` as its outermost rule; add it to a new UI test class. Mark a known third-party leak with
  `@SkipLeakDetection` and the reason.
- **Baseline profile.** After a change to startup, Library, navigation, or detail code, regenerate the profiles in
  `app/src/release/generated/baselineProfiles` on an API 33+ emulator that does not hold the user's library. On Windows, run
  from a short path such as a `subst` drive, because `adb pull` fails on paths over 260 characters.

  ```powershell
  $env:ANDROID_SERIAL = 'emulator-5558'
  .\gradlew.bat :app:generateReleaseBaselineProfile
  ```

- **UI performance benchmarks.** [UiPerformanceBenchmark.kt](../baselineprofile/src/main/kotlin/dev/paperreader/baselineprofile/UiPerformanceBenchmark.kt)
  measures cold startup, tab switching, Library scrolling, and opening a paper on `dev.paperreader.app.benchmark`, which the
  benchmarks and the profile generator seed with 2,000 papers. Install both benchmark APKs, then run one method:

  ```powershell
  .\gradlew.bat :app:assembleBenchmarkRelease :baselineprofile:assembleBenchmarkRelease
  adb install -r -t app\build\outputs\apk\benchmarkRelease\app-benchmarkRelease.apk
  adb install -r -t baselineprofile\build\outputs\apk\benchmarkRelease\baselineprofile-benchmarkRelease.apk
  adb shell am instrument -w -e class 'dev.paperreader.baselineprofile.UiPerformanceBenchmark#switchTabs' -e androidx.benchmark.suppressErrors EMULATOR -e targetAppId dev.paperreader.app.benchmark dev.paperreader.baselineprofile/androidx.test.runner.AndroidJUnitRunner
  ```

  Results and Perfetto traces stay in `/storage/emulated/0/Android/media/dev.paperreader.baselineprofile/`. To compare
  revisions, alternate their APKs (before, after, before, after), discard runs that overlapped a Gradle build, and set the
  window, transition, and animator duration scales to 1, because a scale of 0 turns Compose animations off. Without host GPU
  acceleration, RenderThread time is mostly software rendering, so compare frame counts and main-thread sums, not only
  percentiles.

- **JVM benchmarks.** [BibliographyBenchmark.kt](../tools/BibliographyBenchmark.kt) times BibTeX encoding and RIS parsing, and
  [SearchClusterBenchmark.kt](../tools/SearchClusterBenchmark.kt) times alias clustering (set `COROUTINES_JAR` to the matching
  `kotlinx-coroutines-core-jvm` JAR). Run the same file against both revisions, three JVMs each, and check that the output hashes agree.

  ```bash
  src=logic/src/main/kotlin/dev/paperreader/logic
  dom="$src"/domain/{Paper,PaperTag,PaperCollection,Reading,ReadingBookmark,LocalPaperArtifact,identity/IdentifierNormalizer}.kt
  kotlinc -jvm-target 17 -include-runtime -d build/bibliography.jar $dom \
    "$src"/interop/{BibTeXCodec,RisCodec,Bibliography}.kt tools/BibliographyBenchmark.kt
  java -Xms512m -Xmx512m -jar build/bibliography.jar
  kotlinc -jvm-target 17 -classpath "$COROUTINES_JAR" -include-runtime -d build/clusters.jar $dom \
    "$src"/provider/{ProviderContract,ProviderManager}.kt "$src"/usecase/FederatedPaperSearch.kt tools/SearchClusterBenchmark.kt
  java -Xms1g -Xmx1g -cp "build/clusters.jar:$COROUTINES_JAR" SearchClusterBenchmarkKt
  ```

- **Concurrency stress.** The Lincheck tests for saved-paper repair take about two minutes, so `hostUnitTest` skips them. Run
  them after changing `SavedPaperRepair` or its locking:

  ```powershell
  .\gradlew.bat :logic:testDebugUnitTest -PpaperReaderStress --tests '*LincheckTest'
  ```

- **Fuzzing.** `hostUnitTest` replays the Jazzer fuzz methods in regression mode on the committed seeds and crash inputs under
  `src/test/resources/<package>/<TestClass>Inputs`. To fuzz one method after a parser change:

  ```powershell
  $env:JAZZER_FUZZ = '1'
  $env:JAZZER_MAX_DURATION = '10m'
  .\gradlew.bat :logic:testDebugUnitTest --rerun --tests 'dev.paperreader.logic.interop.RisCodecFuzzTest.fuzzRisParse'
  Remove-Item Env:JAZZER_FUZZ, Env:JAZZER_MAX_DURATION
  ```

  Fix a crash at its root cause and commit the crash input with the fix. Do not commit `.cifuzz-corpus/`.
- **Coverage.** `.\gradlew.bat coverageReport` writes JaCoCo reports under `build/reports/jacoco`. Coverage is review evidence,
  not a gate.

## CI responsibilities

`ci.yml` runs on every push to `main`, on dispatch, and from the release workflow. It does not run on pull requests. A pull
request merges after the [local gate](#local-gate) passes on its head commit and a review finds no open problems; no GitHub status
check is required. To run CI on a branch before merging, use `gh workflow run ci.yml --ref <branch>`. A failed run on `main` is fixed
before the next merge.

| Job | Runs |
| --- | --- |
| `gradle` | `hostUnitTest hostLint :app:assembleDebug --continue`, uploading test and lint reports on failure; 25-minute limit. A push that changes only Markdown, `docs/`, issue templates, the license, or `.markdownlint-cli2.jsonc` runs only `checkRepoRules` |
| `static` | Gradle wrapper validation, Markdown lint, and Semgrep: `semgrep --test` on `.semgrep/`, then a scan that fails on ERROR findings |

`hostLint` first runs the repository checks: `checkNoSourceComments` (no comments in Kotlin, Kotlin script, Java, or AIDL),
`checkMaxFileLines` (production Kotlin at most 600 lines), and `checkRepoRules` (no `Utils` files, destructive migrations, lint
baselines, analytics SDKs, Markdown em dashes, or broken relative Markdown links; it checks targets, not anchors).

Semgrep runs in the `semgrep/semgrep:1.190.0` image pinned by digest, with the project rules in `.semgrep/rules/paperreader.yml` and
the registry rulesets `p/kotlin`, `p/java`, `p/secrets`, and `p/github-actions`. Registry rules are fetched at run time, because
their license allows internal use only. A reviewed false positive gets a rule-scoped `pattern-not-inside` and is listed in
SECURITY.md. Dependabot alerts and GitHub secret scanning with push protection cover dependencies and pushes.

Gradle downloads Maven Central artifacts from Google's Cloud Storage mirror set by `paperreader.mavenCentralMirror` in
`gradle.properties`, because Maven Central answers HTTP 429 to busy shared runners. Pass
`-Ppaperreader.mavenCentralMirror=https://repo.maven.apache.org/maven2/` to bypass it. Only runs on `main` write the Gradle,
configuration, and Robolectric caches; dispatched runs read them.

`release.yml` validates its inputs, calls `ci.yml` on the release commit, then builds the release lint, signed APK, signature
check, CycloneDX SBOM, and provenance and SBOM attestations, and publishes. Signing material is restored only after CI passes and is
removed even when a later step fails. A dry run (`dry_run=true`, `version_name` `0.0.0-dry-run`, `version_code` `1`) runs the
checks and skips the release job. Verify a downloaded APK with
`gh attestation verify paperreader-<version>.apk --repo ImAno177/PaperReader`.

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

## Test-case policy

The repository uses a focused suite, not a coverage target. Fast JVM tests cover deterministic domain, provider, parser, and state
transitions. Connected tests cover Room, Binder, WebView, Compose semantics, and real Android lifecycles.

Keep the smallest stable contract test for regression-prone domain, persistence, migration, trust, and security behavior, and for parsers
of untrusted input. Other changes, such as internal helpers, caches, performance work, and UI wiring, need no dedicated test when the
behavior they serve is already covered. Extend the nearest existing test before adding another Kotlin test case or test file.

A missing test outside that list is a review note, not a reason to block a merge.

Do not keep one-off tests that mirror an implementation detail or a closed visual bug once the durable behavior is covered elsewhere. Remove
obsolete, tautological, and duplicate tests during the fix. Verify UI polish and device-specific behavior through the connected or local smoke
flow in this file, not with one Kotlin test per pixel-level defect.

Tests use local fixtures and MockWebServer for provider and network behavior. Live provider APIs and Play Protect are release smoke checks, never
deterministic unit-test dependencies.
