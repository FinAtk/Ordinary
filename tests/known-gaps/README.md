# Historical alert-loss diagnostic — retired source counterexample

The former source-order JVM diagnostic at d724410 demonstrated a possible ordinary-reset and import loss mechanism, not Android runtime delivery. PR #13 fixed ordinary-reset ordering; the diagnostic's historical source assertion is no longer valid. Removed by owner instruction 9 December 2026. Historical source and evidence remain available in Git at b9b05d3 and the earlier workflow runs; do not reinterpret the retired check as current acceptance.

RESTORE-OUTBOX-01 is distinct and remains source-confirmed in the current import handler until its own Android red/green tests pass. The separate Android diagnostic under android/ is retained, with its independent process-death reachability limitations. No new production change or gating relaxation in this removal.
