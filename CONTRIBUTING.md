# Contributing

For pre-1.0 `main`, open a focused issue before large UI, schema, provider, reader, or dependency changes.

## Ground rules

- Module boundaries: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md#module-ownership). Identity rules:
  [`docs/spec/domain-model.md`](docs/spec/domain-model.md#identity-rules).
- Safety and verification rules: [`AGENTS.md`](AGENTS.md#safety-rules) and [`AGENTS.md`](AGENTS.md#verification).
- UI copy lives in resource files. Base strings are in `app/src/main/res/values/`. Every new string needs a translation in
  each shipped locale, currently `values-vi/`, and a speaker reviews each translation before release. To add a locale,
  create `values-<tag>/`. The App language screen picks it up.

## Development workflow

1. Use one reviewable concern per `<type>/<kebab-case-summary>` branch. Issue numbers are optional, as in
   `fix/425-rss-deleting-bug`. Match the Conventional Commit and PR types to the branch. Choose `feat`, `fix`, `refactor`,
   `chore`, `docs`, `test`, `build`, `ci`, `release`, or `dependency`. Do not prefix branches with a tool, agent, or owner.
   Avoid `dev`, `patch`, and bare names.
2. Extend the nearest contract test for behavior changes. Use the local smoke flow for reversible UI polish. Provider unit
   tests use recorded local fixtures. Reserve live calls for manual checks. See the
   [test policy](docs/TESTING.md#test-case-policy).
3. For persistence changes, bump the Room version by one, write an explicit migration (never a destructive one), commit the
   exported schema, and add a migration test. Reflect changed decisions in the feature file under `docs/spec/`, `docs/ARCHITECTURE.md`, or
   `docs/EXTENSIONS.md`.
4. Write the squash-merge title as a Conventional Commit that a user can read, for example
   `fix(reader): keep the page when rotating`. The repository keeps no changelog file: `release.yml` builds release notes
   from the merged PR titles.
5. Run the [local gates](docs/TESTING.md#local-gate). For a change only a device can show, also check it on an emulator
   and report the device and API level.
6. Describe user-visible changes, public facade and schema impact, tests, and deferred behavior in the PR. Merge only after
   the gates pass on its head commit and review finds no open issues.

No GitHub status check is required. CI runs on pushes to `main`, not on pull requests. See [CI responsibilities](docs/TESTING.md#ci-responsibilities).

Dependency and build-tool versions belong in [`gradle/libs.versions.toml`](gradle/libs.versions.toml). Compose libraries
follow its BOM. Editor whitespace and line endings follow [`.editorconfig`](.editorconfig) and
[`.gitattributes`](.gitattributes).

Dependabot checks grouped Gradle and GitHub Actions updates at 09:00 ICT on the first and fifteenth of each month, as set in
[`.github/dependabot.yml`](.github/dependabot.yml), which is authoritative. Security-update groups stay separate from minor and
patch updates. Handle urgent fixes outside those review windows.
