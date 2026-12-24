# PaperReader

Discover, save, and read scholarly papers on Android 9 (API 28) or newer.
PaperReader is a local-first, pre-1.0 app.

[![Android CI](https://github.com/ImAno177/PaperReader/actions/workflows/android-ci.yml/badge.svg)](https://github.com/ImAno177/PaperReader/actions/workflows/android-ci.yml)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

[PaperReader website](https://imano177.github.io/paperreader-site/)

## Features

- Search Semantic Scholar, arXiv, and Europe PMC through source extensions. Crossref adds metadata for exact DOI matches.
- Read supported arXiv papers in a mobile layout, with figures, equations, search, highlights, and notes. Open original PDFs
  or import local PDFs.
- Organize papers with collections, bookmarks, reading history, and saved searches.
- Back up metadata and PDFs, exchange BibTeX and RIS bibliographies, and export Markdown notes.
- Choose built-in themes or verified theme extensions.

Library data and reading state stay local. PaperReader requires no account and includes no analytics or advertising SDK.
The [product behavior](docs/SPEC.md#implemented-features) page lists every shipped feature.

## Screenshots

<p align="center">
  <img src="docs/screenshots/library.png" width="30%" alt="PaperReader library" />
  <img src="docs/screenshots/discover.png" width="30%" alt="PaperReader discovery results" />
  <img src="docs/screenshots/mobile-reader.png" width="30%" alt="PaperReader mobile paper reader" />
</p>

These are captures of the running debug app on an emulator, not design mockups.

## Build

Use the toolchain pinned in [`gradle/libs.versions.toml`](gradle/libs.versions.toml). Run this at the repository root.

```powershell
.\gradlew.bat :app:assembleDebug
```

Gradle writes `app/build/outputs/apk/debug/app-debug.apk`. Unit tests, lint, and connected checks are in
[Testing](docs/TESTING.md).

## Get started

1. Install compatible signed source extensions from [PaperReader-sources](https://github.com/ImAno177/PaperReader-sources)
   to enable online search.
2. Search by title, phrase, DOI, arXiv ID, PMID, or PMCID, then save a paper to your Library.
3. Choose **Read** for supported mobile documents or open the original PDF.
   Download documents to read offline.

## Documentation and support

- [Product behavior and limits](docs/SPEC.md)
- [Module boundaries](docs/ARCHITECTURE.md)
- [Extension contracts, installation, and trust](docs/EXTENSIONS.md)
- [Source, theme, and site checkouts](docs/EXTENSIONS.md#workspace-checkouts)
- [Development workflow](CONTRIBUTING.md)
- [Release history](https://github.com/ImAno177/PaperReader/releases)
- [Bugs and questions](https://github.com/ImAno177/PaperReader/issues)
- [Private vulnerability reports](SECURITY.md)

Licensed under [Apache 2.0](LICENSE). See [NOTICE](NOTICE) and
[third-party notices](THIRD_PARTY_NOTICES.md) for attributions.
