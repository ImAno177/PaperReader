# Development workspace

Status: implemented. This workspace pins related repositories without combining their Android
modules, Git histories, or release permissions. Host-only builds do not require submodule checkout.

## Get the repositories

From an existing PaperReader checkout:

```powershell
git submodule update --init --recursive
git submodule status
```

| Checkout | Repository and purpose |
| --- | --- |
| `external/sources` | [Official sources](https://github.com/ImAno177/PaperReader-sources), the four provider APKs and signed store |
| `external/source-sample` | [Source sample](https://github.com/ImAno177/PaperReader-source-sample), a source SDK example |
| `external/theme-sample` | [Theme sample](https://github.com/ImAno177/PaperReader-theme-sample), a declarative theme SDK example |
| `external/site` | [Product site](https://github.com/ImAno177/paperreader-site), the public website and user guides |

Use each repository's own instructions and checks. Commit and push a related repository's changes
there first, then update its gitlink in PaperReader. Do not advance every submodule to an unreviewed
remote head or add provider modules to the host's `settings.gradle.kts`.

## Verify Android compatibility

With the JDK and SDK from the [host testing guide](TESTING.md#local-gate), these commands run JVM
tests, debug lint, and debug assembly in the three extension repositories against this checkout's
SDK:

```bash
./tools/verify-extensions.sh
```

On Windows PowerShell:

```powershell
.\tools\verify-extensions.ps1
```

The scripts do not install APKs or use release signing keys, and default extension builds trust no
host certificate. The host and each extension verify the other package's actual certificate
([trust boundary](EXTENSIONS.md#trust-and-data-boundary)). For a runnable debug pair, follow
[local host development](EXTENSIONS.md#local-host-development).

The site has its own package manager and deployment workflow in its README. Host Markdown lint
excludes `external/`, because each repository owns its docs.
