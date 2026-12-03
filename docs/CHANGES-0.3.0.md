# 0.3.0 — Local organisation

- Added a pure Java organiser store for notes, individual checklist items, local calendar events and parcel references. Atomic temporary-file replacement, fsync before publish, versioned data, validation, size limits, and refusal to overwrite unreadable snapshots. Limit 2 MiB serialized storage, 2,000 entries, 50,000 characters per note/body. Small synchronous UI saves; measure performance on low-end hardware. Atomic rename and filesystem power-loss durability are not equivalent; no guarantee against every power-loss scenario. Android app storage is not independently encrypted by RELAY.
- Legacy scratchpad and single tracking number are migrated with deterministic IDs; legacy preferences are retained. Migration can be retried if it fails. Existing files/passes unaffected.
- Notes/checklist: explicit save; local editor draft preference writes on input (asynchronous Android preferences, not guaranteed against abrupt power loss), discard confirmation, share note, direct check/uncheck. Draft reopened from the same entry or New action. Drafts not included in JSON export. Removal requires confirmation and is permanent; no undo yet.
- Calendar: local floating date/time, native date/time pickers, chronological agenda. No account sync, recurrence, timezone-aware events or notifications. External calendar handoff opens a prefilled insert form; user must save in that calendar, and duplicates are possible. Existing calendar accessible.
- Deliveries: saved labels, carrier, tracking references, manual open/received state. Browser handoff to Australia Post/DHL/FedEx/UPS (deep links not device-tested; copy number as fallback), unknown carrier copy only. No automatic status, estimates, scraping or tracking updates.
- Today: user-initiated briefing, local events for today's date, incomplete checklist and open saved parcels; no badge counts on home, automatic briefings, weather, or remote data. No extra sound.
- Export: standard UTF-8 JSON of saved organiser entries via system save picker, background write. Export is plaintext; destination is user-selected. No restore UI or destination integrity verification yet. Failure can leave partial destination; local source unchanged. Data and file exports separate.
- No new explicit app manifest permissions/services; AndroidX merged manifest requires build audit. No network requests in RELAY code; external handlers may use internet.

## Research mapping
See DESIGN-RESEARCH.md. Local-first data: Kleppmann et al.; recoverability and visible feedback: Norman and Shneiderman; peripheral information and quiet completion: Weiser/Brown; avoid habit cues: Oulasvirta et al.; accessible system controls: Android guidance. These are design applications, not demonstrated outcomes.

Platform references: https://developer.android.com/training/data-storage/shared/documents-files and https://developer.android.com/guide/components/intents-common.html (calendar insertion). Carrier references: https://auspost.com.au/personal/receiving/tracking-service ; https://www.dhl.com/au-en/home.html ; https://www.fedex.com/en-au/tracking.html ; https://www.ups.com/au/en/support/tracking-support .

## Runtime gates (unverified)
1. Upgrade from 0.2.0 with existing note, tracking number, imports and passes. Verify migration exactly once and files unchanged.
2. Create/edit/delete notes; keep/discard drafts; rotate or kill process and reopen editor; check and reopen checklist entries. Verify no accidental removal.
3. Add events via pickers; inspect Today around midnight, date/time changes and travel. Verify external calendar prefill; do not rely on local agenda for alarms.
4. Save multiple parcels; check links in browser; copy number for unsupported carriers. Verify manual status is clearly labelled and no fake progress.
5. Export JSON to local documents, inspect content with an independent parser. Cancel chooser, test write failure and destination disconnect. Source must remain intact.
6. TalkBack, large text, landscape, keyboard and touch target audit. Check form dialog buttons do not truncate; check scroll continuity on updates (currently may reset). Test slow hardware storage latency, especially near size limit. App-specific preferences and drafts not guaranteed to survive sudden power loss.
7. Repeat original import, navigation, Wallet and launcher recovery gates.

JVM test counts recorded in TEST-RESULTS-0.3.0.txt. Full Android SDK compilation and runtime remain outstanding.
