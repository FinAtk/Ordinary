# Domestic controls — Google Home and HABITAT

## Implemented
Tools > Home controls, also discoverable in Find using Google Home, lights, speakers or smart home. Opens the official package com.google.android.apps.chromecast.app only. If no launch intent is available, a separately selected action opens the official Play Store HTTPS listing. Optional home-screen shortcut, off by default. No auto-install, network traffic from RELAY, Google credentials, device discovery, cached device states or command execution. The app's presence does not imply that a home is connected. The native Google Home app remains responsible for account and device management.

## Direct integration plan (not implemented)
Google's official Home APIs for Android offer Structure, Device and Permissions APIs with OAuth consent. Test access requires Android SDK integration, registered OAuth project/client, signing certificate fingerprint, consent configuration and a permitted test account. The SDK download requires developer sign-in; check current SDK prerequisites, terms, eligible device traits and hubs. Production distribution can require registration, approval and certification. Start with official sample app, then a separate optional adapter to avoid coupling the existing Java launcher to Google Play services or a future self-hosted provider. Do not collect credentials in RELAY. Direct control is not guaranteed for every Nest, Chromecast or cloud-linked device. Media casting has separate APIs and is not assumed to follow from Home APIs access.

Proposed interaction: Home controls shows user-pinned devices/rooms only. No compulsory dashboard, camera feeds, suggestions or background refresh. Read actual provider states; label stale, unknown and unavailable distinctly; pending commands never display success until confirmed. Explicit control of lights/plugs only at first, no automatic security or heating changes, no lock or garage commands initially. On provider failure retain official app handoff, never silently retry a control operation. Multiple providers may later include optional local HABITAT/Home Assistant integration, with consent, separate credentials and no cloud requirement for unrelated functions. Google Home may rely on Google cloud services, depending on the device; it is not equivalent to local-first infrastructure.

Validation gates: SDK/sample build, OAuth on target phone, revocation, read-only structure and device list, real device support and state changes, command acknowledgement and failure/timeout, offline fallback, no duplicate commands, accessibility, and no impact on launcher operation or battery. Validate with actual household hardware before advertising direct control.

References:
- https://developers.home.google.com/apis/android/get-started
- https://developers.home.google.com/apis/android/sdk
- https://developers.home.google.com/apis/android/oauth
- https://developers.home.google.com/apis/android/permissions
- https://developers.home.google.com/apis/android/device
- https://developers.home.google.com/apis/android/test
- https://play.google.com/store/apps/details?id=com.google.android.apps.chromecast.app
- https://developers.google.com/cast/docs/get-started
