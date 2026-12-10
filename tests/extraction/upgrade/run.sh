#!/usr/bin/env bash
set -euo pipefail
test "${GITHUB_ACTIONS:-}" = true
test "${ORDINARY_DISPOSABLE_EXTRACTION:-}" = 1
mapfile -t devices < <(adb devices | awk 'NR>1 && NF {print $1" "$2}')
test "${#devices[@]}" = 1
[[ "${devices[0]}" =~ ^emulator-[0-9]+\ device$ ]]
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 || test "$(adb shell getprop ro.boot.qemu | tr -d '\r')" = 1
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = "$EXPECTED_API"
test "$(adb shell am get-current-user | tr -d '\r')" = 0
out=build/extraction-upgrade
if adb shell pm path org.relay.home | grep -q '^package:'; then echo 'NOT REACHED: fresh disposable device required'; exit 1; fi
adb install "$out/before.apk"
adb install "$out/probe.apk"
probe(){
  local phase="$1"
  adb shell am instrument -w -r -e phase "$phase" org.ordinary.extraction.upgrade/.UpgradeProbe | tee "$out/$phase.txt"
  grep -Fxq "INSTRUMENTATION_RESULT: ordinary_result=PASS $phase" "$out/$phase.txt"
  ! grep -Eq 'INSTRUMENTATION_RESULT: (ordinary_result=FAIL|error=)|INSTRUMENTATION_FAILED' "$out/$phase.txt"
}
probe seed
# No uninstall/clear between builds; same versionCode replacement tests the
# actual manifest-only update without fabricating a version bump.
adb install -r "$out/after.apk" | tee "$out/replacement.txt"
grep -Fxq Success "$out/replacement.txt"
probe upgrade
grep -Fq 'PASS SAME KEY REPLACEMENT:' "$out/upgrade.txt"
grep -Fq 'PASS ACTUAL EXPORT REIMPORT:' "$out/upgrade.txt"
