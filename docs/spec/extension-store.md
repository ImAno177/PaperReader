# Extension ecosystem

Store signing, APK verification, process isolation, and the install lifecycle are in
[EXTENSIONS.md](../EXTENSIONS.md#install-and-update-lifecycle). The app shows installed, available, update, untrusted,
and orphaned states, with these product rules:

- Marketplace lists every release from all trusted stores in one list, with search by extension or store name and a
  Sources or Themes filter. Installs use the same verified queue as Sources. Its Manage stores button opens Sources, where
  stores are added and removed.
- Sources lists each store's releases inside its store card, which opens expanded when no source is installed or the
  store has an update for an installed extension. Untrusted, orphaned, and installed sources follow. Sources has no
  separate list of available sources.
- Compatible updates trigger a notification. The app never installs them automatically.
- A missing store entry marks an installed extension as orphaned. The app does not silently disable or uninstall it.
- A signer mismatch is untrusted and cannot be activated.

The provider repository must publish:

- Four independently signed release APKs.
- A signed registry with compatibility, roles, identifiers, sorts, APK URL, SHA-256, size, and signer certificate fingerprint.
- Deterministic parser and request tests, and static analysis.
- An SPDX SBOM, dependency review, secret scanning, and Dependabot updates twice a month.
- A release workflow that updates the registry only after signed APK verification succeeds.
