# Ordinary 3.4a — isolated JVM decision-model review

Baseline `6c8b6a2fa2bc86ebbbfb69be9486813d4c1955e9`; protected app/src tree `fa16e1f6e11e1bc746a84034542ba09a5fbb41ef`. Owner authorised pushing the isolated model and inherited Android build only; no emulator workflows, app integration, production changes or merge authority.

Local validation repeated 9 December with OpenJDK 21.0.12.1, javac --release 17, java -Xmx64m: **435 assertions passed; 64 promotion/progress combinations**. Exact source blobs match the previously reviewed draft. The separate branch-push JVM workflow repeats the test with JDK 17, records checked-out revision and source hashes, and preserves the log. No live I/O or scheduler evidence.

```sh
mkdir -p build/journal-jvm
javac --release 17 -d build/journal-jvm journal/src/main/java/org/relay/journal/JournalMachine.java journal/src/test/java/org/relay/journal/JournalMachineTest.java
java -Xmx64m -cp build/journal-jvm org.relay.journal.JournalMachineTest
```

## Fault matrix and decision model
| Model boundary | Expected result |
|---|---|
| Proven absence vs missing journal or marker | IDLE only with independent absence proof; otherwise RECOVERY_REQUIRED |
| Preflight invalid marker, live snapshot or staged images | Reject before mutation |
| PREPARED with altered live image | RECOVERY_REQUIRED |
| APPLYING or ROLLING_BACK, all 8x8 actual/recorded promotion subsets | Deterministic rollback of changed targets, using verified before images |
| Unknown live digest or missing necessary rollback stage | RECOVERY_REQUIRED |
| Verified rollback | Reconcile original obligations; never rewind operational state |
| COMMITTED with missing receipt or unexpected live image | RECOVERY_REQUIRED |
| COMMITTED or REPLANNING | Forward-only, safe obligations verified before cleanup |
| Interrupted cleanup | Repeat cleanup; clear gate only with terminal proof |
| Changed start or zone inconsistency | Fail closed |

## Review boundaries
- Pure state transitions, immutable transaction ID and captured start, review digest binding, independent marker input, exact before/after presence/digest, pre-commit rollback and irreversible post-commit forward recovery.
- Synthetic digest/manifest inputs and boolean evidence are adapter assumptions, not proof of a real reviewed plan, actual alerts or durable storage. No persistent parser, schema, sync/rename or file/receipt protocol is implemented.
- Outstanding within 3.4a: real RestoreContract plan/selection/choice binding (original planner/policy/contract parity tests), strict schema and target/capacity bounds, independent durable sequence/outcome proof model, detailed obligation identity and reconciliation fault model. Model target set and cleanup ordering require review against J1. No claim of actual crash, notification or physical recovery evidence.
- The separate due-unreserved import known gap remains open and is not solved by the journal. Retain native alarms for important obligations.
- This is a reviewable first increment, not 3.4a acceptance. No Android/Gradle dependency, persistence adapter, UI, release, tags, permissions or scheduler changes. The inherited Android build is not evidence of journal integration.

## J1 ownership projection increment
Derives exact timed EXISTING/ADD membership by rerunning the actual codec/planner/canonical selection against a verified pre-import snapshot; includes unselected old records and keep-local conflicts. Binds transaction/start, snapshot token, generation and pending epoch, sorted timed rows and dispositions into the journal obligations digest. Explicitly refuses noncanonical timed IDs in this model; no migration or destructive edits. Old-generation membership is not alert eligibility or delivery evidence. Independent marker remains an adapter assumption. No durable parser, receipt, actual store-byte/review/choice binding, grant/recurrence/expiry evaluation, Android writes or scheduler integration. Direct-store replay fixture in PR #21 is diagnostic; eventual coordinator must prove the unsafe boundary unreachable or recover safely. Original 435-assertion journal model and hash checks retained; new JDK17 test uses real legacy codec/planner fixtures. No merge authority.

## J1 bounded state frame (experimental)
Fixed 130-byte versioned binary state projection, 98-byte payload plus SHA-256 integrity trailer. Explicit phase/outcome/target codes, canonical receipt encoding, immutable binding digest, transaction and monotonic sequence. Decode requires separately supplied binding, marker and expected exact frame checkpoint (transaction, sequence, outcome, digest). Reject truncated/oversized input, stale frame, mismatched checkpoint, corrupted fields, unknown codes; read at most 131 bytes. Test all prefix truncations and all single-bit flips plus semantic invalid fields, valid rollback/forward transitions and bounded reads. The 130-byte frame is NOT the complete journal; full binding/ownership/selection payload and independently durable checkpoint protocol are still unspecified. Matching externally supplied checkpoint is an adapter assumption: no claim of authenticity, anti-rollback if both records are replaced, fsync, atomic promotion, real power loss, safe alert delivery or Android persistence. Missing/torn evidence is rejected, not reset; a real coordinator must prove recoverable ordering and bounded alert delay. No portable backup or Android changes.

## J1 two-slot checkpoint protocol (experimental)
An independently encoded 94-byte checkpoint points to the exact 130-byte frame by sequence parity and digest. Advance checks the expected committed state, immutable binding, consecutive sequence, irreversible outcome and receipt; write/sync inactive slot, verify its bytes, replace/sync checkpoint, reread. Never promote the largest sequence speculatively, fall back on a corrupt active slot, or infer absence from missing checkpoint. Fault after replacement means the caller must reread, not assume rollback. Test-owned in-memory storage exercises 80 transition/fault combinations and checkpoint corruption. Actual file and directory sync/atomic replacement, first creation, cleanup/absence proof, ownership locking, anti-rollback when both records are replaced, full binding storage and semantic transition evidence remain open. This is an adapter contract and simulated fault test, not filesystem durability or Android integration. No production or portable format changes.

## J1 host filesystem adapter (experimental)
Fixed checkpoint/slot/lock names inside a caller-owned trusted private directory. Exclusive cooperating-writer FileLock; reject non-regular recovery paths, no-follow opens, fixed record lengths, inactive slot only. Same-directory temporary file, force(true), atomic move (no non-atomic fallback), directory force; errors propagate and callers must reread after uncertain replacement. Test-owned wrappers interrupt before/after slot and checkpoint operations across three transitions, close/reopen and retry. Real host filesystem operations only; no process kill, physical power-loss, Android/OEM fsync guarantees, hostile directory-race protection, complete transaction binding, initial creation or cleanup protocol. Exclusive writer lock is cooperative and must never be unlinked during use; test fixture seeds existing state separately. Actual transition authorization still belongs to reviewed decision machine. No production integration or new dependencies.

## Host lifecycle increment (experimental)
Permanent 167-byte checksummed lifecycle gate, IDLE/PREPARING/ACTIVE/CLEANING; monotonic revision and binding/terminal evidence fields. Never infer idle from missing gate. Fixture-provisioned IDLE must have no checkpoint or slots; publish PREPARING before initial state, resume exact partial slot without overwriting inconsistent bytes, verify checkpoint before ACTIVE; managed API forbids advance outside ACTIVE. Publish CLEANING with exact terminal frame and externally supplied evidence digest before deleting allowlisted checkpoint/slots, verify evidence each time, repeat deletions and directory sync, clear last to durable IDLE only after known files absent. Existing host adapter remains unrestricted for prior tests; use managed coordinator in this study. Eight commit/rollback cleanup interruption combinations, partial preparation fixture, missing/contradictory/corrupt gate/slot and exhaustive bit flips/prefixes. Full trusted installation provisioning, persistent independent terminal proof (receipt/alert/stage evidence), directory namespace inventory, crash durability and Android wiring remain unimplemented. No live data, notification or real power-loss evidence. Existing filesystem tests retained; compile includes lifecycle dependency.

## Reviewed transaction binding (experimental)
Recompute actual planner and require full reviewed plan equality, evaluate the canonical restore selection under the original verified start/choices, derive ownership, and build immutable JournalMachine.Binding. Explicit ordered length-prefixed UTF-16 fields for review (including non-timed rows, conflicts and refs), selection, choices and logical snapshot; maps/sets sorted, lists preserved. SHA-256 streamed without record.toString or writeUTF length limit. Exact raw input digest and before/after byte manifests are independently supplied evidence; this is not proof that the decoded input or staged files match those bytes, nor a durable serialization or consent protocol. No writes, no production use. Model tests cover changed reviewed plan/source/choices/grants/images/operational marks/generation, missing evidence, deterministic map ordering, stale initial context. Further bounds and independent stage/receipt validation remain required.

The public candidate capture entry point now hashes the same bounded source stream decoded by BackupCodec, compares it with the independently reviewed source digest, and rejects changed bytes even when they decode to the same logical records. The synthetic decoded/hash entry is package-private for model tests. Still requires actual trusted review provenance and verified store-image manifests. Five additional source-stream checks; no actual filesystem/Android consent or persistence evidence.
