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
adb uninstall org.relay.test
adb uninstall org.relay.home
set +e
python3 tests/alert-fix/receiver.py 2>&1 | tee build/alert-fix/receiver.txt
receiver_status=${PIPESTATUS[0]}
set -e
test "$probe_status" = 0 && test "$receiver_status" = 0
