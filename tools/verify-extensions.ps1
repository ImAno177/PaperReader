$ErrorActionPreference = 'Stop'
$workspaceRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$repositoryPath = Join-Path $workspaceRoot 'external/sources'

if (-not (Test-Path -LiteralPath (Join-Path $repositoryPath 'gradlew.bat') -PathType Leaf)) {
    throw 'Missing external/sources. Run git submodule update --init external/sources.'
}
Push-Location -LiteralPath $repositoryPath
try {
    & .\gradlew.bat "-PpaperReaderSdkPath=$workspaceRoot" testDebugUnitTest lintDebug assembleDebug --console=plain
    if ($LASTEXITCODE -ne 0) {
        throw "Extension verification failed in external/sources (exit $LASTEXITCODE)."
    }
} finally {
    Pop-Location
}
