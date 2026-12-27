# PaperReader contributor instructions

Ship the smallest complete change, preserve user work, and never present a stub as a production feature.

## Read before changing

- [`docs/SPEC.md`](docs/SPEC.md): shipped scope, with one file per feature under `docs/spec/`. Read the feature's file
  before changing domain models, providers, the reader, backup, or persistence.
- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md): module ownership, dependency direction, and the `PaperReaderLogic` facade.
- [`docs/EXTENSIONS.md`](docs/EXTENSIONS.md): extension contracts, signed stores, trust checks, and `external/` submodules.
- [`docs/TESTING.md`](docs/TESTING.md): toolchain, gates, emulator reuse, and test policy.
- [`CONTRIBUTING.md`](CONTRIBUTING.md#development-workflow): branch names, commit and PR types, one
  concern per branch, and release notes.

Update the document that owns a decision when the decision changes. Link to a contract instead of restating it.

Batch small changes of one concern that touch the same file into one PR, because each merge otherwise forces the other
PRs to update and be checked again.

## Code organization

- Route wiring and adaptive shell policy live in `PaperReaderApp.kt`. Destination screens do not orchestrate navigation.
- Each root destination or More branch is `ui/screen/<Feature>Screen.kt`, with its private cards, dialogs, labels, and
  presentation transformations beside it.
- Move a visual helper to `ui/components` only when two features share its behavior and interface.
- Do not add pass-through wrappers, one-implementation interfaces, or speculative packages or modules, because each adds
  indirection that no second caller needs.
- Keep screen interfaces stable and state-driven. Navigation and Compose tests call the root screen interface. Do not add
  test-only seams, because the tests would stop exercising the shipped screen.
- Split a file over the line limit at an existing feature, state-machine, or lifecycle seam, without growing its public or
  package interface.
- Mirror ownership in tests: presentation and Compose logic in `app/src/test`, IPC, trust, and persistence in `logic`, and
  provider parsers in the source repository. Every test runs on the JVM; do not add an `androidTest` suite.

## Safety rules

- Never render unsanitized remote HTML, compile untrusted TeX in the app process, silently upload a paper, load third-party
  DEX, JAR, or JavaScript into the host, or expose host storage or database paths to an extension,
  because each would run untrusted code in the app or expose the user's data.
- Never invent extracted text, licenses, successful installs, or provider data, because readers take them as fact. Keep
  provenance, license, acquisition time, and the original-PDF fallback independent.
- Bind annotations to an exact canonical document hash and stable anchor. Never move them silently across a manifestation,
  sanitizer, renderer, parser, or PDF revision, because the annotation would then point at different text.
- Use official provider APIs with explicit rate and concurrency policy, and typed offline, 429, unavailable, and
  invalid-response failures. Tests use local fixtures, never the live internet, so they stay repeatable.
- Install an APK only after a verified signed-store record, the full
  [preflight](docs/EXTENSIONS.md#install-and-update-lifecycle), and Android PackageInstaller confirmation,
  so no unverified package installs without the user's approval.
- Keep theme extensions declarative, with a complete validated semantic icon set. The host owns rendering and rejects
  unknown, oversized, or malformed assets.
- Do not add credentials, private endpoints, or redistribution claims without a product and license review, because each
  creates legal or security obligations.
- Preserve coroutine cancellation. Never block the main thread with database, network, parsing, hashing, or Binder work,
  because the UI would freeze.
- Never weaken [`LogicBoundaryTest`](logic/src/test/kotlin/dev/paperreader/logic/architecture/LogicBoundaryTest.kt),
  because it keeps UI and provider code out of `:logic` and enforces the `PaperReaderLogic` facade.

## Verification

- `hostLint` runs the repository checks, including the 600-line limit for production Kotlin. See
  [CI responsibilities](docs/TESTING.md#ci-responsibilities).
- While iterating, run only the affected module or class, for example `.\gradlew.bat :logic:testDebugUnitTest`. Run the
  full gate before a PR. See the [local gate](docs/TESTING.md#local-gate).
- A change that touches only top-level Markdown, `docs/`, `.github/*.md`, issue templates, the license, or
  `.markdownlint-cli2.jsonc` runs the [Markdown gate](docs/TESTING.md#local-gate) and `checkRepoRules`, not the unit tests
  or a build.
- CI runs only on pushes to `main`, so the local gate on the PR head is the pre-merge gate. A verifier runs only the tests
  and probes that the change can reach, on top of that gate.
- Verify in one reused worktree, switched to each head commit with `git switch --detach <sha>`, so Gradle's configuration
  cache and build outputs stay warm. Run one verification at a time in it.
- Test Kotlin stays within 1,000 lines, enforced by `checkMaxFileLines`. Add a test only where the
  [test policy](docs/TESTING.md#test-case-policy) lists one, and replace or shrink a test to make room. A verifier blocks a
  merge for wrong behavior, not for a missing test.
- For a manual device check, report the exact device, API level, and actions.
- Describe shipped behavior in present tense. Label planned or deferred work. Never present a mockup, screenshot, or roadmap
  item as shipped, because readers would take it for a shipped feature.
- Write docs in clear English with sentence-case headings, concrete names, and no placeholders. Keep UI copy in resource
  files. Strip tracking parameters and tool citation tokens from links.

## Local environment

- Debug arXiv source: follow [`docs/EXTENSIONS.md`](docs/EXTENSIONS.md#local-host-development). First run
  `git submodule update --init external/sources`. Then build `external/sources` with
  `-PpaperReaderHostSignerSha256=<same digest>` and `-PpaperReaderSdkPath=<host checkout>`, using the host's AGP version.
- Device, screenshot, and theme-check recipes, including the Git Bash `adb` setup, are in
  [`docs/TESTING.md`](docs/TESTING.md#device-and-screenshot-checks). Verify Neobrutalism colors in both modes against
  [`docs/spec/appearance.md`](docs/spec/appearance.md#visual-preset).
- Start the emulator headless by default (`-no-window -no-audio -no-boot-anim`) to save memory and CPU. Show a window
  only when the user asks to watch.
- Write generated files with LF, as [`.gitattributes`](.gitattributes) requires, even with `core.autocrlf=true`. Stage paths
  explicitly, because `git commit -a` would stage `external/` submodule pointers.
- Never uninstall or clear `dev.paperreader.app`, and never change its app data through `adb shell`, `run-as`, or `su`.
  The package holds the user's library, so use only the `dev.paperreader.app.benchmark` package for uninstall, clear, and data deletion. Reads,
  `adb pull`, and `screencap` stay allowed. A local shell guard may block a command that only mentions one of these, such
  as a commit message containing `-a`; reword or split the command.
- Keep personal agent settings and instructions out of git.
