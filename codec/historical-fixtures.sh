#!/usr/bin/env bash
set -euo pipefail
api="$1"
out=build/historical-fixtures
mkdir -p "$out"
apk=historical/app/build/outputs/apk/debug/app-debug.apk
{
  echo "Historical source: $(git -C historical rev-parse HEAD)"
  echo "Codec/test revision: $(git rev-parse HEAD)"
  echo "Export method: instrumentation invokes unmodified historical OrganiserStore.exportJson on synthetic stores in target cache; not UI/SAF."
  echo "Toolchain: JDK 17, Gradle 8.9, AGP 8.7.3, SDK platform/build-tools 35"
  java -version
  gradle --version
  echo "Emulator API: $(adb shell getprop ro.build.version.sdk | tr -d '\r')"
  adb shell getprop ro.build.fingerprint
  sha256sum "$apk" build/codec-probe/probe.apk
  echo "Fixture inputs: codec/src/androidTest/java/org/relay/backup/HistoricalProbe.java at codec/test revision; no personal data."
} > "$out/provenance.txt" 2>&1
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = "$api"
adb install "$apk"
adb install -t build/codec-probe/probe.apk
adb shell am instrument -w -r org.relay.backup.probe/org.relay.backup.HistoricalProbe | tee "$out/instrumentation.txt"
grep -F 'ordinary_result=PASS' "$out/instrumentation.txt"
grep -F 'INSTRUMENTATION_CODE: -1' "$out/instrumentation.txt"
for name in empty typical edge lone-surrogate; do
  adb exec-out run-as org.relay.home cat "cache/ordinary-fixtures/$name.json" > "$out/$name.json"
  test -s "$out/$name.json"
done
(cd "$out" && sha256sum empty.json typical.json edge.json lone-surrogate.json > SHA256SUMS)
