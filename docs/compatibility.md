# Android compatibility policy

Ordinary is a portable Android application and optional home launcher, not a ROM. A single source tree should serve as many general-purpose Android devices as practical without requiring root, unlocked bootloaders, Google Play Services or vendor SDKs for core operation.

## Version targets

- Current configured minimum: Android 10 (API 29); compile and target API 35. At the integrated 18 December revision, API 29 and 35 AOSP installation/recovery and required reminder runs passed. See [STATUS](../STATUS.md). Physical/OEM qualification remains open.
- API 26 is an explicit experimental build (`-PcompatMinSdk=26`), not a supported installation path. Its current experimental install row failed. No API 23/24 expansion or minimum-version reduction is proposed for acceptance without a separate maintenance/security decision.
- Evaluate newer Android releases and target/compile upgrades independently; API 36 and later are not qualified by API 35 results. Use supported public APIs, guarded newer APIs and AndroidX where justified. Do not suppress NewApi lint errors simply to lower minSdk.
- Older unpatched devices may be useful as offline organisers or development devices but must not be represented as suitable for secure payments or primary communications.

## Platform scope

- AOSP and Google-free Android: core home, notes, local organiser, search, files and local configuration should work without Google accounts or proprietary services. Provide user-selectable alternatives for external services.
- Certified Google Android: optional official RCS, Wallet, Maps, Google Home and other supported app handoffs; their requirements are separate from Ordinary's installation floor.
- Samsung One UI, Motorola, Pixel, Xiaomi/HyperOS, Oppo/ColorOS and other OEM Android: test default-home selection, return-to-home, battery optimisation, permissions, external handoffs and system navigation separately. Do not require OEM-specific APIs.
- Tablets, foldables and compact displays: responsive layouts, portrait/landscape, keyboard, system insets, large text, TalkBack and stable navigation. No assumed screen dimensions.
- ARM64, ARMv7 and x86/x86_64 where the OS supports them: prefer ABI-independent Java and resources; verify packaged dependencies before advertising architectures.
- Android Go and low-memory devices: bounded caches, limited background work, low-cost rendering and recovery after process death.
- Android TV, Wear OS, Android Auto and locked-down enterprise devices are not automatically supported by a phone launcher; investigate separate interaction surfaces rather than claiming compatibility.

## Acceptance gates

1. SDK build and Android lint, including NewApi checks at the proposed minimum; review all findings.
2. Emulator install, launch, home selection and recovery on the oldest supported API, API 29, a recent API and a Google-free AOSP image.
3. Verify notes, search, organiser, import/export and permission-denied operation; exercise rotation, process death, accessibility, small and large screens.
4. Verify absent Google services and absent optional apps produce clear, actionable unavailable states rather than crashes or silent data loss.
5. Physical tests across OEM devices for calls, notifications, native emergency handling, battery and gesture navigation. Never place a test emergency call.
6. Publish exact tested OS/API, device, build revision and workflow results. Distinguish installation, core operation, optional service support and physical validation.

Keep the existing application ID and use consistent signing for upgrades. Distribute through GitHub with a reproducible build and signing guidance; assess F-Droid eligibility separately. Never promise protected third-party service access solely from successful APK installation.
