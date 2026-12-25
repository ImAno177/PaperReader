# Domain model

- **PaperWork**: the intellectual work, with canonical identifiers, title, authors, abstract, subjects,
  publication date or year-only value, and provider observations. A known year never implies January 1.
- **PaperManifestation**: a concrete representation or revision, with provider, upstream version, source
  URL, content kind, access, license statement, acquisition time, and original-PDF locator.
- **LocalArtifact**: an app-private original PDF or generated readable artifact, with exact SHA-256, byte size,
  format, generator and sanitizer version, provenance, and creation time.

## Identity rules

- Normalize DOI, modern and legacy arXiv identifiers and revisions, PMID, and PMCID.
- Merge automatically only when two records share an exact canonical identifier. Similar titles are review
  candidates, never merge proof. Fuzzy merging on title or authors is a non-goal.
- Keep provider-specific IDs scoped to their authority. Preserve distinct arXiv manifestations and exact revisions.
- Keep citation counts as timestamped provider observations. Never overwrite canonical metadata.
- Saving an identifier that belongs to more than one work rejects the whole transaction.

Room is the local source of truth. Multi-table mutations and identity merges are transactional.
