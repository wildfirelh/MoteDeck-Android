#Requires -Version 7.2
#Requires -PSEdition Core
$ErrorActionPreference = 'Stop'
if (-not $IsWindows) { throw 'This local signing script uses Windows DPAPI.' }
if (-not $env:ANDROID_HOME) { throw 'Set ANDROID_HOME first.' }
$tools = Join-Path $env:ANDROID_HOME 'build-tools\36.0.0'
$signer = Join-Path $tools 'apksigner.bat'
$aapt = Join-Path $tools 'aapt2.exe'
if (!(Test-Path -LiteralPath $signer) -or !(Test-Path -LiteralPath $aapt)) {
    throw 'Install Android Build Tools 36.0.0 first.'
}
$keys = Join-Path $HOME '.android\motedeck-local'
$store = Join-Path $keys 'release.p12'
$secret = Join-Path $keys 'password.dpapi'
$hasKey = Test-Path -LiteralPath $store -PathType Leaf
if ($hasKey -ne (Test-Path -LiteralPath $secret -PathType Leaf)) {
    throw 'Incomplete signing identity. Restore the original release.p12 and password.dpapi together.'
}

$gradle = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'app\build.gradle') -Raw
function Get-ReleaseField([string]$Name, [string]$Pattern) {
    $fields = [regex]::Matches($gradle, "(?m)^[ \t]*$Name[ \t]*(?:=[ \t]*)?$Pattern[ \t]*;?[ \t]*(?://.*)?\r?$")
    if ($fields.Count -ne 1) { throw "Expected one literal $Name in app/build.gradle." }
    return $fields[0].Groups['value'].Value
}
$packageName = Get-ReleaseField applicationId '["''](?<value>[A-Za-z0-9_.]+)["'']'
$versionName = Get-ReleaseField versionName '["''](?<value>(?:0|[1-9]\d*)(?:\.(?:0|[1-9]\d*)){2})["'']'
$versionCode = [int](Get-ReleaseField versionCode '(?<value>[1-9]\d*)')
$target = Join-Path $PSScriptRoot "dist\MoteDeck-Android-$versionName.apk"

Push-Location $PSScriptRoot
try {
    & .\gradlew.bat :app:testDebugUnitTest :app:assembleRelease --console=plain
    if ($LASTEXITCODE) { throw 'Gradle build failed.' }
    $unsigned = 'app\build\outputs\apk\release\app-release-unsigned.apk'
    $badging = @(& $aapt dump badging $unsigned)
    $expected = "package: name='$packageName' versionCode='$versionCode' versionName='$versionName'"
    if ($LASTEXITCODE -or !$badging -or !$badging[0].StartsWith($expected)) {
        throw 'The packaged Android manifest does not match app/build.gradle.'
    }
    New-Item -ItemType Directory -Force -Path 'dist', $keys | Out-Null
    $password = $null
    try {
        if ($hasKey) {
            $password = Get-Content -LiteralPath $secret | ConvertTo-SecureString
        } else {
            $random = [System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32)
            try {
                $password = ConvertTo-SecureString ([Convert]::ToHexString($random)) -AsPlainText -Force
            } finally {
                [Array]::Clear($random, 0, $random.Length)
            }
            ConvertFrom-SecureString $password | Out-File -Encoding ascii -LiteralPath $secret -NoClobber
        }
        $env:MOTE_LOCAL_SIGN = [System.Net.NetworkCredential]::new('', $password).Password
        if (!$hasKey) {
            & keytool -genkeypair -alias motedeck -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=MoteDeck Android Local' -storetype PKCS12 -keystore $store -storepass:env MOTE_LOCAL_SIGN
            if ($LASTEXITCODE) { throw 'Failed to generate local signing key.' }
        }
        & $signer sign --ks $store --ks-key-alias motedeck --ks-pass env:MOTE_LOCAL_SIGN --v4-signing-enabled false --out $target $unsigned
        if ($LASTEXITCODE) { throw 'Signing failed.' }
    } finally {
        $env:MOTE_LOCAL_SIGN = $null
        if ($password) { $password.Dispose() }
    }
    $verification = & $signer verify --verbose --print-certs $target
    if ($LASTEXITCODE) { throw 'APK signature verification failed.' }
    Write-Output $verification
    $certificates = [regex]::Matches(($verification -join [Environment]::NewLine),
        '(?m)^Signer #\d+ certificate SHA-256 digest:\s*([A-Fa-f0-9]{64})\s*$')
    if ($certificates.Count -ne 1) { throw 'Expected exactly one APK signing certificate.' }
    $sum = (Get-FileHash -Algorithm SHA256 -LiteralPath $target).Hash.ToLowerInvariant()
    "$sum  $(Split-Path -Leaf $target)" | Set-Content -Encoding ascii -LiteralPath "$target.sha256"
    & .\sign-update.ps1 -PackageName $packageName -VersionName $versionName -VersionCode $versionCode -ApkCertificateSha256 $certificates[0].Groups[1].Value
    Write-Output "Built $target"
} finally {
    Pop-Location
}
