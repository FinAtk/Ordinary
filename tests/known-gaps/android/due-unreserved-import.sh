#!/usr/bin/env bash
set -euo pipefail
adb install app/build/outputs/apk/debug/app-debug.apk
adb install build/alert-fix/probe.apk
api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
if (( api >= 33 )); then adb shell pm grant org.relay.home android.permission.POST_NOTIFICATIONS; fi
if (( api >= 31 )); then adb shell cmd appops set org.relay.home SCHEDULE_EXACT_ALARM allow; fi
set +e
adb shell am instrument -w -r -e scenario restore-outbox org.relay.test/.DuePendingImportProbe | tee build/alert-fix/due-unreserved-known-gap.txt
probe_status=${PIPESTATUS[0]}
set -e
for marker in 'PASS CASE restore positive control: real recovery without import' 'PASS CASE restore no-op preserves unsubmitted batch' 'PASS CASE restore additive note preserves only existing batch' 'PASS CASE restore active batch is not posted twice' 'PASS CASE additive import preserves existing due unreserved obligation' 'PASS CASE merge boundary recovery excludes imported history' 'PASS CASE expired reservation defers without false delivery claim' 'PASS CASE ineligible reservation defers without false delivery claim' 'PASS all restore outbox cases'; do
  grep -Fxq "$marker" build/alert-fix/due-unreserved-known-gap.txt || probe_status=1
done
if grep -Eq 'FAIL restore outbox cases|HARNESS/INFRASTRUCTURE' build/alert-fix/due-unreserved-known-gap.txt; then probe_status=1; fi
test "$probe_status" = 0
