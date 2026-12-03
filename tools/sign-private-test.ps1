# Build and sign a private test APK using a key retained outside the repository.
# Run in an interactive Windows PowerShell terminal. Never send the keystore or password.
[CmdletBinding()]
param([switch]$InitialiseKey)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$keyDir = Join-Path $env:LOCALAPPDATA 'Ordinary\signing'
$key = Join-Path $keyDir 'private-test.p12'
$alias = 'ordinary-private-test'
$studio = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'
if (Test-Path (Join-Path $studio 'bin\java.exe')) { $env:JAVA_HOME = $studio }
if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to JDK 17 or install Android Studio.' }
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
if (-not $env:ANDROID_HOME) {
    if ($env:ANDROID_SDK_ROOT) { $env:ANDROID_HOME = $env:ANDROID_SDK_ROOT }
    else { $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
}
$tools = Join-Path $env:ANDROID_HOME 'build-tools\35.0.0'
$apksigner = Join-Path $tools 'apksigner.bat'
$zipalign = Join-Path $tools 'zipalign.exe'
if (-not (Test-Path $apksigner) -or -not (Test-Path $zipalign)) { throw 'Install Android SDK Build-Tools 35.0.0.' }
if ($InitialiseKey) {
    if (Test-Path $key) { throw 'A signing key already exists. Refusing to overwrite it.' }
    New-Item -ItemType Directory -Force $keyDir | Out-Null
    & (Join-Path $env:JAVA_HOME 'bin\keytool.exe') -genkeypair -storetype PKCS12 -keystore $key -alias $alias -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=Ordinary private testing'
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path $key)) { throw 'Key creation failed.' }
    Write-Host 'Back up this keystore and its password securely, separately from the repository.'
}
if (-not (Test-Path $key)) { throw 'No private test key. Run once with -InitialiseKey, or restore your existing key.' }
& (Join-Path $root 'build.ps1') -Release
$unsigned = Join-Path $root 'app\build\outputs\apk\release\app-release-unsigned.apk'
$outputDir = Join-Path $root 'app\build\private-test'
New-Item -ItemType Directory -Force $outputDir | Out-Null
$aligned = Join-Path $outputDir 'aligned-unsigned.apk'
$signed = Join-Path $outputDir 'ordinary-private-test.apk'
if (Test-Path $signed) { Remove-Item -LiteralPath $signed }
& $zipalign -f 4 $unsigned $aligned
if ($LASTEXITCODE -ne 0) { throw 'APK alignment failed.' }
# apksigner prompts for the keystore password; no command-line secret or repository config.
& $apksigner sign --ks $key --ks-key-alias $alias --out $signed $aligned
if ($LASTEXITCODE -ne 0) { throw 'APK signing failed.' }
& $apksigner verify --verbose --print-certs $signed
if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed.' }
& $zipalign -c 4 $signed
if ($LASTEXITCODE -ne 0) { throw 'Signed APK alignment verification failed.' }
Write-Host "Signed private test APK: $signed"
Get-FileHash -LiteralPath $signed -Algorithm SHA256
