#Requires -Version 7.0
<#
.SYNOPSIS
Creates an encrypted, portable backup of the TV Tools release signing key.

.DESCRIPTION
Verifies the keystore against the expected release certificate, bundles the
keystore with its properties, encrypts the bundle with AES-256-CBC (PBKDF2,
200k iterations), then decrypts it again and compares the keystore hash before
deleting the plaintext temporary copy.

The passphrase is read with Read-Host and is never written to disk, logged, or
passed on a command line. Run it once for every offline medium you keep.

.PARAMETER Destination
Directory on the offline medium, for example E:\backups\tv-tools.

.PARAMETER KeystoreProperties
Path to keystore.properties, relative to the repository root by default.

.PARAMETER Keystore
Path to the release keystore, relative to the repository root by default.
When omitted, storeFile from keystore.properties is used.

.EXAMPLE
pwsh -NoProfile -File scripts/release/backup_signing_key.ps1 -Destination E:\backups\tv-tools

.NOTES
Restore: decrypt with the same OpenSSL command, expand the zip, and place
tvtools-release.jks plus keystore.properties at the repository root.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$Destination,

    [string]$KeystoreProperties = 'keystore.properties',

    [string]$Keystore = '',

    [string]$ExpectedFingerprint = '810cb903ef272f3bb4ad4dcfbe3a5d7b273484a26a16d96480480ad99d634a7b'
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$repoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$propertiesPath = if ([IO.Path]::IsPathRooted($KeystoreProperties)) {
    $KeystoreProperties
} else {
    Join-Path $repoRoot $KeystoreProperties
}

if (-not (Test-Path -LiteralPath $propertiesPath)) {
    throw "keystore.properties not found at $propertiesPath"
}

$properties = @{}
foreach ($line in Get-Content -LiteralPath $propertiesPath) {
    if ($line -match '^\s*([^#=]+?)\s*=\s*(.*)$') {
        $properties[$matches[1].Trim()] = $matches[2].Trim()
    }
}

foreach ($key in @('storeFile', 'storePassword', 'keyAlias', 'keyPassword')) {
    if (-not $properties.ContainsKey($key) -or [string]::IsNullOrWhiteSpace($properties[$key])) {
        throw "keystore.properties is missing $key"
    }
}

$keystorePath = if ($Keystore) {
    if ([IO.Path]::IsPathRooted($Keystore)) { $Keystore } else { Join-Path $repoRoot $Keystore }
} else {
    $stored = $properties['storeFile']
    if ([IO.Path]::IsPathRooted($stored)) { $stored } else { Join-Path $repoRoot $stored }
}

if (-not (Test-Path -LiteralPath $keystorePath)) {
    throw "keystore not found at $keystorePath"
}

$destinationPath = [IO.Path]::GetFullPath($Destination)
if ($destinationPath.TrimEnd('\', '/') -eq $repoRoot.TrimEnd('\', '/') -or
    $destinationPath.StartsWith($repoRoot + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) {
    throw "Destination must be outside the repository so the backup cannot be committed: $destinationPath"
}

$openssl = (Get-Command openssl -ErrorAction SilentlyContinue)?.Source
if (-not $openssl) {
    throw "openssl was not found on PATH. Git for Windows ships one under usr\bin."
}

$keytool = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\keytool.exe' } else { $null }
if (-not $keytool -or -not (Test-Path -LiteralPath $keytool)) {
    $keytoolCommand = Get-Command keytool -ErrorAction SilentlyContinue
    $keytool = $keytoolCommand?.Source
}
if (-not $keytool) {
    throw "keytool was not found. Set JAVA_HOME to a JDK 17 installation."
}

Write-Host "Verifying the release certificate..."
$env:TVTOOLS_KS_PASS = $properties['storePassword']
try {
    $keytoolOutput = & $keytool -list -v -keystore $keystorePath -storepass:env TVTOOLS_KS_PASS 2>&1
} finally {
    Remove-Item Env:TVTOOLS_KS_PASS -ErrorAction SilentlyContinue
}
if ($LASTEXITCODE -ne 0) {
    throw "keytool could not read the keystore"
}
$fingerprintLine = $keytoolOutput | Select-String -Pattern 'SHA256:\s*([0-9A-Fa-f:]+)' | Select-Object -First 1
if (-not $fingerprintLine) {
    throw "keytool did not print a SHA256 fingerprint"
}
$fingerprint = ($fingerprintLine.Matches[0].Groups[1].Value -replace ':', '').ToLowerInvariant()
if ($fingerprint -ne $ExpectedFingerprint.ToLowerInvariant()) {
    throw "Certificate mismatch: found $fingerprint, expected $ExpectedFingerprint"
}

$aliasLine = $keytoolOutput | Select-String -Pattern 'Alias name:\s*(\S+)' | Select-Object -First 1
if ($aliasLine -and $aliasLine.Matches[0].Groups[1].Value -ne $properties['keyAlias']) {
    throw "keyAlias does not match the key inside the keystore"
}

$keystoreHash = (Get-FileHash -LiteralPath $keystorePath -Algorithm SHA256).Hash.ToLowerInvariant()
$stamp = Get-Date -Format 'yyyyMMdd'
$outputName = "tvtools-signing-backup-$stamp.zip.enc"
$outputPath = Join-Path $destinationPath $outputName
if (Test-Path -LiteralPath $outputPath) {
    throw "$outputPath already exists; move it aside or choose another destination"
}

New-Item -ItemType Directory -Force -Path $destinationPath | Out-Null

$tempRoot = Join-Path ([IO.Path]::GetTempPath()) ("tvtools-signing-" + [guid]::NewGuid().ToString('N'))
$bundleDir = Join-Path $tempRoot 'bundle'
$restoreDir = Join-Path $tempRoot 'restore'
New-Item -ItemType Directory -Force -Path $bundleDir, $restoreDir | Out-Null

try {
    Copy-Item -LiteralPath $keystorePath -Destination (Join-Path $bundleDir (Split-Path -Leaf $keystorePath))
    Copy-Item -LiteralPath $propertiesPath -Destination (Join-Path $bundleDir 'keystore.properties')
    @"
TV Tools release signing key
============================

Cert SHA-256 : $fingerprint
Key alias    : $($properties['keyAlias'])
Created      : $((Get-Date).ToString('u'))
Keystore SHA : $keystoreHash

Restore
-------
1. Decrypt with the same passphrase:
   openssl enc -d -aes-256-cbc -pbkdf2 -iter 200000 -md sha256 -in <this file> -out tvtools-signing.zip
2. Expand tvtools-signing.zip.
3. Copy tvtools-release.jks and keystore.properties to the repository root.
4. Verify the certificate:
   keytool -list -v -keystore tvtools-release.jks -storepass <password>
   The SHA256 line must match the value above.

Keep this passphrase somewhere separate from the backup medium.
"@ | Set-Content -LiteralPath (Join-Path $bundleDir 'RESTORE.txt') -Encoding utf8

    $zipPath = Join-Path $tempRoot 'tvtools-signing.zip'
    Compress-Archive -Path (Join-Path $bundleDir '*') -DestinationPath $zipPath -CompressionLevel Optimal

    $first = Read-Host 'Choose a backup passphrase (at least 12 characters)' -AsSecureString
    $second = Read-Host 'Repeat the passphrase' -AsSecureString
    $firstBstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($first)
    $secondBstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($second)
    try {
        $passphrase = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($firstBstr)
        $repeat = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($secondBstr)
        if ($passphrase.Length -lt 12) { throw 'The passphrase must be at least 12 characters.' }
        if ($passphrase -ne $repeat) { throw 'The passphrases do not match.' }

        Write-Host "Encrypting $outputName..."
        $passphrase | & $openssl enc -aes-256-cbc -pbkdf2 -iter 200000 -md sha256 -salt -in $zipPath -out $outputPath -pass stdin
        if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $outputPath)) {
            throw 'openssl encryption failed'
        }

        Write-Host 'Verifying the encrypted copy...'
        $roundTripZip = Join-Path $restoreDir 'roundtrip.zip'
        $passphrase | & $openssl enc -d -aes-256-cbc -pbkdf2 -iter 200000 -md sha256 -in $outputPath -out $roundTripZip -pass stdin
        if ($LASTEXITCODE -ne 0) { throw 'openssl could not decrypt the backup' }

        Expand-Archive -LiteralPath $roundTripZip -DestinationPath $restoreDir -Force
        $restoredHash = (Get-FileHash -LiteralPath (Join-Path $restoreDir (Split-Path -Leaf $keystorePath)) -Algorithm SHA256).Hash.ToLowerInvariant()
        if ($restoredHash -ne $keystoreHash) { throw 'Round-trip verification failed: keystore hash changed' }
    } finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($firstBstr)
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($secondBstr)
    }

    $encryptedHash = (Get-FileHash -LiteralPath $outputPath -Algorithm SHA256).Hash.ToLowerInvariant()
    $size = (Get-Item -LiteralPath $outputPath).Length
    Write-Host ''
    Write-Host 'Backup complete.'
    Write-Host "  file         $outputPath"
    Write-Host "  size         $size bytes"
    Write-Host "  sha256       $encryptedHash"
    Write-Host "  certificate  $fingerprint"
    Write-Host ''
    Write-Host 'Store the passphrase separately from this medium, and test a restore before relying on it.'
} finally {
    Remove-Item -LiteralPath $tempRoot -Recurse -Force -ErrorAction SilentlyContinue
}
