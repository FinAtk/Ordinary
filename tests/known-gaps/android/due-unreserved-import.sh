#!/usr/bin/env bash
set -euo pipefail
adb install app/build/outputs/apk/debug/app-debug.apk
adb install build/alert-fix/probe.apk
api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
if (( api >= 33 )); then adb shell pm grant org.relay.home android.permission.POST_NOTIFICATIONS; fi
if (( api >= 31 )); then adb shell cmd appops set org.relay.home SCHEDULE_EXACT_ALARM allow; fi
# Every case runs once in a fresh process on the same verified APK pair.
# No retry, no failed case omitted, no product hooks. Preserve original
# aggregate evidence path and exact case markers.
cases=(
  'restore positive control: real recovery without import'
  'restore no-op preserves unsubmitted batch'
  'restore additive note preserves only existing batch'
  'restore active batch is not posted twice'
  'additive import preserves existing due unreserved obligation'
  'merge boundary recovery excludes imported history'
  'expired reservation defers without false delivery claim'
  'ineligible reservation defers without false delivery claim'
)
out=build/alert-fix/due-unreserved-known-gap.txt
: > "$out"
probe_status=0
for i in "${!cases[@]}"; do
  name="${cases[$i]}"
  log="build/alert-fix/due-unreserved-case-$i.txt"
  # Synthetic fixtures only: force-stop between independent cases; never
  # clear app data or change the recorded preconditions after setup.
  adb shell am force-stop org.relay.home
  set +e
  adb shell am instrument -w -r -e scenario restore-outbox -e restore_case_index "$i" org.relay.test/.DuePendingImportProbe | tee "$log"
  statuses=("${PIPESTATUS[@]}")
  set -e
  cat "$log" >> "$out"
  if (( statuses[0] != 0 || statuses[1] != 0 )) ||
     ! grep -Fxq "PASS CASE $name" "$log" ||
     ! grep -Fxq 'PASS all restore outbox cases' "$log" ||
     [[ "$(grep -c '^PASS CASE ' "$log" || true)" != 1 ]] ||
     grep -Eq 'FAIL restore outbox cases|HARNESS/INFRASTRUCTURE' "$log"; then
    probe_status=1
    echo "FAILED isolated case $i: $name" | tee -a "$out"
    adb shell dumpsys activity activities > "build/alert-fix/failed-case-$i-activity.txt" || true
    adb shell dumpsys window windows > "build/alert-fix/failed-case-$i-window.txt" || true
  fi
done
for name in "${cases[@]}"; do
  grep -Fxq "PASS CASE $name" "$out" || probe_status=1
done
if [[ "$(grep -c '^PASS CASE ' "$out" || true)" != "${#cases[@]}" ]] ||
   [[ "$(grep -c '^PASS all restore outbox cases$' "$out" || true)" != "${#cases[@]}" ]] ||
   grep -Eq 'FAIL restore outbox cases|HARNESS/INFRASTRUCTURE' "$out"; then
  probe_status=1
fi
test "$probe_status" = 0
