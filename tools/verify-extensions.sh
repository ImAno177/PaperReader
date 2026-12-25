#!/usr/bin/env bash
set -euo pipefail

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
workspace_root="$(cd -- "${script_dir}/.." && pwd)"
repository_path="${workspace_root}/external/sources"

if [[ ! -f "${repository_path}/gradlew" ]]; then
  echo "Missing external/sources. Run git submodule update --init external/sources." >&2
  exit 1
fi
cd "${repository_path}"
./gradlew "-PpaperReaderSdkPath=${workspace_root}" testDebugUnitTest lintDebug assembleDebug --console=plain
