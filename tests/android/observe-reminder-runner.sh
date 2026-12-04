#!/usr/bin/env bash
# Observation only: no device state changes, no retries, no assertions.
# Additional probes have their own short bound; existing smoke timeouts unchanged.
mode="${1:-}"
out=build/reminder-observation
mkdir -p "$out" || exit 0
if [[ "$mode" == host ]]; then
  {
    printf 'run_id=%s\nrun_attempt=%s\nevent=%s\nrevision=%s\napi=%s\n' "${GITHUB_RUN_ID:-unknown}" "${GITHUB_RUN_ATTEMPT:-unknown}" "${GITHUB_EVENT_NAME:-unknown}" "${GITHUB_SHA:-unknown}" "${OBSERVATION_API:-unknown}"
    printf 'runner_image=%s\nrunner_image_version=%s\nrunner_arch=%s\n' "${ImageOS:-unknown}" "${ImageVersion:-unknown}" "${RUNNER_ARCH:-unknown}"
    date -u '+host_observed_utc=%Y-%m-%dT%H:%M:%S.%NZ'
    lscpu
    printf 'available_logical_cpus='; nproc
    grep -E '^(MemTotal|MemAvailable|SwapTotal):' /proc/meminfo
    printf 'cgroup_cpu_max='; cat /sys/fs/cgroup/cpu.max 2>/dev/null || echo unavailable
    printf 'cgroup_memory_max='; cat /sys/fs/cgroup/memory.max 2>/dev/null || echo unavailable
  } > "$out/runner.txt" 2>&1
elif [[ "$mode" == ready ]]; then
  {
    date -u '+ready_observed_utc=%Y-%m-%dT%H:%M:%S.%NZ'
    echo 'Host emulator process PID, elapsed seconds since launch (upper bound to observed readiness), command and arguments:'
    ps -eww -o pid=,etimes=,comm=,args= | awk '$3 ~ /^(qemu-system|emulator)/ { print }'
    echo 'Installed emulator version:'
    timeout 5s "${ANDROID_HOME}/emulator/emulator" -version || echo 'version probe unavailable'
    serial="$(timeout 5s adb devices | awk '/^emulator-[0-9]+[[:space:]]+device$/ {print $1}')"
    if [[ "$serial" =~ ^emulator-[0-9]+$ ]]; then
      printf 'serial=%s\n' "$serial"
      # This is the guest boot event elapsed time (milliseconds from guest boot),
      # not the QEMU stdout "Boot completed in" duration. Keep raw data for review.
      echo 'Guest boot status, uptime and boot-progress-enable-screen event:'
      timeout 5s adb -s "$serial" shell 'echo sys.boot_completed=$(getprop sys.boot_completed); echo ro.build.fingerprint=$(getprop ro.build.fingerprint); echo guest_uptime_seconds; cat /proc/uptime; logcat -b events -d -v brief -s boot_progress_enable_screen:V "*:S"' || echo 'guest boot observation unavailable'
    else
      echo 'Exactly one ready emulator not observed; no guest probe performed'
    fi
  } > "$out/emulator-ready.txt" 2>&1
else
  printf 'Unknown observation mode: %s\n' "$mode" >&2
fi
# The observation must never determine the reminder assertion outcome.
exit 0
