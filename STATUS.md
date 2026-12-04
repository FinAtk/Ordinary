# Ordinary — current status
4 December 2026. Accepted development baseline `aa3d4314e0dcc0a3689a5e0b2bb7c130983a7aaf`. Pre-alpha; not production-ready. This is the current status, known-gaps register and decision log; older milestone/issue comments remain historical. No merge or release claim.

## Implemented at accepted baseline
Configurable Home/app directory/Find; local People and protocol-specific drafts, native call/composer handoffs; notes/checklists/shopping, local recurring events/reminders, persistent delivery ledger/outbox; read-only visible provider calendar and native composer; user-reviewed capture/share, file copies/export; calculator/stopwatch, native camera/gallery/alarms; optional active-message indicator and smart-home app access. Official apps retain protected services. Not unified messaging, direct home control, shared lists, native provider writes or complete backup. No physical-device acceptance. Indicator is not an unread receipt; no suppression. Reminder delivery not guaranteed or for critical alarms.

## Evidence
| Evidence | Revision | Result |
|---|---|---|
| [SDK build](https://github.com/FinAtk/Ordinary/actions/runs/47200145830) | aa3d431 | Pass |
| [Install/recovery](https://github.com/FinAtk/Ordinary/actions/runs/47200145816) | aa3d431 | API29/35 pass; camera/video and Phone handoff, layout/recovery; API26 experimental fail, Home-return timeout, cause unresolved |
| [Reminder runtime](https://github.com/FinAtk/Ordinary/actions/runs/47105850622) | 89ffed8 | API29/35 pass; unchanged source/test/workflow scope at aa3d431, not new run |
| [Lint](https://github.com/FinAtk/Ordinary/actions/runs/47199913744) | 1826d93 | Pass, scoped preceding revision |
| [CI original PR](https://github.com/FinAtk/Ordinary/actions/runs/47242379961) | adbd1f6 | API35 pass; API29 failed: Doze delivery and recurring scheduling passed, then adb reboot exceeded 60 s and four diagnostic adb commands timed out; infrastructure-path failure, underlying cause unproven |
| [CI summary revision](https://github.com/FinAtk/Ordinary/actions/runs/47335898854) | 1e4eb2a | API29 pass; API35 in progress at check; required summary pending |
| [Watched helper probe](https://github.com/FinAtk/Ordinary/actions/runs/47337118295) | 4a89b88 | Push trigger confirmed; API29 in progress, API35 queued at check |
| [Step 3.1 JVM and historical](https://github.com/FinAtk/Ordinary/actions/runs/47336766942) | da906d2 | JDK17 JVM pass, -Xmx64m pass (summed heap-pool peaks 37,073,920 bytes; 1.192s); historical build API29/35 rows fail before emulator; no fixtures or Android checks |
| Physical phones | — | Unverified |

## Decision log
- 4 Dec: owner accepted Step 2 at aa3d431; four nonblocking gaps retained. Only Step 3.1 authorised, later increments separately gated. Plaintext JSON string payload, privacy warning, checksum integrity only, additive merge, drafts/attachments excluded. No production interruption hooks.
- Wave 1 branches only: step-3.1-backup-codec, ci-reliability, docs-status. Wave 2 shared helpers/DST tests and Wave 3 NOTICE/release/design remain subject to review. Main, LICENSE, app/src protected. No merge without owner review; no new branches.
- 4 Dec current owner decision: 10 MiB decoded / 12 MiB encoded inclusive frozen; all UUID-style IDs/references >36 UTF-16 units rejected as IDENTIFIER_TOO_LONG; JVM and API29/35 checks required. Limits change only on measured evidence and written approval; JVM heap test does not prove Android heap compatibility (3.5). Earlier provisional 8, 24/32, 48/64 MiB proposals superseded. Only owner messages authorise work.

## Current work / acceptance gate
- Codec: [spec](https://github.com/FinAtk/Ordinary/blob/step-3.1-backup-codec/docs/milestones/0.8.7-step3.1-codec.md), owner decision 4eafe7c; isolated source 1f0b121, identifier token bound 9de3a01, JVM tests 795ebda, historical probe da32811, provenance script 72e6abb, CI da906d2. Candidate outside app/src; no import or live writes. JVM hand-authored/encoder-produced vectors pass. Historical source 530194f at original SDK35/JDK17/AGP8.7.3 fails javac: Settings.ACTION_NOTIFICATION_SETTINGS unresolved at HomeActivity lines 221/258. Product/build defect of historical revision; no retry or edits. No historical APK/fixtures exist from this run; Android instrumentation did not run. Options for owner: select earliest demonstrably buildable historical revision after proving exporter/store/export path compatibility (preferred), or approve exact historical exporter source in isolated test harness with separate Android provenance (not historical APK evidence). 3.1 remains unaccepted; stop at blocker; 3.2+ not authorised.
- CI: 1e4eb2a adds always-run strict matrix summary; 4a89b88 comment-only watched install helper, no assertion changes. PR #6 open draft/unmerged. Old outside-path c74087e push had no runs but positive control also absent then; negative control not independently confirmed. Manual dispatch not available through connector; cannot claim dispatch or branch-protection setting verified. No reboot timeout increase or retry of assertions; one subsequent API29 pass. Await terminal evidence without further attempts if same cause fails.
- Docs: [validation, dogfooding, measurements, interoperability spike and proposals](docs/validation-and-follow-on-plans.md). Plan only. README delegates current status here.

## Known gaps (not silently fixed)
- DST dialog draft preservation; real process death during interactive deletion; physical-device validation; full NOTICE attribution review (Step 2 accepted with these four).
- API26 experimental failure; current CI reliability and terminal required-check summary; dispatch and negative path-filter evidence; dependency reliability.
- Non-atomic close-person/event-alert reference cleanup on deletion; existing entry-time lone-surrogate validation gap; future fixes require production approval.
- Historical fixtures and API29/35 identifier instrumentation blocked by historical compile defect; app-produced IDs canonical, preserve accepted shorter spellings; no broad historical compatibility claim.
- -Xmx64m JVM memory check uses near-limit padded data and does not establish Android heap compatibility or all allocation patterns; Android heap validation due in Step 3.5, not authorised.
- No complete restore/SAF integration, implicit OEM transfer exclusions, same-key hardware upgrade, accessibility, performance/battery, robust notification availability semantics, iMessage/FaceTime or direct home control; provider writes/shared lists deferred. Keep primary phone and stock launcher available. No release or daily-driver claim.

## Proposals only
Retain separate 3.2 merge-planner and 3.3 future-only scheduling approval gates unless owner explicitly combines with internal stops. After Step 3, characterise HomeActivity behind existing tests, extract pure state then controllers, adapters and view factories incrementally. No implementation or authority granted by this document.
