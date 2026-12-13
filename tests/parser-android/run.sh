#!/usr/bin/env bash
set -euo pipefail
test "${GITHUB_ACTIONS:-}" = true
test "${ORDINARY_DISPOSABLE_PARSER:-}" = 1
[[ "${EXPECTED_API:-}" =~ ^(29|35)$ ]]
mapfile -t devices < <(adb devices | awk 'NR>1 && NF {print $1" "$2}')
test "${#devices[@]}" = 1
[[ "${devices[0]}" =~ ^emulator-[0-9]+\ device$ ]]
export ANDROID_SERIAL="${devices[0]%% *}"
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 || test "$(adb shell getprop ro.boot.qemu | tr -d '\r')" = 1
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = "$EXPECTED_API"
test "$(adb shell am get-current-user | tr -d '\r')" = 0
out=build/parser-android
(cd "$out" && sha256sum -c apk-hashes.txt)
for pkg in org.relay.home org.ordinary.parserprobe; do
  if adb shell pm path "$pkg" | grep -q '^package:'; then echo 'NOT REACHED: fresh disposable device required'; exit 1; fi
done
# Resolve external dialler independently of the app, without launching a call.
dial_component=$(adb shell cmd package resolve-activity --brief -a android.intent.action.DIAL | tr -d '\r' | tail -1)
[[ "$dial_component" =~ ^[a-zA-Z0-9_.]+/[a-zA-Z0-9_.$]+$ ]]
dial_package="${dial_component%%/*}"
test "$dial_package" != org.relay.home
test "$dial_package" != android
printf 'api=%s\nserial=%s\ndialler=%s\n' "$EXPECTED_API" "$ANDROID_SERIAL" "$dial_component" > "$out/device.txt"
collect_screens(){
  for name in messages-unavailable phone-unavailable native-dialler; do
    if adb exec-out run-as org.relay.home cat "files/parser-probe-evidence/$name.png" > "$out/$name.png.tmp" 2>/dev/null && test -s "$out/$name.png.tmp"; then
      mv "$out/$name.png.tmp" "$out/$name.png"
    else
      rm -f "$out/$name.png.tmp"
    fi
  done
}
trap 'collect_screens' EXIT
adb install "$out/before.apk"
adb install "$out/probe.apk"
probe(){
  local phase="$1"
  timeout 300 adb shell am instrument -w -r -e phase "$phase" -e expectedApi "$EXPECTED_API" -e dialPackage "$dial_package" org.ordinary.parserprobe/.ParserProbe | tr -d '\r' | tee "$out/$phase.txt"
  grep -Fxq "INSTRUMENTATION_RESULT: ordinary_result=PASS $phase" "$out/$phase.txt"
  grep -Fxq 'INSTRUMENTATION_CODE: -1' "$out/$phase.txt"
  ! grep -Eq 'INSTRUMENTATION_RESULT: (ordinary_result=FAIL|error=)|INSTRUMENTATION_FAILED' "$out/$phase.txt"
}
probe seed
# Same UID, same signer; no uninstall, clear, or test-state replacement.
adb install -r "$out/after.apk" | tr -d '\r' | tee "$out/replacement.txt"
grep -Fxq Success "$out/replacement.txt"
probe candidate
for i in $(seq -w 1 11); do test "$(grep -c "^INSTRUMENTATION_RESULT: P$i=PASS " "$out/candidate.txt")" = 1; done
collect_screens
for name in messages-unavailable phone-unavailable native-dialler; do test -s "$out/$name.png"; done
