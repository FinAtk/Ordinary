# 0.5.0 — Quiet correspondence and routing

## Design decisions
The user's revised direction is soft, calm, clean and dark. Pinterest short links were not inspected successfully in the previous design turn; this release uses the approved soft visual concept rather than claiming to reproduce those images. The structural approach retains functional clarity with less industrial styling. Use warm charcoal #191A18, surface #242622, primary #E5E3DA, secondary #A4A79D, quiet control accent #B4BEA9, structural line #30332E. Amber #C9A36D is reserved for attention in future relevant states; not a default control colour. Rows have rounded bounded ripple feedback, 52dp minimum height, 20sp labels and fewer horizontal rules. Standard Android components still follow system behaviour. Do not add decorative motion, constant badges, media feeds or notification sounds.

## Mail design
Thunderbird for Android is the preferred existing client, not bundled or forked. The user may assign another app. Inbox handoff and Android SENDTO mailto composition do not imply an email was sent or received. No email account access or background polling. See https://thunderbird.github.io/thunderbird-android/docs/latest/ and https://developer.android.com/guide/components/intents-common.html. The client owns its own remote content settings and notifications; disable remote images in that client if desired.

Manual capture is intentionally narrow: paste selected text, choose a destination, inspect the draft and save explicitly. Notes retain selected text, events require user-entered date/time, and parcels require a user-confirmed tracking reference and carrier. An unambiguous labelled tracking number can be suggested; multiple candidates produce no suggestion. No arbitrary links opened, no network calls or estimated delivery statuses. Captured text remains available for further routing. Per-destination unfinished review drafts use distinct preference keys; older ones must be resumed or discarded before replacing. Draft source and review fields remain app-private plaintext; clearing the source does not clear review drafts or saved entries. No automatic deduplication of saved entries. Review fields are length-limited. Abrupt process termination before preference write completes can lose the most recent edits. Attachment imports use the existing picker and verified local copies. No share target or full email engine yet.

## Validation
85 independent JVM checks passed (17 imports, 22 organiser, 29 messaging, 17 mail capture). Java syntax parsed for 7 source files; XML parsed and no manifest permissions or declared background services found. No Android SDK compilation, emulator, device, UI/accessibility measurements or external client interoperability testing done.

## Device acceptance checklist
1. Upgrade from 0.4 using the same debug signing key; confirm notes, drafts and imports still present. Verify default home and restore path.
2. Inspect compact and large-font layouts, keyboard, talkback order, touch feedback and light/dark system settings; verify text contrast visually. Check native dialogs and system navigation separately.
3. Open Mail > Inbox with installed and missing clients, assign another app, compose and cancel without claiming send. Check default mailto handler.
4. Paste a reference, review notes, choose exact calendar date, verify parcel carrier/status is not invented. Try ambiguous references and invalid/empty fields.
5. Back out, rotate, restart, reopen review; check earlier review drafts not overwritten. Clear capture; verify review drafts and saved entries remain and can be removed separately.
6. Import saved PDF from email app via Files or Passes, export it and check original remains unchanged. Test device without compatible viewer.
7. Review responsiveness on low-end phone. Bounded synchronous organiser/prefs writes remain, and Android runtime performance is unmeasured.
