# Contributing

For pre-1.0 `main`, open a focused issue before large UI, schema, provider, reader, or dependency changes.

## Ground rules

- Module boundaries and dependency direction: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md#module-ownership).
- Domain identity rules (`PaperWork`, `PaperManifestation`, provider records, and exact aliases):
  [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md#domain-and-persistence).
- Safety rules, including the ban on weakening `LogicBoundaryTest`, are in
  [`AGENTS.md`](AGENTS.md#safety-rules). Verification and test rules are in
  [`AGENTS.md`](AGENTS.md#verification).
- Keep production UI copy in resource files. Base strings live in `app/src/main/res/values/`. Every
  new string needs an entry in every shipped locale, currently `values-vi/`, and a speaker reviews each
  translation before release. To add a locale, create `values-<tag>/` with its translations; AGP
  generates the locale list from those folders and the App language screen picks it up.

## Development workflow

1. Use one reviewable concern per `<type>/<kebab-case-summary>` branch. Issue numbers are optional,
   as in `fix/425-rss-deleting-bug`. Match the Conventional Commit and PR types to the branch.
   Choose `feat`, `fix`, `refactor`, `chore`, `docs`, `test`, `build`, `ci`, `release`, or `dependency`.
   Never prefix branches with a tool, agent, or owner. Avoid `dev`, `patch`, and bare names.
2. Extend the nearest contract test for behavior changes. Use the local smoke flow for reversible UI
   polish. Provider unit tests require recorded local fixtures. Reserve live calls for manual checks.
3. Update exported Room schemas and migrations for persistence changes. Reflect changed decisions in
   `docs/SPEC.md`, `docs/ARCHITECTURE.md`, or `docs/EXTENSIONS.md`.
4. Record user-visible, public API, schema, security, build, or CI changes in `CHANGELOG.md`.
   Under `Unreleased`, group entries by Added, Changed, Fixed, Removed, Security, or Build.
   Use dated semantic-version headings only after tagging a release.
5. Run the [Markdown and local host gates](docs/TESTING.md). For Android runtime or UI changes,
   also run the connected gate and report the device and API level.
6. Describe user-visible changes, public facade and schema impact, tests, and deferred behavior in
   the PR. Merge only after the gates pass on its head commit and review finds no open issues.

No GitHub status check is required. Run CI on demand with `gh workflow run android-ci.yml --ref <branch>`.
Releases run the Android gate and `security.yml` before publishing. A dry run (`dry_run=true`)
runs the same checks without publishing.

Dependency and build-tool versions belong in [`gradle/libs.versions.toml`](gradle/libs.versions.toml).
Keep Compose libraries governed by its BOM. Editor whitespace and line endings follow
[`.editorconfig`](.editorconfig) and [`.gitattributes`](.gitattributes).

Dependabot checks grouped Gradle and GitHub Actions updates at 09:00 ICT on the first and fifteenth of
each month. The schedule in [`.github/dependabot.yml`](.github/dependabot.yml) is authoritative.
Security-update groups stay separate from minor and patch updates; handle urgent fixes outside those
review windows.
