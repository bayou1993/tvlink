# Verify a signed TV Tools APK and prepare its GitHub release assets.
[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [string]$ApkPath,

    [Parameter(Mandatory)]
    [ValidateSet('beta', 'stable')]
    [string]$Channel,

    [Parameter(Mandatory)]
    [string]$Tag,

    [Parameter(Mandatory)]
    [string]$OutDirectory,

    [string]$AndroidSdk = $env:ANDROID_HOME
)

$ErrorActionPreference = 'Stop'
$expectedSigner = '810cb903ef272f3bb4ad4dcfbe3a5d7b273484a26a16d96480480ad99d634a7b'

if ([string]::IsNullOrWhiteSpace($AndroidSdk)) {
    throw 'Set ANDROID_HOME or specify -AndroidSdk.'
}

$apk = Get-Item -LiteralPath $ApkPath
if ($apk.PSIsContainer -or $apk.Length -lt 1 -or $apk.Length -gt 200MB) {
    throw 'APK must be between 1 byte and 200 MiB.'
}

$buildTools = Join-Path $AndroidSdk 'build-tools/35.0.0'
$apksigner = Join-Path $buildTools 'apksigner'
$aapt = Join-Path $buildTools 'aapt'
if ($IsWindows) {
    $apksigner += '.bat'
    $aapt += '.exe'
}
foreach ($tool in @($apksigner, $aapt)) {
    if (-not (Test-Path -LiteralPath $tool -PathType Leaf)) {
        throw "Android SDK tool missing at $tool."
    }
}

$certificate = & $apksigner verify --print-certs $apk.FullName
if ($LASTEXITCODE -ne 0) {
    throw 'APK signature verification failed.'
}
$certificates = [regex]::Matches(
    ($certificate -join [Environment]::NewLine),
    '(?m)^Signer #\d+ certificate SHA-256 digest:\s*([0-9a-fA-F]{64})\s*$'
)
if ($certificates.Count -ne 1 -or $certificates[0].Groups[1].Value -ne $expectedSigner) {
    throw 'APK signer does not match the TV Tools release certificate.'
}

$badging = & $aapt dump badging $apk.FullName
if ($LASTEXITCODE -ne 0) {
    throw 'APK badging verification failed.'
}
if ($badging -contains 'application-debuggable') {
    throw 'Only non-debuggable APKs can be published.'
}
$identity = [regex]::Match(
    ($badging -join [Environment]::NewLine),
    "(?m)^package: name='([^']+)' versionCode='([1-9]\d*)' versionName='([0-9]+(?:\.[0-9]+){1,3})'"
)
if (-not $identity.Success) {
    throw 'APK package name or version is invalid.'
}

$package = $identity.Groups[1].Value
$versionCode = [long]$identity.Groups[2].Value
$versionName = $identity.Groups[3].Value
if ($versionCode -gt 2100000000) {
    throw 'APK versionCode exceeds the supported range.'
}

$expectedPackage = 'com.tvtools.app'
$expectedTag = "v$versionName"
if ($Channel -eq 'beta') {
    $expectedPackage += '.beta'
    $expectedTag += "-beta.$versionCode"
}
if ($package -cne $expectedPackage) {
    throw "Expected package $expectedPackage. Found $package."
}
if ($Tag -cne $expectedTag) {
    throw "Expected tag $expectedTag. Received $Tag."
}

$releasePath = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutDirectory)
[IO.Directory]::CreateDirectory($releasePath) | Out-Null
$assetName = if ($Channel -eq 'stable') { "TV-Tools-$Tag-release.apk" } else { "TV-Tools-$Tag.apk" }
$asset = Join-Path $releasePath $assetName
$manifest = Join-Path $releasePath 'tv-tools-update.json'
if ((Test-Path -LiteralPath $asset) -or (Test-Path -LiteralPath $manifest)) {
    throw 'Release output exists already. Choose an unused release directory.'
}

[IO.File]::Copy($apk.FullName, $asset, $false)
$checksum = (Get-FileHash -Algorithm SHA256 -LiteralPath $asset).Hash.ToLowerInvariant()
$metadata = [ordered]@{
    schema = 1
    channel = $Channel.ToLowerInvariant()
    versionName = $versionName
    versionCode = $versionCode
    packageId = $package
    apk = $assetName
    sha256 = $checksum
}
$stream = [IO.File]::Open($manifest, [IO.FileMode]::CreateNew)
try {
    $utf8 = [Text.UTF8Encoding]::new($false)
    $manifestBytes = $utf8.GetBytes(($metadata | ConvertTo-Json) + [char]10)
    $stream.Write($manifestBytes, 0, $manifestBytes.Length)
} finally {
    $stream.Dispose()
}

"Verified $package $versionName ($versionCode), SHA-256 $checksum"
