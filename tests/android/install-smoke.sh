#!/usr/bin/env bash
set -euo pipefail
# Deliberately restricted to an isolated emulator, never a physical phone.
serial=$(adb devices | awk '$1 ~ /^emulator-/ && $2 == "device" {print $1}')
[[ "$serial" =~ ^emulator-[0-9]+$ ]] || { echo "Exactly one running emulator required"; exit 1; }
a(){ adb -s "$serial" "$@"; }
pkg=org.relay.home
component="$pkg/.HomeActivity"
out=build/smoke
mkdir -p "$out"
api=$(a shell getprop ro.build.version.sdk | tr -d '\r')
[[ "$api" =~ ^[0-9]+$ ]]
user=$(a shell am get-current-user | tr -d '\r')
[[ "$user" =~ ^[0-9]+$ ]]
resolve_home(){ a shell cmd package resolve-activity --brief --user "$user" -a android.intent.action.MAIN -c android.intent.category.HOME | tr -d '\r' | tail -1; }
normalize(){ local p="${1%%/*}" cls="${1#*/}"; [[ "$cls" != .* ]] || cls="$p$cls"; printf "%s/%s\n" "$p" "$cls"; }
# A fresh AOSP image can temporarily resolve HOME to sdksetup before
# Launcher3 becomes the role holder. Record the raw observation, not an
# unqualified setup activity as a restoration target (run 47133947372).
observed_home=$(resolve_home)
printf "%s\n" "$observed_home" > "$out/observed-home.txt"
# This harness runs only on disposable default AOSP emulator images.
# Discover the actual enabled stock HOME activity; never invent a component.
candidates=$(a shell cmd package query-activities --brief --user "$user" -a android.intent.action.MAIN -c android.intent.category.HOME -p com.android.launcher3 | tr -d '\r')
printf "%s\n" "$candidates" > "$out/stock-home-candidates.txt"
mapfile -t stock_homes < <(printf "%s\n" "$candidates" | grep -E '^com\.android\.launcher3/[A-Za-z0-9_.$]+
# A role transition can be asynchronous. Require two consecutive matching
# resolutions; never treat shell exit status alone as evidence of recovery.
await_home(){
  local want="$1" actual="" consecutive=0 i
  for ((i=0;i<8;i++)); do
    actual=$(resolve_home) || actual=""
    printf "resolve: %s\n" "$actual"
    if [[ "$actual" == */* && "$(normalize "$actual")" == "$(normalize "$want")" ]]; then
      consecutive=$((consecutive+1)); [[ "$consecutive" -lt 2 ]] || return 0
    else consecutive=0; fi
    sleep 1
  done
  return 1
}
switch_home(){
  local want="$1" attempt
  for attempt in 1 2; do
    echo "set-home-activity attempt $attempt: $want"
    if a shell cmd package set-home-activity --user "$user" "$want"; then :; else echo "Package command reported failure"; fi
    if await_home "$want"; then return 0; fi
  done
  if ((api>=29)); then
    echo "Trying Android HOME role for ${want%%/*}"
    if a shell cmd role add-role-holder --user "$user" android.app.role.HOME "${want%%/*}"; then :; else echo "Role command reported failure"; fi
    if await_home "$want"; then return 0; fi
    a shell dumpsys role || true
  fi
  echo "Home transition could not be verified: $want"; return 1
}
# Establish that the chosen baseline really qualifies and resolves BEFORE
# Ordinary is installed. Keep the same exact-match/two-sample recovery check.
if ! await_home "$oldhome" > "$out/baseline-home-resolution.txt"; then
  switch_home "$oldhome" | tee "$out/baseline-home-selection.txt"
fi
baseline=$(resolve_home)
[[ "$baseline" != "$pkg/"* && "$(normalize "$baseline")" == "$(normalize "$oldhome")" ]]
cleanup(){
  rc=$?
  set +e
  a logcat -d -v threadtime > "$out/logcat.txt"
  a exec-out screencap -p > "$out/final.png"
  if ! switch_home "$oldhome" > "$out/recovery.txt" 2>&1; then rc=1; fi
  a shell input keyevent KEYCODE_HOME
  a uninstall "$pkg" >> "$out/recovery.txt" 2>&1 || rc=1
  if ! await_home "$oldhome" >> "$out/recovery.txt" 2>&1; then rc=1; fi
  exit "$rc"
}
trap cleanup EXIT
# Clearing every buffer is unsupported on some old emulator images. Retain the
# existing crash buffer and fail closed if it cannot be read or is contaminated.
a logcat -b crash -d > "$out/crashes-before.txt"
if grep -q 'Process: org.relay.home' "$out/crashes-before.txt"; then
  echo "Existing Ordinary crash in fresh emulator; invalid baseline"; exit 1
fi
printf "%s\n" "$api" | tee "$out/api.txt"
a install app/build/outputs/apk/debug/app-debug.apk | tee "$out/install.txt"
grep -q Success "$out/install.txt"
a shell input keyevent KEYCODE_WAKEUP
a shell wm dismiss-keyguard
a shell am start -W -n "$component" | tee "$out/launch.txt"
grep -q 'Status: ok' "$out/launch.txt"
# Inspect the actual foreground window and the accessibility tree.
python3 tests/android/smoke-ui.py "$serial" "$out" initial
switch_home "$component" | tee "$out/home-selection.txt"
selected=$(resolve_home)
printf '%s\n' "$selected" | tee "$out/selected-home.txt"
[[ "$(normalize "$selected")" == "$(normalize "$component")" ]]
a shell input keyevent KEYCODE_HOME
python3 tests/android/smoke-ui.py "$serial" "$out" selected
# Re-enter after force stop; no permissions granted.
a shell am force-stop "$pkg"
a shell am start -W -n "$component"
python3 tests/android/smoke-ui.py "$serial" "$out" restart
# Restore the stock home and verify that it actually resolves.
switch_home "$oldhome" | tee "$out/home-restoration.txt"
restored=$(resolve_home)
printf '%s\n' "$restored" | tee "$out/restored-home.txt"
[[ "$(normalize "$restored")" == "$(normalize "$oldhome")" ]]
[[ "$restored" != "$pkg/"* ]] || { echo "Ordinary is still the default HOME"; exit 1; }
a shell input keyevent KEYCODE_HOME
a logcat -b crash -d > "$out/crashes.txt"
if grep -q 'Process: org.relay.home' "$out/crashes.txt"; then
  echo "Ordinary crashed during smoke test"; exit 1
fi
echo "PASS install, launch, navigation, home selection, relaunch and stock home restoration"
 | sort -u)
[[ "${#stock_homes[@]}" -gt 0 ]] || { echo "No verified AOSP stock HOME candidate"; exit 1; }
oldhome=""
for candidate in "${stock_homes[@]}"; do
  if [[ "$(normalize "$candidate")" == "$(normalize "$observed_home")" ]]; then
    oldhome="$observed_home"
    printf "%s\n" "$oldhome" > "$out/original-home.txt"
    break
  fi
done
if [[ -z "$oldhome" ]]; then
  [[ "${#stock_homes[@]}" -eq 1 ]] || { echo "Ambiguous stock HOME candidates; cannot choose safely"; exit 1; }
  oldhome="${stock_homes[0]}"
  echo "Observed HOME is not a verified Launcher3 activity: $observed_home; using discovered stock HOME: $oldhome"
fi
printf "%s\n" "$oldhome" > "$out/restoration-target.txt"
# A role transition can be asynchronous. Require two consecutive matching
# resolutions; never treat shell exit status alone as evidence of recovery.
await_home(){
  local want="$1" actual="" consecutive=0 i
  for ((i=0;i<8;i++)); do
    actual=$(resolve_home) || actual=""
    printf "resolve: %s\n" "$actual"
    if [[ "$actual" == */* && "$(normalize "$actual")" == "$(normalize "$want")" ]]; then
      consecutive=$((consecutive+1)); [[ "$consecutive" -lt 2 ]] || return 0
    else consecutive=0; fi
    sleep 1
  done
  return 1
}
switch_home(){
  local want="$1" attempt
  for attempt in 1 2; do
    echo "set-home-activity attempt $attempt: $want"
    if a shell cmd package set-home-activity --user "$user" "$want"; then :; else echo "Package command reported failure"; fi
    if await_home "$want"; then return 0; fi
  done
  if ((api>=29)); then
    echo "Trying Android HOME role for ${want%%/*}"
    if a shell cmd role add-role-holder --user "$user" android.app.role.HOME "${want%%/*}"; then :; else echo "Role command reported failure"; fi
    if await_home "$want"; then return 0; fi
    a shell dumpsys role || true
  fi
  echo "Home transition could not be verified: $want"; return 1
}
cleanup(){
  rc=$?
  set +e
  a logcat -d -v threadtime > "$out/logcat.txt"
  a exec-out screencap -p > "$out/final.png"
  if ! switch_home "$oldhome" > "$out/recovery.txt" 2>&1; then rc=1; fi
  a shell input keyevent KEYCODE_HOME
  a uninstall "$pkg" >> "$out/recovery.txt" 2>&1 || rc=1
  if ! await_home "$oldhome" >> "$out/recovery.txt" 2>&1; then rc=1; fi
  exit "$rc"
}
trap cleanup EXIT
# Clearing every buffer is unsupported on some old emulator images. Retain the
# existing crash buffer and fail closed if it cannot be read or is contaminated.
a logcat -b crash -d > "$out/crashes-before.txt"
if grep -q 'Process: org.relay.home' "$out/crashes-before.txt"; then
  echo "Existing Ordinary crash in fresh emulator; invalid baseline"; exit 1
fi
printf "%s\n" "$api" | tee "$out/api.txt"
a install app/build/outputs/apk/debug/app-debug.apk | tee "$out/install.txt"
grep -q Success "$out/install.txt"
a shell input keyevent KEYCODE_WAKEUP
a shell wm dismiss-keyguard
a shell am start -W -n "$component" | tee "$out/launch.txt"
grep -q 'Status: ok' "$out/launch.txt"
# Inspect the actual foreground window and the accessibility tree.
python3 tests/android/smoke-ui.py "$serial" "$out" initial
switch_home "$component" | tee "$out/home-selection.txt"
selected=$(resolve_home)
printf '%s\n' "$selected" | tee "$out/selected-home.txt"
[[ "$(normalize "$selected")" == "$(normalize "$component")" ]]
a shell input keyevent KEYCODE_HOME
python3 tests/android/smoke-ui.py "$serial" "$out" selected
# Re-enter after force stop; no permissions granted.
a shell am force-stop "$pkg"
a shell am start -W -n "$component"
python3 tests/android/smoke-ui.py "$serial" "$out" restart
# Restore the stock home and verify that it actually resolves.
switch_home "$oldhome" | tee "$out/home-restoration.txt"
restored=$(resolve_home)
printf '%s\n' "$restored" | tee "$out/restored-home.txt"
[[ "$(normalize "$restored")" == "$(normalize "$oldhome")" ]]
a shell input keyevent KEYCODE_HOME
a logcat -b crash -d > "$out/crashes.txt"
if grep -q 'Process: org.relay.home' "$out/crashes.txt"; then
  echo "Ordinary crashed during smoke test"; exit 1
fi
echo "PASS install, launch, navigation, home selection, relaunch and stock home restoration"
