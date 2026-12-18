# Ordinary

**Quiet personal infrastructure.**

Designed to be used. Designed to be put away.

Formerly developed under the name RELAY. The existing Android package ID and data formats are retained for continuity.

Ordinary is an experimental open-source Android interaction environment for communication, everyday organisation and practical utilities. It aims to support deliberate use, not engagement, while preserving stock Android's security, accessibility and emergency services.

## Start here

- [Install Ordinary on a spare Android device](docs/install.md) — verified development revision, APK download, source build, signing, recovery and removal.
- [Current status and validation evidence](STATUS.md) — exact revisions and test boundaries.
- [Feature register](docs/PROJECT-REGISTER.md) — what exists, what is awaiting review, what requires external services, and what is still only proposed.
- [Whole-project review](docs/reviews/2026-12-18-whole-project-review.md) — design, security, performance and the order of work.

The default branch (`main`) is the older 0.8.5 source baseline. The active development branch is [development/0.8.7](https://github.com/FinAtk/Ordinary/tree/development/0.8.7); use the exact tested revision in the installation guide rather than assuming the default branch or an arbitrary draft is current. There is no production-signed installation package established by this review.

## Current status

Ordinary is pre-alpha, not a production-ready phone or replacement Android OS. See [STATUS.md](STATUS.md) for the current integrated development baseline, source capabilities, test results, active work, known gaps and maintainer decisions. Historical README and milestone evidence does not supersede that register. Android 10/API 29 is the minimum compatibility target; API 26 is experimental, not supported. Compatibility alone does not establish a device's security or carrier/emergency readiness: use supported stock hardware with an appropriate security-patch posture for any real trial. No physical-device or daily-driver acceptance claim. Keep a working native launcher and primary communications device available during controlled tests.

## Design principles

- People and purposes before applications.
- Stable, accessible navigation; no feeds, advertising, engagement scoring or compulsory Ordinary subscription.
- Local ownership and offline availability wherever possible.
- Preserve certified stock Android; no root or unlocked bootloader required.
- Use established service providers rather than unnecessarily duplicating infrastructure.
- Optional interoperability with self-hosted systems; failure of an optional service must not compromise core functionality.
- Dependable task completion and native recovery before extra features; explicit failures and accessible controls before visual minimalism. No compulsory attention monitoring or engagement metrics.

## Automatic backup and migration

A new phone starts empty by design for Ordinary's own local data. Ordinary opts out of automatic Android backup and defines exclusion rules for cloud backup and device-to-device transfer. Explicit export, followed by supported import, is the supported route for transferring your information. The current organiser export does not include all correspondence, files or settings. Keep your own exports and verify their contents before replacing a device.

These rules have been tested with synthetic data on Android 10 and 15 AOSP emulators; physical OEM backup and device-to-device migration behaviour remains unverified. Do not assume that every manufacturer's transfer mechanism honours the exclusions. Copies exported to external providers are subject to those providers' own backup and sync behaviour.

New timed items (reminders and calendar events) cannot be imported yet; existing items are unchanged and non-timed backups can still be imported.

## Build and test

Follow the [complete installation guide](docs/install.md) before selecting a revision or installing an APK. Prerequisites: JDK 17, Android SDK Platform 35, Gradle 8.9 (AGP 8.7.3). Minimum Android 10 (API 29).

Windows PowerShell: `powershell -ExecutionPolicy Bypass -File .\build.ps1` (downloads Gradle if necessary and verifies its checksum).

Linux/macOS: install the prerequisites and run `gradle --no-daemon :app:assembleDebug` in the repository root. Expected output: `app/build/outputs/apk/debug/app-debug.apk`. This debug build is for testing only.

Independent checks: `bash tests/run.sh` or `powershell -ExecutionPolicy Bypass -File .\tests\run.ps1`. They exercise pure Java logic and parse Android Java syntax; they do not substitute for SDK compilation, instrumentation or real device tests.

## Verification limits and physical-device acceptance

A passing SDK build is not proof of platform or hardware behaviour. Follow the [physical-device validation and measurement plan](docs/validation-and-follow-on-plans.md); record revision-specific results in [STATUS.md](STATUS.md). The plan also contains a spare-phone hardware checklist, dogfooding log and plan-only interoperability spike. Never place a test emergency call or rely on Ordinary for critical alarms. Use synthetic data and a recoverable spare device.

## Project documentation

The [feature register](docs/PROJECT-REGISTER.md) and [current roadmap](docs/ROADMAP.md) supersede historical feature claims; maintainer decisions and acceptance boundaries remain binding. See [development review](docs/reviews/2026-12-03.md), [roadmap](docs/ROADMAP.md), [design research](docs/DESIGN-RESEARCH.md), [design system](docs/DESIGN-SYSTEM.md), [native foundations](docs/NATIVE-FOUNDATIONS.md), [messaging](docs/MESSAGING.md), [domestic controls](docs/DOMESTIC-CONTROLS.md), and [0.8.5 changes](docs/CHANGES-0.8.5.md). Earlier design records are historical and may not reflect current implementation. See [contributing](CONTRIBUTING.md) and [security](SECURITY.md).

## Licence and acknowledgements

Proposed project licence: GPL-3.0-or-later for original Ordinary code and assets, subject to maintainer approval before publication. See [LICENSE](LICENSE) and [NOTICE.md](NOTICE.md). Third-party dependencies retain their own licences. Ordinary is not affiliated with Google, Samsung, Apple or any external service provider.
