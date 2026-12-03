# Messaging feasibility gate — 2 December 2026

Do not purchase Android hardware solely for iMessage until the required reliability is established. Compatibility depends on the Apple devices and accounts available.

## Findings
- NativeValidationRelay (https://github.com/Xare123/NativeValidationRelay) explicitly requires macOS/Xcode for its build, TrollStore privileged entitlements on the iPhone, and a matching modified OpenBubbles client. Ordinary sideloading does not grant those entitlements. Its reported tests do not establish fresh SIM registration or full CloudKit qualification. It uses an existing provider gateway and must remain foregrounded. It is not a verified route on a target device. No credentials, device identifiers or account changes requested.
- OpenBubbles self-host guide (https://openbubbles.app/quickstart.html) supports Mac activation without a continually running Mac but not Android number registration through that route. It explicitly warns against virtual machine activation. Compatible iPhone relay requires significant setup and must remain online. Do not use fabricated hardware identities or disable security features on the primary account as a test.
- WhatsApp: begin by testing the official Android linked-device client with the existing iPhone (no SIM migration initially). This is not a unified client; unofficial bridges require review of licence, session security, supported features and account risk. Evaluate local-only bridge options separately before implementation.
- SMS/MMS: a dedicated native default SMS app with RoleManager ROLE_SMS and appropriate receivers/permissions is a later phase. Android RCS is separate, not assumed accessible. Keep native Android calls, emergency functions, SMS and Wallet operational.

## Acceptance tests for any future adapter
Send and receive on Wi-Fi and cellular networks; group conversations; photos/videos; attachment limits; restart/reconnect; locked/idle overnight; home relay disconnected; no silent SMS fallback; explicit protocol and delivery status; no insecure local logging. Test with non-primary accounts where possible. Require confirmed existing-number registration if that is essential. Until then label iMessage blocked/unverified.

## 0.4 local correspondence milestone
Implemented local per-person/per-route drafts and external composer handoff. No direct network adapter, SMS role, message receive, delivery receipt or outbox transmission. See CHANGES-0.4.0.md for exact capabilities and test gates.
