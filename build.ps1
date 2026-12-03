param([switch]$Release)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$studio = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'
if (Test-Path (Join-Path $studio 'bin\java.exe')) { $env:JAVA_HOME = $studio }
if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to a JDK 17 installation (or install Android Studio).' }
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
if (-not $env:ANDROID_HOME) {
    if ($env:ANDROID_SDK_ROOT) { $env:ANDROID_HOME = $env:ANDROID_SDK_ROOT }
    else { $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
}
if (-not (Test-Path (Join-Path $env:ANDROID_HOME 'platforms\android-35\android.jar'))) { throw 'Install Android SDK Platform 35 in Android Studio SDK Manager first.' }
$cache = Join-Path $env:LOCALAPPDATA 'RELAY\build-tools'
New-Item -ItemType Directory -Force $cache | Out-Null
$gradle = Join-Path $cache 'gradle-8.9\bin\gradle.bat'
if (-not (Test-Path $gradle)) {
    $zip = Join-Path $cache 'gradle-8.9-bin.zip'
    $url = 'https://services.gradle.org/distributions/gradle-8.9-bin.zip'
    Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $zip
    $expected = (Invoke-WebRequest -UseBasicParsing -Uri "$url.sha256").Content.Trim()
    if ((Get-FileHash $zip -Algorithm SHA256).Hash.ToLowerInvariant() -ne $expected.ToLowerInvariant()) { throw 'Gradle SHA256 mismatch.' }
    Expand-Archive -Path $zip -DestinationPath $cache -Force
}
$task = if ($Release) { ':app:assembleRelease' } else { ':app:assembleDebug' }
& $gradle --no-daemon $task
if ($LASTEXITCODE -ne 0) { throw 'Android build failed. Copy the error output for diagnosis.' }
$relativeApk = if ($Release) { 'app\build\outputs\apk\release\app-release-unsigned.apk' } else { 'app\build\outputs\apk\debug\app-debug.apk' }
$apk = Join-Path $PSScriptRoot $relativeApk
if (-not (Test-Path $apk)) { throw 'Expected APK missing.' }
Write-Host "APK: $apk"
Get-FileHash $apk -Algorithm SHA256
