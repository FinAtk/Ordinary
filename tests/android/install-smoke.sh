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
oldhome=$(a shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tr -d '\r' | tail -1)
[[ "$oldhome" == */* && "$oldhome" != "$pkg/"* && "$oldhome" != android/* ]] || { echo "No restorable original home: $oldhome"; exit 1; }
cleanup(){
  rc=$?
  set +e
  a logcat -d -v threadtime > "$out/logcat.txt"
  a exec-out screencap -p > "$out/final.png"
  a shell cmd package set-home-activity "$oldhome" > "$out/recovery.txt" 2>&1
  a shell input keyevent KEYCODE_HOME
  a uninstall "$pkg" >> "$out/recovery.txt" 2>&1
  exit "$rc"
}
trap cleanup EXIT
# Clearing every buffer is unsupported on some old emulator images. Retain the
# existing crash buffer and fail closed if it cannot be read or is contaminated.
a logcat -b crash -d > "$out/crashes-before.txt"
if grep -q 'Process: org.relay.home' "$out/crashes-before.txt"; then
  echo "Existing Ordinary crash in fresh emulator; invalid baseline"; exit 1
fi
a shell getprop ro.build.version.sdk | tee "$out/api.txt"
a install app/build/outputs/apk/debug/app-debug.apk | tee "$out/install.txt"
grep -q Success "$out/install.txt"
a shell input keyevent KEYCODE_WAKEUP
a shell wm dismiss-keyguard
a shell am start -W -n "$component" | tee "$out/launch.txt"
grep -q 'Status: ok' "$out/launch.txt"
# Inspect the actual foreground window and the accessibility tree.
python3 tests/android/smoke-ui.py "$serial" "$out" initial
a shell cmd package set-home-activity "$component" | tee "$out/home-selection.txt"
selected=$(a shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tr -d '\r' | tail -1)
printf '%s\n' "$selected" | tee "$out/selected-home.txt"
[[ "$selected" == "$component" || "$selected" == "$pkg/$pkg.HomeActivity" ]]
a shell input keyevent KEYCODE_HOME
python3 tests/android/smoke-ui.py "$serial" "$out" selected
# Re-enter after force stop; no permissions granted.
a shell am force-stop "$pkg"
a shell am start -W -n "$component"
python3 tests/android/smoke-ui.py "$serial" "$out" restart
# Restore the stock home and verify that it actually resolves.
a shell cmd package set-home-activity "$oldhome"
restored=$(a shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tr -d '\r' | tail -1)
printf '%s\n' "$restored" | tee "$out/restored-home.txt"
[[ "$restored" == "$oldhome" ]]
a shell input keyevent KEYCODE_HOME
a logcat -b crash -d > "$out/crashes.txt"
if grep -q 'Process: org.relay.home' "$out/crashes.txt"; then
  echo "Ordinary crashed during smoke test"; exit 1
fi
echo "PASS install, launch, navigation, home selection, relaunch and stock home restoration"
