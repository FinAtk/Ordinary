# Ordinary

**Quiet personal infrastructure.**

Designed to be used. Designed to be put away.

Formerly developed under the name RELAY. The existing Android package ID and data formats are retained for continuity.

Ordinary is an experimental open-source Android interaction environment for communication, everyday organisation and practical utilities. It aims to support deliberate use, not engagement, while preserving stock Android's security, accessibility and emergency services.

## Status — 0.8.7 development branch

This is pre-alpha software, not a replacement operating system or a production-ready phone. The 0.8.6 baseline (commit `d84e768cff1b0c7ff05d2a065576b767367dbde8`) passed build, compatibility audit and installation/recovery smoke tests on AOSP API 26, 29 and 35 ([smoke run](https://github.com/FinAtk/Ordinary/actions/runs/47043450595)). The default minimum remains API 29; API 26 is experimental. The 0.8.7 changes require fresh validation; physical phone testing remains outstanding. Keep a working native launcher and primary communications device available while testing.

| Area | Current source capability |
|---|---|
| Home | Configurable ordered shortcuts, current-profile app directory, local Find |
| People | Local directory, optional read-only Android contacts, native dialler and composer handoffs |
| Organisation | Notes, local shopping list, recurring local events, timed reminders with optional approximate alerts (under validation), unified read-only device calendar with native composer |
| Everyday tools | Camera/video and gallery handoffs; native offline calculator and session stopwatch; system alarms/timers handoff |
| Files & capture | User-selected imports, verified copies, export; incoming text/link sharing to notes, calendar, reminders, checklist, shopping or deliveries; explicit review required, runtime validation pending |
| Attention | Optional message notification indicator; no notification suppression |
| Domestic | Optional existing smart-home app selection; direct control pending |
| Protected services | External official apps for banking, payments, identity and other services |

RCS and WhatsApp rely on external apps. iMessage and FaceTime interoperability remains unresolved; FaceTime invitation links are not equivalent to native calling. Optional reminder notifications use inexact Android alarms; delivery is not guaranteed and runtime validation is pending. Calendar writes require a native composer handoff. Shared lists, comprehensive recovery and direct home control are not implemented.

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

## Roadmap and documentation

See [development review](docs/reviews/2026-12-03.md), [roadmap](docs/ROADMAP.md), [design research](docs/DESIGN-RESEARCH.md), [design system](docs/DESIGN-SYSTEM.md), [native foundations](docs/NATIVE-FOUNDATIONS.md), [messaging](docs/MESSAGING.md), [domestic controls](docs/DOMESTIC-CONTROLS.md), and [0.8.5 changes](docs/CHANGES-0.8.5.md). Earlier design records are historical and may not reflect current implementation. See [contributing](CONTRIBUTING.md) and [security](SECURITY.md).

## Licence and acknowledgements

Proposed project licence: GPL-3.0-or-later for original Ordinary code and assets, subject to maintainer approval before publication. See [LICENSE](LICENSE) and [NOTICE.md](NOTICE.md). Third-party dependencies retain their own licences. Ordinary is not affiliated with Google, Samsung, Apple or any external service provider.
