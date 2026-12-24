# Security policy

PaperReader is pre-1.0.

## Supported versions

Only the latest `main` receives security fixes. No stable release line is supported.

## Reporting a vulnerability

Open a private advisory under **Security > Report a vulnerability** in this GitHub repository.
Never disclose suspected vulnerabilities in public issues, discussions, or pull requests.

Include the affected version or commit, Android version, reproduction steps, expected impact,
and, when safe, a minimal proof of concept. Exclude copyrighted papers, personal library data,
credentials, and other people's information.

Maintainers acknowledge complete reports as soon as practical and coordinate disclosure once a fix is
available. Priorities include provider and redirect validation, HTML sanitization, WebView isolation,
PDF and content URI handling, backup parser bounds, plugin trust and signature checks, and access
to app-private files.

## Current hardening baseline

The host disables cleartext traffic and app backup, uses a `singleTask` launcher with empty task
affinity, and never enables WebView remote debugging.

The Google search WebView runs in a separate process with no file, content, script-bridge, mixed-content, or
third-party-cookie access. It loads only Google resources and passes canonical HTTPS arXiv URLs to the native
importer. Its rules are in [ARCHITECTURE](docs/ARCHITECTURE.md#google-search-webview).

PaperReader cannot publish `arxiv.org/.well-known/assetlinks.json`. To prevent spoofing, it does
not claim arXiv HTTPS URLs as Android App Links. Use in-app Google search or Android share and
import actions.

## MobSF triage

`security.yml` runs MobSF on demand and before each release. Review findings against the host's
local-first threat model. The following exceptions apply.

- Database migrations use fixed, compile-time schema DDL without user input.
- `VISIBLE`, `INVISIBLE`, and `GONE` toggle only loading, search, and reader controls. They never hide secrets.
- The app has no backend credentials or privileged account data. It supports rotating public
  provider endpoints and community extensions. It omits certificate pinning, certificate
  transparency checks, SafetyNet, and root detection.
- Users must be able to capture paper content, so the app allows screenshots.
- Test-only manifests explicitly disable backup and undergo separate scans.

For these cases only, you may mark inapplicable GitHub Code Scanning alerts as `false positive`
or `won't fix`. Record the reason in the alert comment. New high or critical findings outside
this list block release.
