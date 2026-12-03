param([string]$Serial='', [switch]$Install)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$sdk=$env:ANDROID_HOME
if (-not $sdk) { $sdk=$env:ANDROID_SDK_ROOT }
if (-not $sdk) { $sdk=Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
$adb=Join-Path $sdk 'platform-tools\adb.exe'
if (-not (Test-Path $adb)) { throw 'Install Android Platform Tools first.' }
$devices=@(& $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '^\S+\s+device\s*$' } | ForEach-Object { ($_ -split '\s+')[0] })
if (-not $Serial) { if ($devices.Count -ne 1) { throw 'Connect exactly one authorised emulator or device, or pass -Serial.' }; $Serial=$devices[0] }
if ($devices -notcontains $Serial) { throw 'Selected device is not authorised or online.' }
$pkg='org.relay.home'
$apk=Join-Path $root 'app\build\outputs\apk\debug\app-debug.apk'
$out=Join-Path $root ('evidence\'+(Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Force $out | Out-Null
function Run-Adb([string[]]$ArgsList) { $r=& $adb -s $Serial @ArgsList; if($LASTEXITCODE){throw ('adb failed: '+($ArgsList -join ' '))}; return $r }
if ($Install) { if(-not(Test-Path $apk)){throw 'Build APK first.'}; Run-Adb @('install','-r',$apk) | Set-Content (Join-Path $out 'install.txt') }
if(Test-Path $apk){Get-FileHash $apk -Algorithm SHA256 | Format-List | Out-File (Join-Path $out 'local-apk.txt'); (Get-Item $apk).Length | Add-Content (Join-Path $out 'local-apk.txt')}
# A local APK checksum does not prove the installed app is identical unless it was installed above.
@('ro.product.model','ro.build.version.release','ro.build.version.sdk') | ForEach-Object { "$_ = $(Run-Adb @('shell','getprop',$_))" } | Set-Content (Join-Path $out 'device.txt')
Run-Adb @('shell','dumpsys','package',$pkg) | Set-Content (Join-Path $out 'package.txt')
$times=1..5 | ForEach-Object { Run-Adb @('shell','am','force-stop',$pkg) | Out-Null; Run-Adb @('shell','am','start','-W','-n',"$pkg/.HomeActivity"); Start-Sleep -Seconds 1 }
$times | Set-Content (Join-Path $out 'startup.txt')
Start-Sleep -Seconds 60
Run-Adb @('shell','dumpsys','meminfo',$pkg) | Set-Content (Join-Path $out 'memory.txt')
# Log only the target process, if present. Review for private data before sharing.
$pidText=(Run-Adb @('shell','pidof',$pkg) | Select-Object -First 1)
if($pidText -match '^\d+$'){Run-Adb @('logcat','-d',"--pid=$pidText",'-s','AndroidRuntime') | Set-Content (Join-Path $out 'runtime.txt')}
Write-Host "Evidence: $out. Review before sharing. Startup/memory are diagnostic, not a full usability or hardware test."
