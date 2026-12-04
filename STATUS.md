# Ordinary — current status
4 December 2026. Accepted baseline aa3d4314e0dcc0a3689a5e0b2bb7c130983a7aaf. Not production-ready.
 
| Evidence | Revision | Result |
|---|---|---|
| [SDK build](https://github.com/FinAtk/Ordinary/actions/runs/47200145830) | aa3d431 | Pass, compiled in CI |
| [Smoke](https://github.com/FinAtk/Ordinary/actions/runs/47200145816) | aa3d431 | API29/35 emulator pass; API26 experimental fail, Home-return timeout, cause unresolved |
| [Reminder runtime](https://github.com/FinAtk/Ordinary/actions/runs/47105850622) | 89ffed8 | API29/35 emulator pass; accepted unchanged source/test/workflow scope at baseline |
| [Lint](https://github.com/FinAtk/Ordinary/actions/runs/47199913744) | 1826d93 | Pass, scoped preceding revision |
| Physical devices | — | Unverified |
 
## Known gaps
DST dialog draft preservation; real process death during interactive deletion; physical-device validation; full NOTICE attribution review. Tracked, non-blocking for Step 2 acceptance. API26 remains experimental, no support claim.
 
## Decision log
4 December: maintainer accepted Step 2 at aa3d431. Only Step 3.1 authorised; later increments require separate written approval. Plaintext JSON with privacy warning; future encryption reserved; no drafts or attachments; additive merge only. No production interruption hooks. Main and LICENSE untouched. No changes to existing production/reminder code or assertions.
Wave 1: step-3.1-backup-codec, ci-reliability, docs-status; maximum three open branches. Wave 2 after review/merge: shared helpers then DST test. Wave 3: NOTICE and release/design notes. Track B merges require review.
 
## Current work
Wave 1 branches created from accepted baseline. Codec limits proposed, not final. Historical fixtures not yet generated. CI reliability implementation and remaining docs pending. No new validation claimed. This status is on the docs review branch, not merged.
 
## Threat model (initial)
Imported bytes are untrusted even with a matching checksum; integrity is not authenticity. No live writes in codec. Exports may expose the People directory, phone numbers and organiser contents; plaintext warning before destination selection, no drafts or attachments. User-selected providers may sync files. Notification access is sensitive and optional; future indicator design must minimise collection, avoid message content retention and distinguish unavailable access from no notifications. No permission changes in Wave 1.

## Wave 1 update
Codec specification amended at 3f9b96a4135baf17e0b92ed0b8112298f6e02458; limits not approved, implementation blocked. Source audit identifies legacy UUID and lone-surrogate compatibility questions; aggregate projections and wire-cap proof pending. CI reminder input path filters expanded at 0ee3f7218fa57b63f713fea38777643bf7c21d22; no new runtime result verified yet. Dependency reliability and required-check summary pending. No branch merged.

## Further Wave 1 review
Three-constraint model, checksum definition and capacity classification approved; numeric limits remain unapproved. Revised spec c15284c4adb9a4c0d700335a50b6ee50d09a0426 proposes 48 MiB decoded / 64 MiB encoded conservative ceilings. Reference audit complete at source level; runtime UUID parser parity and boundary tests pending. New known gap (future production approval required): entry-time validation does not explicitly reject lone UTF-16 surrogates; historical exporter escapes them, strict future codec rejects them with specific error. Genuine negative fixture pending. CI filter probe c74087ef73ed8e30556f1ad606be6a3c285ad0c8 is outside watched paths; GitHub push-run lookup returned no runs for either it or watched change 0ee3f72, so positive/negative demonstration not established. No retry or merge. No new validation claimed.

## Fourth review
Numeric limits explicitly unapproved; only maintainer's own message authorises implementation. Spec a35c1471d874639c0bd654cfd41b479ea93b796e proposes 10 MiB decoded / 12 MiB encoded conditional on UUID runtime length parity. Known gap: close-person and event-alert reference cleanup is non-atomic with deletion; stale references possible. Future production fix requires separate approval. CI draft PR #6 at adbd1f66899b62e8993070e7b9749c11d1c2a31a adds pull_request trigger targeting development; workflow active, repository Actions permissions endpoint inaccessible. Positive control pending verification. No merge or production change.
