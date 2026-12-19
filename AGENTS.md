# PaperReader contributor instructions

Ship the smallest complete change, preserve user work, and never present a stub as a production
feature.

## Read before changing

- [`docs/SPEC.md`](docs/SPEC.md): product behavior, identity rules, limits, and deferred scope. Read
  it before changing domain models, providers, the reader, backup, or persistence.
- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md): module ownership, dependency direction, and the
  `PaperReaderLogic` facade rule.
- [`docs/EXTENSIONS.md`](docs/EXTENSIONS.md): extension contracts, signed stores, trust checks, and
  the `external/` submodules, which keep their own remotes and release ownership.
- [`docs/TESTING.md`](docs/TESTING.md): toolchain, gate commands, emulator reuse, and test policy.
- [`CONTRIBUTING.md`](CONTRIBUTING.md#development-workflow): branch names, commit and PR types, one
  concern per branch, and the changelog format.

Update the document that owns a decision when the decision changes. Link to a contract instead of
restating it.

## Code organization

- Keep route wiring and adaptive shell policy in `PaperReaderApp.kt`. Destination screens do not own
  navigation-controller orchestration.
- Put each root destination or More branch in `ui/screen/<Feature>Screen.kt`, with its private cards,
  dialogs, labels, and presentation transformations beside it.
- Move a visual helper to `ui/components` only when two features share the same behavior and
  interface. Do not add pass-through wrappers, one-implementation interfaces, or speculative packages
  or modules.
- Keep screen interfaces stable and state-driven. Navigation and Compose tests call the same root
  screen interface; do not add test-only seams.
- Split a file over the line limit at an existing feature, state-machine, or lifecycle seam, without
  growing its public or package interface.
- Mirror ownership in tests: presentation logic in `app/src/test`, Android semantics and geometry in
  `app/src/androidTest`, IPC, trust, and persistence in `logic`, and provider parsers in the source
  repository.

## Safety rules

- Never render unsanitized remote HTML, compile untrusted TeX in the app process, silently upload a
  paper, load third-party DEX, JAR, or JavaScript into the host, or expose host storage or database
  paths to an extension.
- Never invent extracted text, licenses, successful installs, or provider data. Keep provenance,
  license, acquisition time, and the original-PDF fallback independent.
- Bind annotations to an exact canonical document hash and stable anchor. Never move them silently
  across a manifestation, sanitizer, renderer, parser, or PDF revision.
- Use official provider APIs with explicit rate and concurrency policy and typed offline, 429,
  unavailable, and invalid-response failures. Tests use local fixtures, never live internet.
- Install an APK only after a verified signed-store record, the full preflight in
  [`docs/EXTENSIONS.md`](docs/EXTENSIONS.md#install-and-update-lifecycle), and Android
  PackageInstaller confirmation.
- Keep theme extensions declarative, with a complete validated semantic icon set. The host owns
  rendering and rejects unknown, oversized, or malformed assets.
- Do not add credentials, private endpoints, or redistribution claims without a product and license
  review.
- Preserve coroutine cancellation. Never block the main thread with database, network, parsing,
  hashing, or Binder work.
- Never weaken `LogicBoundaryTest`.

## Verification

- `hostLint` runs `checkMaxFileLines` (production Kotlin at most 600 lines) and `checkRepoRules`
  (no `Utils` files, destructive migrations, lint baselines, analytics SDKs, Markdown em dashes, or
  broken relative Markdown links).
- While iterating, run only the affected module or class, for example
  `.\gradlew.bat :logic:testDebugUnitTest` or one connected class with
  `-Pandroid.testInstrumentationRunnerArguments.class=<class>`. Run the full gate before a PR.
- A change that touches only top-level Markdown, `docs/`, `.github/*.md`, issue templates, or the
  license runs the Markdown gate and `checkRepoRules`, not the unit tests or a build.
- Extend the nearest existing test before adding one ([test policy](docs/TESTING.md#test-case-policy)).
- For connected runs, report the exact device, API level, and actions.
- Describe shipped behavior in present tense and label planned or deferred work. Never present a
  mockup, screenshot, or roadmap item as shipped.
- Write docs in clear English with sentence-case headings, concrete names, and no placeholders. Keep
  UI copy in resource files. Strip tracking parameters and tool citation tokens from links.

## Local environment

- Debug arXiv source: follow
  [`docs/EXTENSIONS.md`](docs/EXTENSIONS.md#local-host-development). Build `external/sources` with `-PpaperReaderHostSignerSha256=<same digest>` and
  `-PpaperReaderSdkPath=<host checkout>`, using the host's AGP version.
- In Git Bash, prefix adb with `MSYS_NO_PATHCONV=1`. Capture screenshots with
  `screencap -p /sdcard/x.png` and `adb pull`; never redirect `exec-out` in PowerShell. Tap elements
  by `uiautomator` text, not coordinates.
- Before trusting a light or dark screenshot, check `theme_mode` in
  `files/datastore/paper-reader-settings.preferences_pb`, and restore any setting you change. Verify
  Neobrutalism colors in both modes against [`docs/SPEC.md`](docs/SPEC.md#information-architecture).
- Write generated files with LF, as [`.gitattributes`](.gitattributes) requires, even with
  `core.autocrlf=true`. Stage paths explicitly, because `git commit -a` would stage `external/`
  submodule pointers.
- [`.claude/hooks/guard_shell.py`](.claude/hooks/guard_shell.py) blocks `git commit -a` and
  uninstalling or clearing `dev.paperreader.app`, which holds the user's library. If it blocks a
  command that only mentions one of these, such as a commit message containing `-a`, reword or split
  the command. A name or flag that the shell builds at run time, such as through a variable, `xargs`,
  or `$'\x..'` escapes, passes the hook. After changing the hook, run `python -I .claude/hooks/test_guard_shell.py`.
- Keep personal settings in the ignored `.claude/settings.local.json` and `CLAUDE.local.md`.
