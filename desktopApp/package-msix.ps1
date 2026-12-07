$ErrorActionPreference = 'Stop'

$distribution = $env:NUMBIEX_DESKTOP_DISTRIBUTION
$output = $env:NUMBIEX_MSIX_OUTPUT
$version = $env:NUMBIEX_MSIX_VERSION
$projectDir = $PSScriptRoot
$manifestTemplate = Join-Path $projectDir 'src\main\msix\AppxManifest.xml'
$logoSource = Join-Path $projectDir 'src\main\resources\numbiex.png'

foreach ($requiredPath in @($distribution, $manifestTemplate, $logoSource)) {
    if (-not (Test-Path -LiteralPath $requiredPath)) {
        throw "Required MSIX input was not found: $requiredPath"
    }
}

if ($version -notmatch '^\d+\.\d+\.\d+\.\d+$') {
    throw "MSIX version must have four numeric components; received '$version'."
}

$sdkRoot = Join-Path ${env:ProgramFiles(x86)} 'Windows Kits\10\bin'
$makeAppx = Get-ChildItem -LiteralPath $sdkRoot -Filter makeappx.exe -Recurse -ErrorAction SilentlyContinue |
    Where-Object { $_.FullName -match '\\x64\\makeappx\.exe$' } |
    Sort-Object -Property FullName -Descending |
    Select-Object -First 1

if (-not $makeAppx) {
    $appCertificationKit = Join-Path $sdkRoot 'App Certification Kit\makeappx.exe'
    if (Test-Path -LiteralPath $appCertificationKit) {
        $makeAppx = Get-Item -LiteralPath $appCertificationKit
    }
}

if (-not $makeAppx) {
    throw 'MakeAppx.exe was not found. Install the Windows 10/11 SDK (Deployment Tools), then rerun :desktopApp:packageMsix.'
}

$buildRoot = Join-Path $projectDir 'build\compose'
$staging = Join-Path $buildRoot ("msix-staging-" + [guid]::NewGuid().ToString('N'))
$payload = Join-Path $staging 'Numbiex'
$assets = Join-Path $staging 'Assets'
$outputDirectory = Split-Path -Parent $output

New-Item -ItemType Directory -Path $payload -Force | Out-Null
New-Item -ItemType Directory -Path $assets -Force | Out-Null
New-Item -ItemType Directory -Path $outputDirectory -Force | Out-Null
Get-ChildItem -LiteralPath $distribution -Force | Copy-Item -Destination $payload -Recurse

$manifest = Get-Content -LiteralPath $manifestTemplate -Raw
$manifest.Replace('__VERSION__', $version) |
    Set-Content -LiteralPath (Join-Path $staging 'AppxManifest.xml') -Encoding utf8

Add-Type -AssemblyName System.Drawing
$source = [System.Drawing.Image]::FromFile($logoSource)

function Write-LogoAsset([string]$path, [int]$width, [int]$height, [int]$logoSize) {
    $bitmap = [System.Drawing.Bitmap]::new($width, $height)
    $graphics = [System.Drawing.Graphics]::FromImage($bitmap)
    try {
        $graphics.Clear([System.Drawing.Color]::FromArgb(255, 244, 241, 233))
        $graphics.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
        $graphics.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::HighQuality
        $left = [int](($width - $logoSize) / 2)
        $top = [int](($height - $logoSize) / 2)
        $graphics.DrawImage($source, $left, $top, $logoSize, $logoSize)
        $bitmap.Save($path, [System.Drawing.Imaging.ImageFormat]::Png)
    } finally {
        $graphics.Dispose()
        $bitmap.Dispose()
    }
}

try {
    Write-LogoAsset (Join-Path $assets 'StoreLogo.png') 50 50 50
    Write-LogoAsset (Join-Path $assets 'Square44x44Logo.png') 44 44 44
    Write-LogoAsset (Join-Path $assets 'Square150x150Logo.png') 150 150 150
    Write-LogoAsset (Join-Path $assets 'Square310x310Logo.png') 310 310 310
    Write-LogoAsset (Join-Path $assets 'Wide310x150Logo.png') 310 150 150
} finally {
    $source.Dispose()
}

& $makeAppx.FullName pack /v /h SHA256 /d $staging /p $output /o
if ($LASTEXITCODE -ne 0) {
    throw "MakeAppx failed with exit code $LASTEXITCODE."
}

Write-Output "Created unsigned Store package: $output"
