# Third-party notices

PaperReader on `main` uses the open-source components below. Apache-2.0 covers its source code.
See [`NOTICE`](NOTICE) for the project notice. Security CI publishes an SPDX software bill of
materials by commit, and release builds publish one by version.

Gradle build files define the dependency versions. Transitive dependencies retain their original
copyright and license notices. The APK excludes test-only dependencies.

| Gradle dependency | License |
| --- | --- |
| AndroidX, including Room, WorkManager, Compose, Navigation, and PDF | Apache-2.0 |
| Kotlin, kotlinx.coroutines, and kotlinx.serialization | Apache-2.0 |
| OkHttp | Apache-2.0 |
| jsoup | MIT |
| Google Tink | Apache-2.0 |
| Material Components and Material 3 | Apache-2.0 |

## Bundled assets

`tools/generate_paper_icons.py` reproducibly generates `app/src/main/res/drawable/ic_material_symbol_*.xml`
from Material Symbols commit `50f0603134ce7b70b2d71b686cc13e8b57ccb74c`.
The Apache-2.0 text in `LICENSE` covers these icons.

`app/src/main/res/font/dm_sans.ttf` is the unmodified DM Sans variable font from `google/fonts`
commit `5b35b7208dd4100571326fdf37f030b32a524232`, Copyright 2014 The DM Sans Project Authors.
The APK includes the SIL Open Font License 1.1 (OFL) from `app/src/main/assets/licenses/dm-sans-OFL.txt`.

`app/src/main/res/font/figtree.ttf` and `app/src/main/res/font/fraunces.ttf` are the unmodified
Figtree and Fraunces variable fonts from `google/fonts` commit
`ba5b6e57f9ba58c967fbe54dafb5eaa12fcc77c9`. Figtree is Copyright 2022 The Figtree Project Authors,
and Fraunces is Copyright 2018 The Fraunces Project Authors. Both are licensed under the OFL 1.1,
included from `app/src/main/assets/licenses/figtree-OFL.txt` and
`app/src/main/assets/licenses/fraunces-OFL.txt`.

## Paper metadata and content

The source-code license excludes paper metadata and content. Each provider record and downloaded
document retains its source, provenance, copyright, and license status. arXiv metadata and e-prints
have different reuse terms. Europe PMC full-text availability and licenses are assessed per record.
PaperReader grants no rights to redistribute downloaded papers.
