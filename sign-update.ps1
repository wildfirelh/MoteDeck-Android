#Requires -Version 7.2
#Requires -PSEdition Core
using namespace System.Security.Cryptography
using namespace System.Security.Cryptography.X509Certificates

# Called by build-apk.ps1 after APK signature verification.
param(
    [Parameter(Mandatory)] [string] $PackageName,
    [Parameter(Mandatory)] [ValidatePattern('^\d+\.\d+\.\d+$')] [string] $VersionName,
    [Parameter(Mandatory)] [ValidateRange(1,2147483647)] [int] $VersionCode,
    [Parameter(Mandatory)] [ValidatePattern('^[a-fA-F0-9]{64}$')] [string] $ApkCertificateSha256
)

$ErrorActionPreference = 'Stop'
if (-not $IsWindows) { throw 'This local signing script uses Windows DPAPI.' }
$keys = Join-Path $HOME '.android\motedeck-local'
$store = Join-Path $keys 'release.p12'
$secret = Join-Path $keys 'password.dpapi'
if (!(Test-Path -LiteralPath $store -PathType Leaf) -or !(Test-Path -LiteralPath $secret -PathType Leaf)) {
    throw 'Both the original signing key and its DPAPI password are required.'
}

$utf8 = [Text.UTF8Encoding]::new($false, $true)
$notes = [IO.File]::ReadAllText((Join-Path $PSScriptRoot 'release-notes.txt'), $utf8).Trim()
if (!$notes) { throw 'Release notes are empty.' }
$apk = Get-Item -LiteralPath (Join-Path $PSScriptRoot "dist\MoteDeck-Android-$VersionName.apk")
$sha256 = (Get-FileHash -Algorithm SHA256 -LiteralPath $apk.FullName).Hash.ToLowerInvariant()
$checksum = [IO.File]::ReadAllText($apk.FullName + '.sha256').Trim()
if ($checksum -cne "$sha256  $($apk.Name)") { throw 'The APK checksum does not match its SHA-256 file.' }

$release = [ordered]@{
    package = $PackageName
    version = $VersionName
    code = $VersionCode
    size = $apk.Length
    sha256 = $sha256
    notes = $notes
}
$payload = $utf8.GetBytes((ConvertTo-Json -InputObject $release -Compress))
$hash = [HashAlgorithmName]::SHA256
$padding = [RSASignaturePadding]::Pkcs1
$password = $certificate = $privateKey = $publicKey = $null
try {
    $password = Get-Content -LiteralPath $secret | ConvertTo-SecureString
    $certificate = [X509Certificate2]::new($store, $password, [X509KeyStorageFlags]::EphemeralKeySet)
    if ($certificate.GetCertHashString($hash) -ne $ApkCertificateSha256) {
        throw 'The manifest signing certificate differs from the verified APK signer.'
    }
    $privateKey = [RSACertificateExtensions]::GetRSAPrivateKey($certificate)
    $publicKey = [RSACertificateExtensions]::GetRSAPublicKey($certificate)
    if (!$privateKey -or !$publicKey) { throw 'An RSA key pair is required.' }
    $signature = $privateKey.SignData($payload, $hash, $padding)
    $envelope = [ordered]@{
        payload = [Convert]::ToBase64String($payload)
        signature = [Convert]::ToBase64String($signature)
    } | ConvertTo-Json -Compress

    # Verify the exact bytes a client will decode, without reserializing the payload.
    $decoded = ConvertFrom-Json -InputObject $envelope
    if (!$publicKey.VerifyData([Convert]::FromBase64String($decoded.payload),
            [Convert]::FromBase64String($decoded.signature), $hash, $padding)) {
        throw 'Update manifest signature verification failed.'
    }
} finally {
    if ($publicKey) { $publicKey.Dispose() }
    if ($privateKey) { $privateKey.Dispose() }
    if ($certificate) { $certificate.Dispose() }
    if ($password) { $password.Dispose() }
}

$manifest = Join-Path $PSScriptRoot 'update.json'
[IO.File]::WriteAllText($manifest, $envelope, $utf8)
Write-Output "Signed and verified $manifest"
