# Library transfer

Settings > Data and backup holds these formats. Every import shows a preview and changes the library only after confirmation.

## Backup formats

**Metadata backup** holds library metadata, collections, tags, reading state, bookmarks, and annotations. Its existing format
stays supported. Each work lists its tag names. The year-only date field is optional, so the wire version does not change.
A backup without tag data restores with no tags. A restore reuses a tag whose name matches ignoring case. A paper already at
its 50-tag limit keeps its tags, and each restored tag that does not fit is reported as a `tag_limit_reached` restore conflict.
Metadata backup also carries each paper's note and its Read later position as optional fields. A backup without them restores
with no note and no queue entry. A restored note never replaces a note already on the device; it fills only a paper that has none.
Restored queue entries append in backup position order, and a paper already queued keeps its place.
Metadata backup excludes PDFs, readable HTML caches, extension APKs, credentials, and local filesystem paths.

**Full library backup** contains `library.json`, `metadata.backup`, and generated `documents/*.pdf` entries. PDFs are streamed
and checked against their recorded byte length and SHA-256. Restore validates the whole archive before the preview, then commits
metadata and PDF references in one database transaction. Existing local PDFs are kept even when the incoming hash differs. A
stored path whose file no longer exists is repaired from the backup. A path whose existence cannot be determined is kept.
Annotations keep their exact hash and anchors and work only with the matching document. Readable HTML and its assets are
excluded and may need to be fetched again.

Full backups allow at most 1,000 PDFs, 200 MiB per PDF, 512 KiB of manifest data, 10 MiB of metadata, and 2 GiB each of
compressed and expanded archive data. Retained staging ZIPs share a 4 GiB quota. One active extraction can additionally require
up to 2 GiB. A staged restore expires after 24 hours and survives process recreation. Keep enough app-private storage free for
this staging.

Android's document picker selects the destination. A failed write can leave an incomplete file, because the app cannot replace
a document provider's file atomically. Remove it before retrying. Backup archives are not encrypted.

## Bibliographies

BibTeX and RIS exchange titles, authors, canonical DOI, arXiv, PMID, and PMCID identifiers, abstracts, publication dates, and safe
HTTP(S) source links. Exports write paper tags as the BibTeX `keywords` field and as repeated RIS `KW` lines. Imports do not read
keywords. Imports and exports are bounded to 8 MiB and 20,000 records. They transfer no PDFs, annotations, or tags on import.

BibTeX exports use `Family, Given` when both name parts are available and contain no commas, braces, or standalone `and`.
Imports keep both parts for this form. Braced names stay literal, including organizations with `and` in their names.
Exports keep display-only names in braces without guessing a family name.

The BibTeX subset uses literal field values. It does not execute TeX or expand macros, string concatenation, or external resources.
Malformed, conflicting, oversized, or unsupported input fails before import. RIS supports repeated authors, multiline abstracts, and
consistent alternate title and date fields. RIS fields that the import does not read may repeat and are ignored. RIS dates may use
the `YYYY/MM/DD/other` form with empty trailing parts. A leading UTF-8 byte order mark is ignored. RIS export replaces line breaks
in titles, author names, and keywords with spaces and preserves them in abstracts as indented continuation lines.
This includes Unicode next line (U+0085), line separator (U+2028), and paragraph separator (U+2029).
A round trip does not preserve unknown fields.

Exact canonical aliases determine matches. Similar titles never merge automatically. Records whose aliases refer to multiple
existing works are skipped. Records without scholarly identifiers get a stable local import identity, so re-importing creates no
copy. Imports recheck identity at confirmation and process records one at a time. A failure after partial progress reports that
state and can be retried.

Full publication dates and year-only values are preserved. A month without a day is reduced to its known year with a preview
warning, because the domain does not store month-only dates. No missing date component is invented.

## Notes

Markdown export includes annotated papers and papers that have only a paper note. A paper note appears in its own
`Paper note` section. Each exported paper includes its note text, exact quotes, canonical identifiers, document SHA-256, block and offset anchors,
page numbers when known, and surrounding quote context. Text is escaped as literal blocks. It is a read-only export, not a note-import
or cross-revision re-anchoring format.

The destination picker follows [Android document access](https://developer.android.com/training/data-storage/shared/documents-files).
The BibTeX subset follows the [BibTeX documentation](https://mirror.math.princeton.edu/pub/CTAN/biblio/bibtex/base/btxdoc.pdf) only
where stated above. ZIP extraction uses bounded generated paths in a private empty directory, per
[Android's ZIP path traversal guidance](https://developer.android.com/privacy-and-security/risks/zip-path-traversal).
