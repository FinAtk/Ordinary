# RELAY 0.8.2 — Launcher and stock Android research applied

## Architecture
Retain original Java Views and app-private storage, stock Android as authority for system controls, calling, notifications, payments and safety. No code copied from the reviewed launchers. Existing application ID and data formats remain unchanged. No full fork or new network dependency.

| Precedent | Decision | Status |
|---|---|---|
| Fokus | Clock/date contextual actions | Source implemented |
| Victoria | Keep navigation stable, build search snapshot off main thread | Source implemented for search; full rendering/lifecycle optimisation pending |
| Grace | Read Android calendar occurrences and combine chronological agenda | Source implemented; permission and provider runtime pending |
| Olauncher | Move backup administration out of Tools | Source implemented |
| Before/Niagara | Separate visible information from alert control | Active-message indicator only; no alert filtering or classification-based delivery |
| Kvaesitso | Explicit local search across saved records | Source implemented; no external search |

## Native platform references
- HOME role: https://developer.android.com/reference/android/app/role/RoleManager
- LauncherApps lifecycle: https://developer.android.com/reference/android/content/pm/LauncherApps
- CalendarContract: https://developer.android.com/reference/android/provider/CalendarContract
- Contact picker and native intents: https://developer.android.com/guide/components/intents-common
- Notification listener: https://developer.android.com/reference/android/service/notification/NotificationListenerService
- Notification design: https://developer.android.com/design/ui/mobile/guides/home-screen/notifications
- Predictive Back: https://developer.android.com/design/ui/mobile/guides/patterns/predictive-back
- Insets: https://developer.android.com/design/ui/mobile/guides/layout-and-content/edge-to-edge

## Limits and decisions
- No SDK or emulator in authoring environment. JVM checks cover pure engines, not Android wiring. Java parsing does not validate Android API signatures. No APK or claim of hardware performance.
- Search builds an in-memory snapshot when opened, normalises fields once, matches every whitespace-separated term, ranks exact title then prefix then substring, caps displayed results at 30, and never opens a result automatically. The snapshot can become stale while open. Note text is searched but not shown in result previews. No live messages, native calendar or external app inventory are indexed. Local stores remain bounded; performance needs device measurement. Legacy organiser migration and existing store writes still have synchronous paths.
- Device calendar queries run in a single worker and discard results if the view is detached. Visible calendars only; local and external events remain separately identified. All-day dates are interpreted in UTC as CalendarContract specifies; timed events follow device time zone including DST. No push updates while Today remains open; returning refreshes. No native calendar permission needed for local events. Native event insert remains an explicit external action. More than 500 matching events produces unavailable state rather than silent truncation.
- Message indicator relies on active notifications from known messaging packages or default SMS app, category msg, non-ongoing only. It is not an unread receipt; app implementations vary, dismissed notifications may correspond to unread messages. No title, text, extras, history or notification action read by RELAY. The platform permission is broad nonetheless. The observer does not cancel, snooze, post or modify notification channels, so calls and system alerts are unchanged by design. Grant and revoke system access manually. Preference off stops the observer's queries; Android may keep the service bound until permission is revoked. Dot hidden when not connected; absence is not proof there are no messages. No cross-profile aggregation intended; work/private profiles require explicit validation.
- Contact picker copies only the chosen number and name to the form; review before saving. No automatic sync or identity merging. Some OEM picker results may be unavailable; manual entry remains. No new contacts permission.
- Stock system Back, edge insets and text scaling are retained from prior source; predictive-back callback migration, stable root view reuse, profile-aware LauncherApps cache/callbacks, comprehensive configuration backup, weather provider, task sharing, real incoming message histories and priority-contact interruption remain backlog. Direct iMessage and full FaceTime remain migration blockers.

## On-device acceptance gates
1. Install clean, then update an existing 0.8.1 installation using the same signing key; verify all records remain.
2. Set default Home; open external dialler, maps and wallet, return via Home and Back. Verify native gestures, TalkBack, large system font and keyboard insets. Test Android 14/15 and both OEM skins when available.
3. Find saved note by accent-insensitive text, contact by name or number, parcel by tracking number, file by name. Tap exact result; confirm no automatic launch or external network request. Return to results; Home clears query. Test missing/corrupt source without losing other results.
4. Deny/revoke calendar permission: local agenda survives. Grant it; check recurring/all-day/overnight events, DST and time-zone changes, hidden calendars, native event handoff and refresh after returning. Verify no calendar writes.
5. Contact picker select/cancel/rotate; review name and number, save manually, confirm duplicates rejected and no blanket permission.
6. Enable indicator and grant notification access. Receive native SMS/RCS and WhatsApp, including a quiet notification, and dismiss it. Verify dot reflects active notification only and layout never moves. Test native and VoIP calls, alarm and critical notifications unchanged. Disable/revoke access; no indicator or notification queries. Reconnect without sound replay. Confirm no notification extras are stored or logged.
7. Measure cold start, idle PSS, search preparation time and first-frame latency on actual phone. No targets reported achieved until measured.
