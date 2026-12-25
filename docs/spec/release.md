# Release acceptance

A release candidate is not product-ready until all of these pass:

- Host unit tests, lint, assemble, Semgrep, CodeQL, dependency review, a CycloneDX SBOM of the release runtime classpath,
  release signing, and build provenance and SBOM attestations.
- External provider fixture tests, lint, signed APK and registry verification, and SBOM generation.
- Connected UI tests on a declared emulator or API level, without wiping the existing device.
- A real API audit for Semantic Scholar, Crossref, arXiv, and Europe PMC, with rate-limit-safe requests.
- Install, update, cancel, failure, orphaned, and untrusted extension flows through Android PackageInstaller.
- A download and mobile-reader audit of at least `arXiv:2501.04510` and `arXiv:1706.03762`.
- A copy audit of the English and Vietnamese UI resources, an accessibility scan, a dark and light theme review, and a
  navigation hit-target audit.
- Public repositories, CI, Dependabot, LICENSE and NOTICE, README screenshots, a tagged APK release, and reproducible handoff notes.

Document known limitations and surface them honestly in the UI. A stub, mock provider, unchecked APK, placeholder reader, or
passing screenshot alone does not satisfy this contract. Report vulnerabilities through [`SECURITY.md`](../../SECURITY.md).
Attributions are in [`THIRD_PARTY_NOTICES.md`](../../THIRD_PARTY_NOTICES.md).
