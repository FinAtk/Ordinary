#!/usr/bin/env bash
# Disposable CI-only signing identity shared by both real Ordinary builds and probe.
set -euo pipefail
test "${GITHUB_ACTIONS:-}" = true
base=8390b495d9c837c560ee222a190c838e1344a1b3
out="$PWD/build/extraction-upgrade"
mkdir -p "$out"/{classes,dex}
key="${RUNNER_TEMP:?}/ordinary-extraction-upgrade.jks"
test ! -e "$key"
trap 'rm -f "$key"' EXIT
keytool -genkeypair -alias fixture -keyalg RSA -keysize 2048 -validity 2 -storetype JKS -keystore "$key" -storepass fixture-only -keypass fixture-only -dname "CN=Disposable Ordinary upgrade"
sdk="${ANDROID_HOME:?}"
tools="$sdk/build-tools/35.0.0"
jar="$sdk/platforms/android-35/android.jar"
"$sdk/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$sdk" 'platforms;android-35' 'build-tools;35.0.0'
git worktree add --detach "$RUNNER_TEMP/extract-upgrade-before" "$base"
build_app(){
  local source="$1" name="$2"
  (
    cd "$source"
    bash tests/android/resolve-debug-dependencies.sh
    gradle --no-daemon :app:assembleDebug \
      -Pandroid.injected.signing.store.file="$key" \
      -Pandroid.injected.signing.store.password=fixture-only \
      -Pandroid.injected.signing.key.alias=fixture \
      -Pandroid.injected.signing.key.password=fixture-only
    cp app/build/outputs/apk/debug/app-debug.apk "$out/$name.apk"
    git rev-parse HEAD > "$out/$name-source.txt"
  )
}
build_app "$RUNNER_TEMP/extract-upgrade-before" before
build_app "$PWD" after
javac --release 8 -cp "$jar" -d "$out/classes" tests/extraction/upgrade/UpgradeProbe.java
mapfile -t classes < <(find "$out/classes" -name '*.class')
"$tools/d8" --min-api 29 --lib "$jar" --output "$out/dex" "${classes[@]}"
cat > "$out/AndroidManifest.xml" <<'EOF'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="org.ordinary.extraction.upgrade">
  <uses-sdk android:minSdkVersion="29" android:targetSdkVersion="35"/>
  <application android:label="Disposable Ordinary upgrade probe" android:debuggable="true"/>
  <instrumentation android:name="org.ordinary.extraction.upgrade.UpgradeProbe" android:targetPackage="org.relay.home"/>
</manifest>
EOF
"$tools/aapt" package -f -M "$out/AndroidManifest.xml" -I "$jar" -F "$out/probe-unsigned.apk"
(cd "$out/dex" && zip -q ../probe-unsigned.apk classes.dex)
"$tools/zipalign" -f 4 "$out/probe-unsigned.apk" "$out/probe-aligned.apk"
"$tools/apksigner" sign --ks "$key" --ks-key-alias fixture --ks-pass pass:fixture-only --key-pass pass:fixture-only --out "$out/probe.apk" "$out/probe-aligned.apk"
for apk in before after probe; do
  "$tools/apksigner" verify --print-certs "$out/$apk.apk" | grep -F 'Signer #1 certificate SHA-256 digest:' >> "$out/signers.txt"
done
test "$(wc -l < "$out/signers.txt")" = 3
test "$(sort -u "$out/signers.txt" | wc -l)" = 1
sha256sum "$out"/{before,after,probe}.apk > "$out/apk-hashes.txt"
test "$(sha256sum "$out/before.apk" | cut -d' ' -f1)" != "$(sha256sum "$out/after.apk" | cut -d' ' -f1)"
