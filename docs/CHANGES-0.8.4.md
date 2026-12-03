# 0.8.4 — People and native calling

## Decision and scope
The approved personal brief puts dependable communications ahead of a complete visual reskin. This release implements a shared, people-first entry point without taking over the Android default dialler. A full dialler requires ACTION_DIAL handling, ROLE_DIALER eligibility and a correctly implemented InCallService; those require Android runtime and device validation before adoption. Emergency routing stays native. ACTION_DIAL hands a number to the native application and does not confirm or initiate a call.

## Source changes
- PhoneDirectory: bounded, accent-insensitive matching; formatted partial number search; stable ordering of close contacts; safe plain-number validation; device result deduplication and display cap.
- DevicePeople: background read-only snapshot of Android's phone provider, optional runtime permission; not stored persistently. Unsupported numbers omitted, native dialler remains accessible.
- HomeActivity: Phone and Find entry points, native dial handoff, optional address book browsing, single-number picker, local close-contact preference shared by Phone and Messages, dial draft retained on activity recreation. Contact selection does not automatically send or call. No new internet or telephony permissions.
- Existing files, organiser, mail, home controls and notification observer remain in place. No migration of existing stores is required.

## Validation status
239 pure Java assertions passed (29 new, 210 previous). Java syntax parsed for 22 files. Not compiled against Android SDK; no installed APK, emulator or handset results. Windows test script updated but not executed here. Phone provider query and native intents must be tested on Android. Close-contact state is not backed up by organiser export. Device contact browsing is bounded, not a full sync or unified contact identity system. Existing saved contact copies do not update automatically. Dial text is retained in activity state, not a call history. No incoming or active call reskin in this release.

## Physical acceptance tests
1. Install with existing data; verify Phone and Find, and native call handoffs with an ordinary known contact (with consent).
2. Decline READ_CONTACTS; manual number entry, saved people and single-number picker remain usable. Grant, revoke and re-open permission; no stale device contact screen.
3. Confirm phone field accepts formatted local and international numbers; invalid input stays visible and no intent is launched. Native dialler handles service codes. Do not place test calls to emergency services.
4. Select a device contact, cancel picker, rotate screen, and return from dialler without calling; no history entry claimed by RELAY.
5. Verify close contact ordering in Phone and Messages, and removal without altering device contacts.
6. Test incoming calls, native in-call controls, Bluetooth, Wi-Fi calling, voicemail, dual SIM and ordinary calls across quiet modes. No emergency service test calls.
7. Verify device contact account changes on re-opening directory, multiple numbers, duplicate rows, large directories and permission revocation.
8. Test TalkBack, large font, keyboard, Android Back and home role. Check rendering latency and provider cancellation/navigation.
9. Regression: Google Home, Google Wallet, Up, RCS, files, notes, native calendar and message indicator.

## References
- Android common intents: https://developer.android.com/guide/components/intents-common
- Default phone app requirements: https://developer.android.com/develop/connectivity/telecom/dialer-app
- Android contacts provider: https://developer.android.com/identity/providers/contacts-provider
