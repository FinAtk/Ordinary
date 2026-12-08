#!/usr/bin/env bash
set -euo pipefail
adb install app/build/outputs/apk/debug/app-debug.apk
adb install build/alert-fix/probe.apk
api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
if (( api >= 33 )); then adb shell pm grant org.relay.home android.permission.POST_NOTIFICATIONS; fi
if (( api >= 31 )); then adb shell cmd appops set org.relay.home SCHEDULE_EXACT_ALARM allow; fi
set +e
adb shell am instrument -w -r org.relay.test/.DueAlertProbe | tee build/alert-fix/probe.txt
probe_status=${PIPESTATUS[0]}
set -e
# Android am instrument may exit 0 even when the test reports failure.
if ! grep -Fq 'PASS all runtime regression cases' build/alert-fix/probe.txt || grep -Eq 'FAIL runtime regression cases|HARNESS/INFRASTRUCTURE' build/alert-fix/probe.txt; then probe_status=1; fi
# Fail closed if any required instrumentation case was not actually executed.
for marker in 'PASS CASE exactly once: reset twice' 'PASS CASE exactly once: reset then old alarm callback'; do
  grep -Fxq "$marker" build/alert-fix/probe.txt || probe_status=1
done
test "$probe_status" = 0
python3 tests/alert-fix/reboot-clock.py | tee build/alert-fix/reboot-clock.txt
grep -Fxq 'PASS CASE exactly once: actual clock rollback and recross' build/alert-fix/reboot-clock.txt
grep -Fxq 'PASS CASE exactly once: two actual reboots' build/alert-fix/reboot-clock.txt
adb uninstall org.relay.test
adb uninstall org.relay.home
# Timed power-off crossing and process-death diagnostics remain separate.
