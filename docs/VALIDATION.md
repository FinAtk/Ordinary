# Hardware / emulator acceptance checklist

Record OS version, device model, build SHA256, results and logcat. Start with emulator; Wallet NFC, emergency calling, USB storage, Australian carrier compatibility, tethering and battery performance need physical hardware.

1. Install debug APK; start as ordinary app. Verify home layout, clock changes, dark status/navigation bars, large text, keyboard and rotation. Check small-screen scrolling and talkback focus.
2. Use default home chooser; press Home from another app; confirm RELAY opens. Restore stock home from Settings. Repeat after reboot.
3. Assign Messages, Mail and browser; verify each launches selected app. Test absent/uninstalled target and fallback. Search app directory. Dial screen should open without placing a call.
4. Type note; rotate, kill process and reopen; confirm retained content; share to a chosen app.
5. Search a real address in all four travel modes; verify Maps receives destination and mode. Test with Maps absent.
6. Pick JPEG/PDF/video from system picker; verify copied local bytes, reopen and share; restart app, disconnect SD/USB, confirm local copy remains; remove local copy and confirm source not deleted.
7. Test hotspot shortcut and fallback; verify Android controls are used. Enter manual tracking; save and reopen; check carrier website. Confirm Wallet/bank shortcuts launch native apps; no financial data is read.
8. Collect performance using `adb shell dumpsys meminfo org.relay.home` after 60 seconds idle; use `adb shell am force-stop org.relay.home` then `adb shell am start -W -n org.relay.home/.HomeActivity` for cold startup. Repeat 5 times and record median; note emulator vs actual hardware. Check APK file size and `adb logcat -d -s AndroidRuntime` for crashes.

Targets, not measured: core APK <3 MB; idle PSS <40 MB; median cold start <500 ms on target hardware. No background polling. Do not treat emulator measurements as final device results.

## Additional 0.8 acceptance gates
- Set each prospective profile; verify persisted after restart. Confirm no external app sound policy changes.
- Preview each sound/haptic once at low system volume. Confirm no overlap, no looping, stops on leaving screen, silent mode and DND respected. Test with and without amplitude control and headphones.
- Switch Wi-Fi/mobile data/airplane mode, return to Connectivity; compare against system-reported status. Confirm no invented hotspot status. Check hotspot with a real iPad.
- Restore a valid JSON export, then repeat (no duplicates). Try conflicting entry, malformed data, unsupported schema, oversized file, cancelled picker and activity rotation. Verify original local entries remain unchanged on failure.
- Test Back with scrolled lists and keyboard, rotation, TalkBack and 200% font scaling. Profile disk writes during restore and draft flush.
- Use `tests/device-evidence.ps1` for preliminary ADB measurements. Inspect merged manifest permissions and APK size. Do not infer actual acoustic quality, notification delivery or payment compatibility from JVM tests.
