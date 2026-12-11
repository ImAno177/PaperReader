#!/usr/bin/env bash
set -euo pipefail

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
workspace_root="$(cd -- "${script_dir}/.." && pwd)"

for repository in sources source-sample theme-sample; do
  repository_path="${workspace_root}/external/${repository}"
  if [[ ! -f "${repository_path}/gradlew" ]]; then
    echo "Missing external/${repository}. Run git submodule update --init --recursive." >&2
    exit 1
  fi
  (
    cd "${repository_path}"
    ./gradlew "-PpaperReaderSdkPath=${workspace_root}" testDebugUnitTest lintDebug assembleDebug --console=plain
  )
done
