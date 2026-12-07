$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent $PSScriptRoot
Push-Location $repoRoot
try {
    $version = (Get-Content androidApp/build.gradle.kts -Raw | Select-String 'versionName\s*=\s*"([^"]+)"').Matches.Groups[1].Value
    if (-not $version) { throw 'Could not read androidApp versionName.' }

    Write-Host 'Building Android preview and release APKs, Windows MSI, and web viewer...'
    & .\gradlew.bat --no-daemon :androidApp:assembleDebug :androidApp:assembleRelease :desktopApp:packageMsi
    if ($LASTEXITCODE -ne 0) { throw "Gradle packaging failed with exit code $LASTEXITCODE." }
    & npm.cmd run build
    if ($LASTEXITCODE -ne 0) { throw "Web production build failed with exit code $LASTEXITCODE." }

    $stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
    $packageDirectory = Join-Path $repoRoot "build/release-packages/$version-$stamp"
    New-Item -ItemType Directory -Path $packageDirectory -Force | Out-Null
    Copy-Item 'androidApp/build/outputs/apk/debug/androidApp-debug.apk' (Join-Path $packageDirectory 'Numbiex-Android-preview-debug.apk')

    $releaseApk = Get-ChildItem 'androidApp/build/outputs/apk/release' -Filter '*.apk' | Select-Object -First 1
    if ($releaseApk) {
        $sdkBuildTools = Get-ChildItem (Join-Path $env:LOCALAPPDATA 'Android/Sdk/build-tools') -Directory -ErrorAction SilentlyContinue |
            Sort-Object Name -Descending | Select-Object -First 1
        $signer = if ($sdkBuildTools) { Join-Path $sdkBuildTools.FullName 'apksigner.bat' } else { $null }
        $signed = $false
        if ($signer -and (Test-Path -LiteralPath $signer)) {
            & $signer verify $releaseApk.FullName 2>$null
            $signed = $LASTEXITCODE -eq 0
        }
        $apkName = if ($signed) { 'Numbiex-Android-release.apk' } else { 'Numbiex-Android-release-unsigned.apk' }
        Copy-Item $releaseApk.FullName (Join-Path $packageDirectory $apkName)
    }

    $msi = Get-ChildItem 'desktopApp/build/compose/binaries' -Filter '*.msi' -Recurse | Select-Object -First 1
    if (-not $msi) { throw 'The Windows MSI was not produced.' }
    Copy-Item $msi.FullName (Join-Path $packageDirectory 'Numbiex-Windows-x64.msi')
    Compress-Archive -Path 'webApp/dist/*' -DestinationPath (Join-Path $packageDirectory 'Numbiex-Web-share-viewer.zip') -Force

    Get-ChildItem $packageDirectory -File | Get-FileHash -Algorithm SHA256 |
        ForEach-Object { "$($_.Hash.ToLower())  $([IO.Path]::GetFileName($_.Path))" } |
        Set-Content (Join-Path $packageDirectory 'SHA256SUMS.txt') -Encoding utf8

    Write-Host "Packages are ready in: $packageDirectory"
    Write-Host 'The debug APK is installable as a preview. The release APK is production-installable only when release signing is configured.'
} finally {
    Pop-Location
}
