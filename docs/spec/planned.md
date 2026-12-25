# Planned and deferred

Nothing in this section ships. Deferred behavior stays explicit in the UI and in typed failures. The app never invents paper
text, licenses, successful installs, or provider data.

## Non-goals for 1.0

- Silent, privileged, root, or Shizuku extension installation.
- Loading third-party DEX, JAR, or JavaScript in the host process.
- Rendering arbitrary remote HTML or compiling untrusted TeX in the app process.
- Cloud-only paper parsing, fabricated extracted text, or inferred content licenses.
- Fuzzy automatic merging based only on title or authors.
- Full collaboration, social features, or hosted sync.

## Deferred features

- Text highlights in the original PDF viewer, until the PDF renderer exposes a stable selection or source-map contract.
- Page 1 alone as a cover in two-page spreads, until the PDF viewer exposes a layout hook. The viewer 1.0.0-beta01 pairs
  pages from page 1 and offers no public way to change that.
- Provider API keys, if later supported. They would use Android-protected storage and never enter backups.
- Isolated TeX conversion and PDF reflow extraction beyond the verified arXiv HTML path.
- OCR and cross-revision annotation re-anchoring.
- Publisher signing-key rotation and a public extension review and moderation process.
- Automatic backup or sync, and user-selectable storage locations.
- Background playback and a media session for read aloud.

## Planned topic classification service

Topic classification on Cloudflare will run as an independent service with its own deployment and release cycle. PaperReader
may request a topic suggestion through an optional API when on-device classification is inconclusive. The Android app will
generate covers and store results locally, so browsing and reading work without the service.
