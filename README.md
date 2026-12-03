# Ordinary

**Quiet personal infrastructure.**

Designed to be used. Designed to be put away.

Formerly developed under the name RELAY. The existing Android package ID and data formats are retained for continuity.

Ordinary is an experimental open-source Android interaction environment for communication, everyday organisation and practical utilities. It aims to support deliberate use, not engagement, while preserving stock Android's security, accessibility and emergency services.

## Status — 0.8.7 development branch

This is pre-alpha software, not a replacement operating system or a production-ready phone. The 0.8.6 baseline (commit `d84e768cff1b0c7ff05d2a065576b767367dbde8`) passed build, compatibility audit and installation/recovery smoke tests on AOSP API 26, 29 and 35 ([smoke run](https://github.com/FinAtk/Ordinary/actions/runs/47043450595)). The default minimum remains API 29; API 26 is experimental. The 0.8.7 code/test revision `ed631235c9e06c0e0f380336c7b6e2bfa11c324c` passed [JDK 17 JVM tests, SDK Platform 35 / Gradle 8.9 assembleDebug and APK upload](https://github.com/FinAtk/Ordinary/actions/runs/47044822868) and [compatibility audit](https://github.com/FinAtk/Ordinary/actions/runs/47044822787). The [debug APK archive](https://github.com/FinAtk/Ordinary/actions/runs/47044822868/artifacts/15690337045) is available for controlled testing. The separate [expanded emulator smoke run](https://github.com/FinAtk/Ordinary/actions/runs/47044251457) on the same application source did not pass: API 26 and 35 could not find the Review button in the incoming-share dialog test; API 29 was blocked by Maven Central HTTP 429 before installation. The API 35 retained accessibility evidence identified uppercase native dialog buttons; the matcher was corrected, but full expanded smoke acceptance remains separate from the SDK build. No merge or release readiness claim. Physical phone testing remains outstanding. Keep a working native launcher and primary communications device available while testing.

| Area | Current source capability and verification limits |
|---|---|
| Home | Configurable ordered shortcuts, current-profile app directory, local Find; 0.8.6 emulator recovery passed, 0.8.7 full smoke and physical recovery not verified |
| People | Local directory, optional read-only Android contacts, native dialler and composer handoffs; physical dialler access unverified |
| Organisation | Notes, local shopping list, recurring local events, timed reminders and explicitly opted-in local events with approximate or requested precise alerts; persistent delivery watermarks and recovery outbox (prior API 29/35 runtime passed; current full matrix pending), unified read-only device calendar with native composer |
| Everyday tools | Camera/video and gallery handoffs; native offline calculator and session stopwatch; system alarms/timers handoff |
| Files & capture | User-selected imports, verified copies, export; incoming text/link sharing to notes, calendar, reminders, checklist, shopping or deliveries; explicit review required, JVM persistence checks passed; expanded emulator share test failed and remains unresolved |
| Attention | Optional message notification indicator; no notification suppression |
| Domestic | Optional existing smart-home app selection; direct control pending |
| Protected services | External official apps for banking, payments, identity and other services |

RCS and WhatsApp rely on external apps. iMessage and FaceTime interoperability remains unresolved; FaceTime invitation links are not equivalent to native calling. Local alerts default to inexact Android alarms; precise timing is separately opt-in and falls back to approximate when special access is unavailable. Native calendar alerts remain provider-owned. The ledger/outbox scheduler and expanded JVM tests compiled in CI at `7c01d28` ([build](https://github.com/FinAtk/Ordinary/actions/runs/47047770522); 50 reminder/stopwatch checks). Initial dedicated API 29/35 [runtime tests](https://github.com/FinAtk/Ordinary/actions/runs/47046932063) failed at the forced-Doze command before notification delivery was observed; the API 35 permission denial/fallback and both precise alarm registration checks passed. The [preceding ledger matrix](https://github.com/FinAtk/Ordinary/actions/runs/47048072016) passed API 29 and 35 actual notification delivery, reboot and interrupted-outbox recovery. [Revision b6af6e0](https://github.com/FinAtk/Ordinary/actions/runs/47048952910) passed those checks and recreation scheduling but failed both empty-ledger assertions; interactive editing was not tested. Integrity-verified snapshot pruning and explicit DST gap/overlap rejection now compile, with 76 reminder/stopwatch JVM checks passing ([build](https://github.com/FinAtk/Ordinary/actions/runs/47051449777)). Latest [runtime matrix](https://github.com/FinAtk/Ordinary/actions/runs/47051851871) includes damaged-store protection, interactive confirmation and deletion; acceptance remains open. Physical-device verification is tracked separately. See [local reminder implementation and limitations](docs/milestones/0.8.7-reminders.md). Delivery is not guaranteed; do not rely on Ordinary for critical alarms. Calendar writes require a native composer handoff. Shared lists, comprehensive recovery and direct home control are not implemented.

## Design principles

- People and purposes before applications.
- Stable, accessible navigation; no feeds, advertising, engagement scoring or compulsory Ordinary subscription.
- Local ownership and offline availability wherever possible.
- Preserve certified stock Android; no root or unlocked bootloader required.
- Use established service providers rather than unnecessarily duplicating infrastructure.
- Optional interoperability with self-hosted systems; failure of an optional service must not compromise core functionality.

## Build and test

Prerequisites: JDK 17, Android SDK Platform 35, Gradle 8.9 (AGP 8.7.3). Minimum Android 10 (API 29).

Windows PowerShell: `powershell -ExecutionPolicy Bypass -File .\build.ps1` (downloads Gradle if necessary and verifies its checksum).

Linux/macOS: install the prerequisites and run `gradle --no-daemon :app:assembleDebug` in the repository root. Expected output: `app/build/outputs/apk/debug/app-debug.apk`. This debug build is for testing only.

Independent checks: `bash tests/run.sh` or `powershell -ExecutionPolicy Bypass -File .\tests\run.ps1`. They exercise pure Java logic and parse Android Java syntax; they do not substitute for SDK compilation, instrumentation or real device tests.

## Verification limits and physical-device acceptance

The build workflow runs `bash tests/run.sh` and `gradle --no-daemon :app:assembleDebug` on push and pull request. A passing build is not proof that Android services, protected apps or hardware behave correctly. See the commit-specific Actions results.

Before relying on Ordinary on a phone, verify:

- Clean installation and same-key upgrade, saved-data retention, native HOME selection, stock launcher restoration, and uninstall recovery on Android 10 and recent OEM Android versions.
- Native dialler, normal incoming/outgoing calls, carrier messaging, Wi-Fi calling and access to the native emergency interface (never place a test emergency call).
- Alarm/notification permissions denied, granted and revoked; actual reminder timing during screen-off, Doze, reboot, time changes, force-stop and OEM battery restrictions. Neither approximate nor precise local reminders have physical-device validation; do not use for time-critical tasks.
- Android calendar and contact providers, protected banking/identity/payment apps and share-sheet handoffs, without assuming compatibility from emulator tests.
- TalkBack, large font/display scaling, touch targets, native Back/Home gestures, keyboard and rotation. Measure cold start, responsiveness and battery use on physical hardware.
- File picker export/import, conflict handling, recovery after process loss and real-device update safety using synthetic records only.

## Project documentation

The maintainer's ordered development priorities supersede the historical roadmap. See [development review](docs/reviews/2026-12-03.md), [roadmap](docs/ROADMAP.md), [design research](docs/DESIGN-RESEARCH.md), [design system](docs/DESIGN-SYSTEM.md), [native foundations](docs/NATIVE-FOUNDATIONS.md), [messaging](docs/MESSAGING.md), [domestic controls](docs/DOMESTIC-CONTROLS.md), and [0.8.5 changes](docs/CHANGES-0.8.5.md). Earlier design records are historical and may not reflect current implementation. See [contributing](CONTRIBUTING.md) and [security](SECURITY.md).

## Licence and acknowledgements

Proposed project licence: GPL-3.0-or-later for original Ordinary code and assets, subject to maintainer approval before publication. See [LICENSE](LICENSE) and [NOTICE.md](NOTICE.md). Third-party dependencies retain their own licences. Ordinary is not affiliated with Google, Samsung, Apple or any external service provider.
