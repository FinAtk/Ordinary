#!/usr/bin/env bash
# CI-only, isolated test APKs. Never modifies or signs Ordinary.
set -euo pipefail
test "${GITHUB_ACTIONS:-}" = true
sdk="${ANDROID_HOME:?}"
tools="$sdk/build-tools/35.0.0"
jar="$sdk/platforms/android-35/android.jar"
out="$PWD/build/extraction-transport"
mkdir -p "$out/classes" "$out/dex"
javac --release 8 -classpath "$jar" -d "$out/classes" tests/extraction/transport/Probe.java
"$tools/d8" --min-api 29 --lib "$jar" --output "$out/dex" $(find "$out/classes" -name '*.class')
# Disposable synthetic signing identity, neither retained nor used for release.
key="${RUNNER_TEMP:?}/ordinary-extraction-fixture.jks"
test ! -e "$key"
trap 'rm -f "$key"' EXIT
keytool -genkeypair -alias fixture -keyalg RSA -keysize 2048 -validity 2 -storetype JKS -keystore "$key" -storepass fixture-only -keypass fixture-only -dname "CN=Disposable Ordinary extraction fixture"
for kind in control excluded rootonly externalonly; do
  pkg="org.ordinary.extraction.$kind"
  dir="$out/$kind"
  mkdir -p "$dir/res/xml"
  refs=""
  resources=()
  if [[ "$kind" != control ]]; then
    for rule in ordinary_backup_rules.xml ordinary_data_extraction_rules.xml; do
      if [[ "$kind" = excluded ]]; then
        cp "app/src/main/res/xml/$rule" "$dir/res/xml/$rule"
        cmp "app/src/main/res/xml/$rule" "$dir/res/xml/$rule"
      else
        python3 tests/extraction/transport/differential_rules.py "$kind" "app/src/main/res/xml/$rule" "$dir/res/xml/$rule"
      fi
      sha256sum "$dir/res/xml/$rule" >> "$out/rule-hashes.txt"
    done
    "$tools/aapt2" compile --dir "$dir/res" -o "$dir/res.zip"
    resources=(-R "$dir/res.zip")
    refs='android:fullBackupContent="@xml/ordinary_backup_rules" android:dataExtractionRules="@xml/ordinary_data_extraction_rules"'
  fi
  cat > "$dir/AndroidManifest.xml" <<EOF
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$pkg" android:versionCode="1">
  <uses-sdk android:minSdkVersion="29" android:targetSdkVersion="35"/>
  <application android:label="Disposable extraction $kind" android:allowBackup="true" android:debuggable="true" $refs>
    <activity android:name="org.ordinary.extraction.fixture.Probe" android:exported="true"/>
  </application>
</manifest>
EOF
  "$tools/aapt2" link -I "$jar" --manifest "$dir/AndroidManifest.xml" -o "$dir/unsigned.apk" "${resources[@]}"
  (cd "$out/dex" && zip -q -j "$dir/unsigned.apk" classes.dex)
  "$tools/zipalign" -f 4 "$dir/unsigned.apk" "$dir/aligned.apk"
  "$tools/apksigner" sign --ks "$key" --ks-key-alias fixture --ks-pass pass:fixture-only --key-pass pass:fixture-only --out "$out/$kind.apk" "$dir/aligned.apk"
  "$tools/apksigner" verify --min-sdk-version 29 --print-certs "$out/$kind.apk" >> "$out/certificates.txt"
  "$tools/aapt2" dump xmltree "$out/$kind.apk" --file AndroidManifest.xml > "$out/$kind-manifest.txt"
done
sha256sum "$out/control.apk" "$out/excluded.apk" "$out/rootonly.apk" "$out/externalonly.apk" > "$out/apk-hashes.txt"
