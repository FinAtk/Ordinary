#!/usr/bin/env bash
# Retry only this standalone dependency-resolution invocation. No build/test/lint retry.
set -euo pipefail
out=build/reminder-observation/dependency-resolution
mkdir -p "$out"
# Standing stop rule: one further attempt for the same transient cause.
max_attempts=2
backoff_seconds=30
for ((attempt=1; attempt<=max_attempts; attempt++)); do
    log="$out/attempt-$attempt.log"
    printf 'attempt=%s start_utc=%s\n' "$attempt" "$(date -u +%FT%TZ)" | tee "$log"
    if gradle --no-daemon --console=plain --init-script tests/android/resolve-debug-dependencies.gradle :app:ordinaryResolveDebugDependencies 2>&1 | tee -a "$log"; then
        printf 'attempt=%s result=success end_utc=%s\n' "$attempt" "$(date -u +%FT%TZ)" | tee -a "$log"
        exit 0
    else
        status=("${PIPESTATUS[@]}")
        rc="${status[0]}"
        tee_rc="${status[1]}"
    fi
    printf 'attempt=%s gradle_exit=%s log_exit=%s end_utc=%s\n' "$attempt" "$rc" "$tee_rc" "$(date -u +%FT%TZ)" | tee -a "$log"
    # Never retry evidence-write failures, cancellation, local configuration errors,
    # missing artifacts, authentication errors, or non-network failures.
    if ((tee_rc != 0)); then exit "$tee_rc"; fi
    if ((rc == 0 || rc >= 128)); then exit 1; fi
    if grep -Eiq 'Could not find |status code (401|403|404)|Compilation failed|Execution failed for task .*([Cc]ompile|[Tt]est|[Ll]int)' "$log"; then
        echo 'Non-retryable failure evidence; stop.' | tee -a "$log"
        exit "$rc"
    fi
    if ! grep -Eiq 'Could not (resolve|GET|HEAD|get resource|download)' "$log" ||
       ! grep -Eiq 'Received status code (429|500|502|503|504)([^0-9]|$)|Read timed out|Connect timed out|Connection reset|Connection timed out|Temporary failure in name resolution' "$log"; then
        echo 'No qualifying transient dependency-resolution evidence; stop.' | tee -a "$log"
        exit "$rc"
    fi
    if ((attempt == max_attempts)); then
        echo 'Transient dependency failure recurred; retry budget exhausted.' | tee -a "$log"
        exit "$rc"
    fi
    printf 'Transient dependency failure; backoff_seconds=%s\n' "$backoff_seconds" | tee -a "$log"
    sleep "$backoff_seconds"
done
exit 1
