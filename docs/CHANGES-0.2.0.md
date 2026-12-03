# RELAY 0.2.0 — Files and passes

## Implemented in source
- Native dark interface retained. Wallet entry opens a passes hub, with Google Wallet first and local documents separately below. No simulated payment card or barcode.
- Android Storage Access Framework multiple selection: select mounted SD/USB files or local documents. Copy rather than link. Earlier 0.1.1 links remain available; explicitly re-import for offline copies.
- Private file library, staged writes, SHA-256 stream and disk read-back, known-length checks, atomic directory publication. Originals are never modified. Filename collisions are retained separately; exact same-category/name/MIME/content duplicates are reused only after verifying the existing copy.
- Imports on a worker, current name and bytes read, completed count, stop request, completed entries preserved. Failed or cancelled files are not published. After process death partial staging is cleaned on next library open; reselect remaining files. Stop may wait for a blocked provider read. No automatic background service or guaranteed continuation after OS process termination.
- Open/share via scoped read-only URI grant using AndroidX FileProvider, explicitly selected original. Export via system create-document picker; source digest checked during export, destination read-back not verified. If export fails, destination may contain partial data. No private original can be edited via these actions.
- Local copies are deleted only after confirmation. No separate trash/undo for deletion yet. Data removed on uninstall/clear data; export important items first. No automatic cloud upload by RELAY, but a user-selected system provider/receiving app may use cloud services.

## Decisions and limitations
- AndroidX Core 1.15.0 added only for standard FileProvider instead of custom file-sharing security code. APK size and memory impact remain unmeasured. No new requested runtime permissions. AndroidX manifest merging must be inspected after the real build.
- Native external viewers for images/videos/PDFs; RAW support depends on installed viewers. No internal gallery, thumbnail cache, playback feed, camera control, PTP or Wi-Fi transfer in this version. USB/SD availability depends on phone, reader and filesystem.
- Stored PDF tickets or static QR codes are not equivalent to live/rotating tickets. Google Wallet and issuer support still required for payments and compatible dynamic passes.
- Large directory performance, corrupted library recovery, storage pressure, process death, provider cancellation, share grants, export behaviour and system UI must be validated on actual Android. No security audit performed. No iMessage or WhatsApp integrations added.

## Evidence and design decisions
- Norman: immediate feedback and recovery paths; progress is factual, not animated decoration.
- Shneiderman: explicit selection and user-directed transfer; originals never modified.
- Weiser/Brown: no audible completion alert, no background attention demands.
- Kleppmann et al., local-first software: portable local copies and explicit export.
- Blevis, sustainable interaction design: reusable existing camera/storage hardware.
- Android SAF and FileProvider documentation: https://developer.android.com/training/data-storage/shared/documents-files and https://developer.android.com/training/secure-file-sharing/share-file

## Next validation gates
1. Build and inspect merged manifest, install on emulator; upgrade over 0.1.1 and confirm notes, shortcuts and old links retained (same signing key).
2. Import JPEG/ARW/MP4/PDF from system picker and mounted USB on a real handset; unplug and open/share/export each copy. Compare exported SHA-256 to original independently.
3. Disconnect during transfer, rotate, background, stop and force-stop. Confirm completed files retained, no partial entries, no duplicate on retry. Test low storage and missing providers.
4. Verify external viewer/share recipient gets only selected file and cannot write originals. Check TalkBack, large text, dark system dialogs, navigation and no audible completion alert.
5. Verify real Wallet passes and issuer fallback without treating saved documents as guaranteed valid tickets.
