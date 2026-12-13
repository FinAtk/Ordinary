#!/usr/bin/env bash
set -euo pipefail
# CI only: the two application APKs are built from exact pinned commits, NOT harness HEAD.
test "${GITHUB_ACTIONS:-}" = true
test "${ORDINARY_DISPOSABLE_PARSER:-}" = 1
before=22fe6b5e4962a765ca76c8e592f40321e656aa20
after=1698da6ca4e52f77e54c19b6f1a2c0976bab4dc5
out="$PWD/build/parser-android"
mkdir -p "$out"/{classes,dex}
sdk="${ANDROID_HOME:?}"; tools="$sdk/build-tools/35.0.0"; jar="$sdk/platforms/android-35/android.jar"
"$sdk/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$sdk" 'platforms;android-35' 'build-tools;35.0.0'
key="${RUNNER_TEMP:?}/ordinary-parser-disposable.jks"
test ! -e "$key"
trap 'rm -f "$key"' EXIT
keytool -genkeypair -alias fixture -keyalg RSA -keysize 2048 -validity 2 -storetype JKS -keystore "$key" -storepass fixture-only -keypass fixture-only -dname 'CN=Disposable Ordinary parser'
build_app(){
  local rev="$1" tree="$2" name="$3" src="$RUNNER_TEMP/parser-$3"
  test "$(git rev-parse "$rev^{tree}")" = "$tree"
  git worktree add --detach "$src" "$rev"
  (
    cd "$src"
    test "$(git rev-parse HEAD)" = "$rev"
    bash tests/android/resolve-debug-dependencies.sh
    gradle --no-daemon :app:assembleDebug \
      -Pandroid.injected.signing.store.file="$key" -Pandroid.injected.signing.store.password=fixture-only \
      -Pandroid.injected.signing.key.alias=fixture -Pandroid.injected.signing.key.password=fixture-only
    cp app/build/outputs/apk/debug/app-debug.apk "$out/$name.apk"
    printf '%s %s\n' "$(git rev-parse HEAD)" "$(git rev-parse HEAD^{tree})" > "$out/$name-source.txt"
  )
}
build_app "$before" e103d3e15af051e8485e2e88ea8f58dca703e6f3 before
build_app "$after" 7659e8612a6861f299411234610db1faf8ce0852 after
javac --release 8 -cp "$jar" -d "$out/classes" tests/parser-android/{ParserCases,ParserProbe}.java
mapfile -t classes < <(find "$out/classes" -name '*.class')
"$tools/d8" --min-api 29 --lib "$jar" --output "$out/dex" "${classes[@]}"
cat > "$out/AndroidManifest.xml" <<'MANIFEST'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="org.ordinary.parserprobe">
  <uses-sdk android:minSdkVersion="29" android:targetSdkVersion="35"/>
  <application android:label="Disposable Ordinary parser probe" android:debuggable="true"/>
  <instrumentation android:name="org.ordinary.parserprobe.ParserProbe" android:targetPackage="org.relay.home"/>
</manifest>
MANIFEST
"$tools/aapt" package -f -M "$out/AndroidManifest.xml" -I "$jar" -F "$out/probe-unsigned.apk"
(cd "$out/dex" && zip -q ../probe-unsigned.apk classes.dex)
"$tools/zipalign" -f 4 "$out/probe-unsigned.apk" "$out/probe-aligned.apk"
"$tools/apksigner" sign --ks "$key" --ks-key-alias fixture --ks-pass pass:fixture-only --key-pass pass:fixture-only --out "$out/probe.apk" "$out/probe-aligned.apk"
for apk in before after probe; do
  "$tools/apksigner" verify --print-certs "$out/$apk.apk" | grep -F 'Signer #1 certificate SHA-256 digest:' >> "$out/signers.txt"
done
test "$(wc -l < "$out/signers.txt")" = 3
test "$(sort -u "$out/signers.txt" | wc -l)" = 1
(cd "$out" && sha256sum before.apk after.apk probe.apk > apk-hashes.txt)
test "$(sha256sum "$out/before.apk" | cut -d' ' -f1)" != "$(sha256sum "$out/after.apk" | cut -d' ' -f1)"
