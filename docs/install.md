# Install Ordinary for controlled testing

Updated 18 December 2026. Ordinary is an experimental Android application and optional Home launcher, not a replacement ROM or production-ready phone. Use a spare, security-supported Android phone or emulator with synthetic data. Keep a separate working phone, the stock launcher and essential apps; do not rely on Ordinary for critical alarms or emergency access. No root, unlocked bootloader or replacement firmware is required.

## Choose a tested revision

| Item | Value |
|---|---|
| Integrated development branch | [development/0.8.7](https://github.com/FinAtk/Ordinary/tree/development/0.8.7) |
| Exact source revision | [`0d377cbf8e1ffea40694ba77ac04a2da68711600`](https://github.com/FinAtk/Ordinary/tree/0d377cbf8e1ffea40694ba77ac04a2da68711600) |
| Android application | `org.relay.home`, `0.8.7-dev`, version code 21 |
| Normal minimum | Android 10 (API 29) |
| Tested emulator install/recovery | API 29 and 35; [run 49079499689](https://github.com/FinAtk/Ordinary/actions/runs/49079499689) |
| Current physical-device acceptance | None |

The default `main` branch is an older 0.8.5 source baseline. Do not use its branch ZIP as though it were this tested revision. The Android 8 build is an unqualified experiment. The older `validated-a317e33` prerelease is not this revision and had no attached APK at review time. Draft PR builds are not the integrated baseline. See [current status](../STATUS.md).

## Option A — download the debug APK

1. Sign into GitHub and open the successful [Android build at the integrated revision](https://github.com/FinAtk/Ordinary/actions/runs/49079499671).
2. Under Artifacts, download **ordinary-debug-apk** (artifact ID 16661114471). The archive was recorded as expiring 13 March 2027 UTC; it may be removed earlier. If missing, build from the exact source revision instead. Avoid unrelated mirrors and old PR artifacts.
3. If verifying the downloaded ZIP, compare its SHA-256 with the GitHub artifact metadata: `73293964029444cddf32cc1e18c9bbcb39b04f13a464281bdb06cffa73e27bd2`. This is the archive digest, **not** the extracted APK digest or a maintainer's signing certificate. The review verified metadata, not the downloaded bytes.
4. Extract the ZIP. Locate `app-debug.apk`. Transfer it to the spare device, then open it using the device's file manager and follow the native installer. If Android requires it, temporarily enable installation from that specific trusted source only; turn the setting off afterwards. Do not disable Play Protect or other OS protections. If Android refuses installation, stop and investigate.
5. Open Ordinary from the stock launcher, following First use below.

On Windows, `Get-FileHash -Algorithm SHA256 .\ordinary-debug-apk.zip`; on Linux, `sha256sum ordinary-debug-apk.zip`; on macOS, `shasum -a 256 ordinary-debug-apk.zip`. A different archive layout or digest is not verified by the recorded digest. See [GitHub's artifact download instructions](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/download-workflow-artifacts).

## Option B — build from source

Install Git, JDK 17, Gradle 8.9, Android SDK Platform 35, SDK Build-Tools 35.0.0 and Android SDK Platform-Tools (ADB). Have the SDK licences accepted using the SDK manager. Set `JAVA_HOME` to your JDK, `ANDROID_HOME` to your SDK and put the applicable binaries on PATH. AGP is pinned to 8.7.3. There is no Gradle wrapper at this revision; do not replace the build files to use an arbitrary Gradle version. Network access to the official dependency repositories is required for the first build.

```sh
git clone https://github.com/FinAtk/Ordinary.git
cd Ordinary
git checkout --detach 0d377cbf8e1ffea40694ba77ac04a2da68711600
git rev-parse HEAD
gradle --version
gradle --no-daemon :app:assembleDebug
```

Verify the git hash is exactly the pinned revision and Gradle reports 8.9 with JDK 17 as its runtime. Output: `app/build/outputs/apk/debug/app-debug.apk`.

Windows PowerShell alternative, after reviewing the repository script:

```powershell
powershell -ExecutionPolicy Bypass -File .\build.ps1
```

The override is for that script process only. It downloads Gradle if needed and checks the distribution checksum. The script prefers Android Studio's bundled JBR when it finds it; confirm that the resulting environment uses the tested JDK, or use the manual commands above. See [AGP compatibility](https://developer.android.com/build/releases/agp-8-7-0-release-notes) and [Android Studio SDK instructions](https://developer.android.com/studio/intro/update).

### Install using ADB (optional)

Enable USB debugging temporarily on the spare phone, connect it, and approve the computer on the phone. Confirm the serial from the actual intended device, then substitute it for SERIAL below:

```sh
adb devices
adb -s SERIAL install -r app/build/outputs/apk/debug/app-debug.apk
```

For a downloaded APK, use its real local path. The replace-in-place flag does not make a different signing key compatible. If Android reports signature or version mismatch, stop: do not use downgrade flags, clear data or uninstall to force success. Disable debugging and revoke unused computer authorisations when finished. See [Android Debug Bridge](https://developer.android.com/tools/adb).

### Stable private test signing

CI/debug keys can differ; a newly downloaded APK may not update an earlier install. For a longer private test, consider the existing [private test signing instructions](private-test-signing.md) and Windows script `tools/sign-private-test.ps1`. It can initialise a retained key outside the repo once and sign subsequent private test builds. Never upload or share that key or password. Keep a secure independent backup. Test the same-key upgrade and recovery on a spare device before accumulating real data. This is not a release-signing or reproducible-build claim; the review did not exercise a real owner's key.

## First use: don't replace Home yet

1. Launch Ordinary as an ordinary app. Check basic navigation, text size, Back, notes and a synthetic local export. Keep native emergency and accessibility features available.
2. Check the [compatibility limitations](compatibility.md) and the [physical-device checklist](physical-device-validation.md). Use stock Contacts, dialler, calendar, wallet and messaging apps for essential functions; handoffs do not provide full native-app functionality inside Ordinary.
3. Grant optional contact, calendar or notification-listener access only when needed, after reading the system consent prompts. Denial should leave unrelated features usable. Do not turn off system security or notification protections.
4. If setting Home, use Android Settings > Apps > Default apps > Home app (names vary by OEM) and select Ordinary. Return to Home and confirm that the stock launcher can be selected again. Ordinary also exposes a native Change / restore home app action.
5. For reminders, use synthetic, non-critical events; test delivery with notifications/exact-alarm permission denied and restored. Keep native alarms separately.

## Recovery, migration and removal

- If navigation is unreliable, use system Settings or the notification shade to select the original Home app again. The vendor's system Settings remains the authority. No requirement to keep Ordinary as Home.
- Export and check organiser information and individually export files/drafts where supported before changing builds or removing the app. The organiser backup is **not** a complete phone or Ordinary backup. New timed records are refused during import at this revision; do not assume all reminders/events can be restored. Keep originals elsewhere.
- A new phone starts empty for Ordinary's local data by design. Automatic Android backup and transfer exclusions have synthetic emulator evidence, not every OEM's physical behaviour.
- Use the same retained signing key for supported upgrades. Do not uninstall or clear data to resolve a signature conflict before verifying recovery. Uninstalling normally removes private local app data.
- Once the original Home is restored and recovery has been verified, use Android Settings > Apps > Ordinary > Uninstall if desired. Revoke unused permissions. Never place a test emergency call.

## Developer checks and evidence

```sh
bash tests/run.sh
```

Windows: `powershell -ExecutionPolicy Bypass -File .\tests\run.ps1`. These host checks are not equivalent to SDK compilation or instrumentation; coverage parity of the two runners is an open task.

The integrated build, compatibility, reminder and install evidence is linked in [STATUS](../STATUS.md). The experimental API 26 install failure is not a passing row. Neither emulator success nor this installation guide establishes OEM/call/payment/accessibility or physical reminder acceptance. Follow the [validation and dogfood plan](validation-and-follow-on-plans.md) and record revision, device and result.

## Historical installation evidence

Earlier runs 47032276319 and 47036753613 were important harness corrections; they are historical, not the current baseline. The first had an API 35 input-window recreation failure; the subsequent run passed API 29/35. API 26 remained experimental. The original documentation is available in the [previous source revision](https://github.com/FinAtk/Ordinary/blob/0d377cbf8e1ffea40694ba77ac04a2da68711600/docs/install.md).
