# Private test signing and upgrades

CI debug APKs are useful for disposable testing but their signing keys may change between runners. Do not use them for ongoing personal data. For a persistent private test installation, use a locally retained key, outside the repository. This is not the public release key or a claim of production readiness.

On Windows with JDK 17, Android SDK Platform 35 and Build-Tools 35.0.0, clone or download the development branch. In the repository root, run:

```powershell
powershell -ExecutionPolicy Bypass -File .\tools\sign-private-test.ps1 -InitialiseKey
```

Choose a strong password at the interactive prompt and back up the generated PKCS12 keystore in a secure location. Never upload it to GitHub, send it in chat, or share the password. For all subsequent builds use the same script without -InitialiseKey. The script builds the unsigned release variant, aligns it, signs it with your retained private test key and verifies the resulting signature and checksum. It does not install anything.

Install app/build/private-test/ordinary-private-test.apk manually or with adb install -r. The package ID is unchanged. If you have an existing CI debug installation signed by another key, Android will reject the replacement; export data and verify recovery before deliberately uninstalling it. A same-key upgrade requires an equal or greater versionCode; future milestones should increment versionCode. Keep a previous APK and a verified backup; Android normally rejects downgrades, and the data format may change. Do not promise lossless rollback.

The script has not yet been run against a real local signing key. Public signing and distribution require a separate release policy, a secured release key and validated update tests.
