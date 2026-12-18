# Ordinary — feature register

18 December 2026. The purpose of the project is quiet, durable personal infrastructure: enough capability to live without reaching for a second device, without turning the phone into a source of demand. This register distinguishes source, experiments, handoffs and plans. It replaces scattered current-feature claims, not their historical evidence or maintainer decisions. [Status](../STATUS.md) pins the integrated revision; [review](reviews/2026-12-18-whole-project-review.md) explains the prioritisation.

**Evidence key**

- **Integrated:** implementation in the pinned development source, not necessarily feature-specific runtime or physical validation.
- **Handoff:** an explicit route to stock Android or an installed service; capability and data remain external.
- **Candidate:** draft PR or separate source-level experiment; not integrated, not a testable promise of the current APK.
- **Proposed:** need or architecture under consideration, not implemented.
- **Restricted:** cannot establish the requested behaviour using the current permissions, official interfaces or security constraints; offer an honest alternative.

An individual feature may have more than one tier. Passing the build/install workflows is not blanket validation of all rows. No row claims production or physical-device acceptance.

## Home, interaction and accessibility

| Capability | State and boundary | Next decision / validation |
|---|---|---|
| Home, configurable practical shortcuts and complete launchable-app directory | Integrated; Android Home role optional; local Find covers supported records and apps, not device-wide private data. | Keep all installed launchable apps reachable; verify Home/recovery, accessibility and app absence. |
| People-first Home, calm typography, monochrome hierarchy, quiet indicators | Integrated basic presentation; revised layout, compact directory, stable filtering and conservation candidate [#34](https://github.com/FinAtk/Ordinary/pull/34). | Remove redundant chrome, not important state. Retain labels and touch targets; test large text, contrast, TalkBack and adaptive layout. |
| Physical keyboard, one-handed operation, stylus/IME, gesture and Back continuity | Candidate #34 physical input and viewport refinements; full task Back/navigation extraction held (Stage 5.3). | Keyboard/focus order, IME navigation, rotation, native back, long lists, dynamic insets; no whole-app gesture interception. |
| Shortcuts, tiles, small widgets and direct capture | Proposed/candidates: local direct note/task, static shortcuts, home-scoped commands, non-personal widget/tile. | No personal content on lock screen; unlock and native host restrictions; no periodic wakeups; do not add timed reminders through unvalidated routes. |
| Lock screen, always-on time, active timers, hardware corner continuity | Proposed; native OS authority. Adaptive-refresh/AOD and actual device metrics vary. | Prefer standard insets, hardware display geometry and native controls; no overlay, forced always-on screen or permanent service. |
| Third-party interface cohesion/redraw | Restricted for protected app screens; Ordinary owns its own visual system only. | Use stable handoffs, documented public platform styling and coherent entry/exit; no accessibility scraping, overlay imitation, repackaging, or hiding payment/security UI. |
| Sound, haptics and attentional design | Integrated explicit previews; pure AttentionPolicy groundwork; real delivery remains native. | Keep DND and ringer settings authoritative, avoid reminder escalation or excluding essential contacts; test with deaf/low-vision users and reduced motion. |
| Tablets, foldables, external display, desk/stationary mode | Proposed device-specific validation and adaptations. | Responsive flow and window metrics; no claim of generic external display/TV/Wear/Auto support. |

## Communication and availability

| Capability | State and boundary | Next decision / validation |
|---|---|---|
| Phone calls, voicemail, emergency, carrier VoLTE/Wi-Fi calling | Handoff to stock phone and carrier; no replacement dialler or carrier integration. | Verify ordinary non-emergency incoming/outgoing calls, voicemail, locked device and Wi-Fi/cellular switching on real supported stock hardware; never test emergency by calling. |
| Local People and correspondence | Integrated per-person/route drafts, call/composer handoff, read-only device phone directory with optional Contacts access; directory projection foundation merged #32, UI snapshot candidate #34. | Deduplicate local reads and preserve drafts; contact identity, account/source labels, native edits and denying permission. |
| Selective availability, close contacts, scheduled review | Integrated local configuration and optional generic active-message dot; pure attention policy; preview, not native per-contact routing or reliable unread status. | Native DND/priority configurations with user choice; ensure critical communication cannot silently disappear. No unattended dismissal, monitoring or delivery claim. |
| SMS/MMS and RCS | Handoff; no SMS role, message database or direct RCS integration. | Native provider app, explicit routing and per-carrier device checks; default-SMS implementation would be separately scoped. |
| WhatsApp text, groups, calls and video; email/Gmail | Handoff/official app or composer; local drafts are not sent messages. | Test official account/linked-device use and attachment/share handoffs. No account impersonation or unapproved service bridges. |
| iMessage (number continuity), FaceTime audio/video | Integrated FaceTime invitation validation and browser handoff (provider-dependent); iMessage restricted/unverified. No Apple protocol implementation, native FaceTime calls or existing-number registration demonstrated. | Official Apple-compatible paths, explicit account and number status, separate device evidence; no fabricated device identity, bypassed entitlements or unsafe primary-account tests. |
| Universal encrypted inbox, sync, exclusive routing, secure recovery | Proposed or isolated security candidates (protected correspondence, encrypted store, keystore policy, routing and replacement recovery); none established as an integrated universal client. | Threat model, genuine authenticated protocol/provider consent, key loss and migration behaviour, crash/replay tests; do not store provider passwords or silently fall back to insecure routes. |
| Contacts migration from Apple/Google | Integrated read-only Android contacts access; source account sync/import remains with native Contacts/provider. | Document export/import or official account sync, duplicates and read-only failure; no compulsory Google or Apple account. |

## Organisation, capture and ownership

| Capability | State and boundary | Next decision / validation |
|---|---|---|
| Notes, checklists, shopping lists, local search and text capture | Integrated; local, user-reviewed share/capture. Direct-access/capture-text refinements are candidates. | One deliberate capture action, undo or clear outcome, no clipboard monitoring, no silent creation or data loss. |
| Local events, repeat reminders, agenda and Today | Integrated organiser and reminder scheduling/ledger; optional read-only Android provider agenda and native calendar composer. | Reminder permission/health view, exact/inexact status, DST/clock and reboot tests, no critical reliance. |
| Native calendar writes and full shared lists | Handoff/Proposed. Provider owns account events; no direct calendar writes or shared organiser sync in integrated source. | Explicit provider/calendar choice, ownership, conflict and deletion semantics; no hidden cloud datastore. |
| Work roster to Google Calendar, optional Apple calendar and equivalent providers | Existing configurable work-roster app handoff; proposed provider-neutral export; not a live roster sync. | Prefer explicit standard calendar file/import when appropriate; verify provider acceptance and duplicate prevention, no employer login scraping. |
| Parcel tracking | Integrated local parcel organiser and carrier/browser handoffs; no automatic tracking feed claimed. | User-confirmed carrier, offline record, explicit open/refresh if supported; no mailbox harvesting by default. |
| File import, local file access and export | Integrated user-selected copies, hash checks and progress; export-destination draft #33; bounded import policy wiring a separate candidate. | Protect provider grants and source integrity before write, bounded bytes/count/reserve during transfer, cancellation and partial outcomes. |
| Organiser backup, restore and replace-device recovery | Integrated explicit partial organiser backup; automatic backup exclusions #17; reserved reminder obligations addressed #18; new timed entries refused #21. | Never represent as full backup; keep originals; historical parser/planner checks do not prove integration. Verify additive re-import, non-timed recovery, OEM exclusions, and safe timed recovery before enabling. |
| Local clipboard, privacy, photo selection and physical reference | Proposed/candidates: explicit local paste, scoped photo picker/import after bounded transfer, user-provided reference text. | Native picker/IME; no background clipboard, all-files access, media library index, direct QR/NFC reader or scanner permission until separately needed. |

## Everyday utilities and protected services

| Capability | State and boundary | Next decision / validation |
|---|---|---|
| Clock, calculator, stopwatch, timers/alarms | Integrated local clock/calculator/stopwatch, native timer/alarm handoff. | Keep native alarms authoritative; test process loss, no unnecessary polling, accessibility and hour/date formats. |
| Camera, video, gallery and QR | Handoff via public camera/gallery/scanner equivalents where available. Direct scanner/physical reference and photo-selection improvements are candidates or proposals, not integrated QR/NFC readers. | Device availability, scoped URI grants, safe share, provider failure; native camera preferred. |
| Transport, navigation, rides, maps and public transit | Handoff through installed services; available choices depend on provider/device. | Offline destination record and native app selection; no duplicated map, transport or fare backend. |
| Payments, banking, tickets, memberships, digital identity and 2FA | Handoff/restricted to supported stock-certified services. | Do not collect credentials, OTP seeds, payment data or forge passes; test official apps on actual eligible hardware. No guarantee of Wallet, bank, ID or provider entitlement. |
| Weather, network status, hotspot and system settings | Integrated passive/local connection state and native service handoffs; more settings panels candidate. Weather remains external unless a reviewed local/optional adapter is added. | Accurate unavailable/permission status, stock connectivity controls; no always-on weather polling or silent network configuration. |
| Emergency information and Find My/device location | Native settings and official provider options; no Apple network implementation or guaranteed cross-platform location. | Use Android's supported lost-device and emergency settings; no silent surveillance or indefinite location service. |
| Audio, podcasts, audiobooks, voice notes and reader | Optional proposed local tools/native handoffs. | Enable only the tools needed; explicit playback/recording and storage limits; no autoplay, feeds or engagement score. |
| Google Home, Home Assistant/HABITAT, SmartThings, Alexa, Hue, IKEA and Apple-compatible domestic systems | Optional supported domestic app links integrated; actual direct control, offline interoperability and household automation are provider-dependent/proposed. | Keep native service authority and LAN/local-first alternatives; no cloud or smart-home dependency for core phone functions. |

## Device-wide content filtering and reading

| Capability | State and boundary | Next decision / validation |
|---|---|---|
| System-wide DNS filtering via Android Private DNS | Separate content-access candidate: explicit native settings handoff, passive status and user-selected resolver. **Not in integrated APK.** | First test system setting, encrypted DNS, fallback/recovery, captive portals, mobile/Wi-Fi and provider metadata/privacy. No compulsory resolver or hard-coded subscription. |
| Native local ad/tracker filtering across Android apps | Separate native-filter foundation: bounded domain-rule parser/matcher and atomic rule slots in host tests. No running filter, VPN service, supplied live blocklist or Android runtime validation. | Independently optional native DNS/VPN path; rule provenance/licence, verified replacement and last-known-good rollback, no log of visited domains by default. |
| Unobstructed reading and paywall requests | Separate content-access design: explicit browser/readable-page handoff and title search for freely accessible or legitimately authorised copies. No universal paywall bypass. | Prefer publisher-provided reader, libraries/subscriptions and open-access sources; never imply missing paid content can be recovered or protected access defeated. |
| Detection and filtering coverage | Restricted: no guaranteed invisibility, no guarantee of all app/video ads, same-origin content, hard-coded DNS, encrypted application traffic or anti-block measures. | Native system/VPN indicators and user control remain visible. Measure false positives, latency, battery, traffic privacy, failure/recovery and coexistence with existing VPNs. Browser extensions are optional, not the primary scope. |

A local VPN must be a separate, explicitly enabled capability, not part of Home's essential path. Android allows one active VPN per user/profile and requires user consent; switching can disconnect another VPN. Respect the existing VPN and lockdown policy. Do not deploy TLS interception, install trust roots, impersonate protected endpoints, silently change system DNS or evade access controls. Treat the [Android VPN contract](https://developer.android.com/develop/connectivity/vpn) as a constraint. Always provide an obvious native stop/restore action and test network recovery before activating real filtering.

## Not a product objective

No first-party social feeds, short-form video feed, recommendations, shopping feed, mobile games, streaks, analytics/attention scoring, compulsory subscription or compulsory online account. Users retain direct, deliberate access to installed apps, including ones not aligned with the default profile. Ordinary should not become a parental-control enforcement or surveillance layer.

## Stewardship

Update this register when an actual commit, acceptance or explicit change of scope occurs. Keep source citations and exact evidence in [STATUS](../STATUS.md); preserve dated decisions. No row is promoted from candidate or handoff merely because its concept or interface exists. Prefer removing a dependency or duplicate workflow to adding another service; evaluate proposed functions by [public feature policy](public-feature-policy.md).
