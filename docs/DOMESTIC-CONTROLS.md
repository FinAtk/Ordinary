# Domestic controls — existing smart-home platforms

## Implemented
Tools > Home controls, also discoverable in Find using Google Home, lights, speakers or smart home. Opens the official package com.google.android.apps.chromecast.app only. If no launch intent is available, a separately selected action opens the official Play Store HTTPS listing. Optional home-screen shortcut, off by default. No auto-install, network traffic from RELAY, Google credentials, device discovery, cached device states or command execution. The app's presence does not imply that a home is connected. The native Google Home app remains responsible for account and device management.

## Direct integration plan (not implemented)
Google's official Home APIs for Android offer Structure, Device and Permissions APIs with OAuth consent. Test access requires Android SDK integration, registered OAuth project/client, signing certificate fingerprint, consent configuration and a permitted test account. The SDK download requires developer sign-in; check current SDK prerequisites, terms, eligible device traits and hubs. Production distribution can require registration, approval and certification. Start with official sample app, then a separate optional adapter to avoid coupling the existing Java launcher to Google Play services or other established smart-home providers. Do not collect credentials in RELAY. Direct control is not guaranteed for every Nest, Chromecast or cloud-linked device. Media casting has separate APIs and is not assumed to follow from Home APIs access.

Proposed interaction: Home controls shows user-pinned devices/rooms only. No compulsory dashboard, camera feeds, suggestions or background refresh. Read actual provider states; label stale, unknown and unavailable distinctly; pending commands never display success until confirmed. Explicit control of lights/plugs only at first, no automatic security or heating changes, no lock or garage commands initially. On provider failure retain official app handoff, never silently retry a control operation. Multiple providers may later include optional Home Assistant or SmartThings integration, with consent, separate credentials and no cloud requirement for unrelated functions. Google Home may rely on Google cloud services, depending on the device; it is not equivalent to local-first infrastructure.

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

## Scope decision — 3 December 2026

Ordinary integrates existing smart-home systems; building or depending on a separate household server project is out of scope. Retain the current Google Home handoff. First expand optional provider launch choices for installed official apps. Next investigate direct controls using supported APIs, with Google Home as the first target, Home Assistant as a local-first alternative, and SmartThings as another established ecosystem. Alexa and vendor apps remain optional handoffs until supported control routes are established. Matter is an interoperability standard used through supported controllers, not a guarantee of direct device access. Apple Home compatibility may be possible for individually shared Matter accessories, not wholesale Apple Home control.

Google Home APIs require a compatible device/account, SDK, explicit consent and applicable developer registration; compatible hub requirements vary. Home Assistant requires an existing instance, with supported companion app/deep links and separately evaluated authenticated APIs. SmartThings requires supported authentication, developer setup and applicable access terms. No assumption of universal device compatibility or free API access. Do not add mandatory network/account dependencies to Ordinary core.

References: https://developers.home.google.com/apis/android/overview ; https://developers.home.google.com/apis/android/sdk ; https://companion.home-assistant.io/docs/integrations/url-handler/ ; https://developer.smartthings.com/docs/getting-started/authorization-and-permissions ; https://developer.smartthings.com/docs/home-api/get-started-with-home-api .

Direct provider APIs remain planned. No credentials or device commands added in this scope update.

## Multi-provider handoff increment

Seven official package targets, preferred provider selection, installed-app availability checks, explicit store handoffs, custom installed app assignment and provider search aliases. Google Home remains default. Only the preferred unavailable provider and installed providers are displayed; no silent routing or automatic app installation. Availability means a launch intent exists, not a connection or authenticated account. No new permissions, network access or SDKs. Runtime validation pending. Package identifiers checked against Play listings (including separate DIRIGERA and TRÅDFRI apps). Existing provider launch and recovery tests remain required.
