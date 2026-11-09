param([string]$Flutter)

$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
if (-not $Flutter) {
    $localFlutter = Join-Path $project '.toolchains/flutter/bin/flutter.bat'
    $Flutter = if (Test-Path -LiteralPath $localFlutter) { $localFlutter } else { 'flutter' }
}

Push-Location (Join-Path $project 'flutter_dock')
try {
    & $Flutter pub get
    if ($LASTEXITCODE -ne 0) { throw "flutter pub get failed ($LASTEXITCODE)" }
    & $Flutter build aar --no-profile --target-platform android-arm64,android-x64
    if ($LASTEXITCODE -ne 0) { throw "flutter build aar failed ($LASTEXITCODE)" }
} finally {
    Pop-Location
}
