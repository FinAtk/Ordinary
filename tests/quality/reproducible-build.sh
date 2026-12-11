#!/usr/bin/env bash
set -euo pipefail
out="$PWD/build/reproducibility"
mkdir -p "$out"
git rev-parse HEAD > "$out/revision.txt"
java -version > "$out/java.txt" 2>&1
gradle --version > "$out/gradle.txt"
cat "$ANDROID_HOME/build-tools/35.0.0/source.properties" > "$out/build-tools.txt"
# Same checkout, runner, toolchain, dependency cache and debug signing key.
# Two clean, non-incremental builds; no build cache or task reuse.
for n in 1 2; do
  gradle --no-daemon --no-build-cache --rerun-tasks --console=plain :app:clean :app:assembleDebug 2>&1 | tee "$out/build-$n.log"
  cp app/build/outputs/apk/debug/app-debug.apk "$out/build-$n.apk"
  "$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --print-certs "$out/build-$n.apk" > "$out/signer-$n.txt"
done
grep -F 'Signer #1 certificate SHA-256 digest:' "$out/signer-1.txt" > "$out/cert-1.txt"
grep -F 'Signer #1 certificate SHA-256 digest:' "$out/signer-2.txt" > "$out/cert-2.txt"
cmp "$out/cert-1.txt" "$out/cert-2.txt"
(cd "$out"; sha256sum build-1.apk build-2.apk) | tee "$out/hashes.txt"
python3 tests/quality/compare-apks.py "$out/build-1.apk" "$out/build-2.apk" | tee "$out/zip-differences.txt"
cmp "$out/build-1.apk" "$out/build-2.apk"
echo 'PASS identical signed debug APK bytes on same runner; not independent-machine or release reproducibility'
