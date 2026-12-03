# RELAY 0.4.0 — Correspondence foundation

## Design rationale
A person, not a service, is the entry point. The user chooses a protocol explicitly; a service preference never moves an existing draft or silently changes its route. Calm failure messages describe what is retained. No unread badge or invented delivery states. No extra permissions, telemetry, third-party messaging library, background process or direct Internet transport added. Built on the existing 0.3.0 source, retaining package ID and previous file and organiser storage.

## Implemented in source
- Home > Messages: searchable manually entered people, preferred route, external inbox links. A number is validated for format, not reachability. Exact canonical formatting duplicates are rejected; local/international representations of the same number are not resolved. No account discovery or address book sync. Contact name/number editing is not yet implemented; remove and re-add only after preserving drafts.
- Separate SMS/MMS, WhatsApp and iMessage drafts with a 12,000-character limit and optional reference to one file in the private imported library. Drafts are kept across route changes and external composer launches. If the library file was removed, handoff is blocked until the attachment is removed or replaced. No image compression or sending original RAW where not supported; receiving app decides formats. Sharing uses scoped read URI access through the existing FileProvider. It checks library metadata and length, not a fresh cryptographic hash at each handoff.
- Atomic storage: 250 people, 4 MiB max properties file, 30 composer-open metadata events per person. Private app data, no separate encryption or export/restore. Limits are intentional preview limits, not a final history database. Corruption refuses writes rather than overwriting. No actual message history is imported. Handoff logs record opening an activity, not whether recipient or transmission was confirmed; a user may cancel there.
- Draft auto-save is debounced 500 ms and flushed on navigation/pause. Writes are synchronous on the UI thread in this bounded prototype; measure latency and move storage to a serial worker before scaling. A sudden kill before flush, unavailable storage or failed writes may lose unsaved edits. Explicit Keep draft reports a completed store write. In-memory pending edits are retained on a failed write while process survives. New-person form and search text are not persisted across recreation in this version.
- Android SMS text composer: ACTION_SENDTO with smsto URI, sms_body. No SEND_SMS permission. The native client may use RCS and may ignore extras. For a file, use default SMS app ACTION_SEND; explicit confirm recipient. WhatsApp uses package com.whatsapp and ACTION_SEND with text/file, explicit user confirmation to select recipient. No WhatsApp Business support; no undocumented bridge or Apple credentials. The app must be installed and logged in. iMessage draft-only, no automatic fallback.

## Evidence and references
- Weiser/Brown: Calm Technology; stable directory, minimal interruption.
- Norman: The Design of Everyday Things; clear state, recoverability, explicit handoff.
- Hollan/Hutchins/Kirsh: Distributed Cognition; underlying tools retain responsibilities.
- Kleppmann et al.: Local-first Software; locally available drafts.
- Android common intents: https://developer.android.com/guide/components/intents-common
- Android secure sharing: https://developer.android.com/training/secure-file-sharing
- Android package visibility: https://developer.android.com/training/package-visibility/use-cases

## Validation
29 independent correspondence tests, 17 import tests, 22 organiser tests; Java syntax parser, manifest/resources XML and ZIP integrity. Full Android SDK compile, integration, physical hardware and performance tests still pending. No APK. No network credentials tested. Engine tests do not validate Android UI or service interoperability.

## On-device gates (not executed)
1. Upgrade 0.3 using same debug signing key; confirm organiser, imported files and prior preferences remain available. Check default HOME role/recovery.
2. Add two people, search by name and number. Enter drafts in separate service routes, Back, Home, rotate, reopen after force-stop after explicit Save; verify no accidental clearing or route migration.
3. With a test SIM, SMS text handoff to consenting test recipient; check recipient/body in native composer before sending. Cancel composer, verify local draft remains. Verify no extra SMS sent by RELAY. Test no default SMS app. Record actual transport chosen by external client.
4. Import JPEG/MP4/PDF through Files, attach one, send only after selecting correct test recipient in native SMS/WhatsApp. Check preview and integrity, attachment unavailable and deleted library file scenarios. Verify scoped read permission. Test attachment size/format limits of target app and missing app. Confirm handoff label is never sent/delivered.
5. WhatsApp installed/linked account: open composer, select consenting recipient, cancel or send. Verify actual message in WhatsApp. Test logged-out app and offline network; RELAY must not infer success.
6. Draft-only iMessage: confirm no attempt to connect to Apple or launch another service; draft is retained.
7. Verify large text, TalkBack, no audio on local actions, touch targets, keyboard insets, storage failure, low-memory and rapid navigation. Measure UI-thread save latency with 4 MiB store. Test on low-end device.

## Next gates
Build and install on emulator; isolate transport adapter interfaces and event states. Native SMS inbox/send/receive requires the default SMS role and robust MMS handling, or explicit user handoffs; do not request the role until reliable. For WhatsApp, evaluate maintained, licensed linked-device bridges, account risk and security. For iMessage, retain the earlier unresolved Apple hardware validation constraint. Do not import notifications as a substitute for complete conversation sync. Add real transport-backed message histories, outbox, recipient verification and retry policy only once actual transport semantics are established.
