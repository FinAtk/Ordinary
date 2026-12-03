# RELAY shared design system — 0.8.3

The experience is soft, warm, calm and minimal. Retain stock Android security and native system navigation. This release centralises the palette and dimensions in RelayDesign and reusable native View styling in RelayUi. Existing native screens using HomeActivity's common row, field and text helpers inherit these changes. This is not a cross-application skin.

- Background #191B19, surface #242724, primary #E8E8DF, secondary #A3A79D, control #B7C3AC, attention #D2AE79, divider #373C35.
- 24 dp margins, 52 dp minimum row and field height, 12 dp corners, text 30/20/17/13 sp for heading/row/body/caption. Android text scaling retained. No routine sound. Accessible labels remain visible while typing. Focus uses a sage outline.
- No new network, account or sensitive permissions. Native dialogs, pickers and protected external apps retain their own interfaces. Custom fields, keyboard focus, large text, system bars and TalkBack require physical testing.

## Future application integration order
1. Verify cumulative APK on stock Android before adopting additional engines. Inspect package lifecycle and native navigation.
2. Native organiser and people flows: calendar/provider, recurrence, shared lists, contact sync; preserve drafts and source provenance.
3. Native phone interface only after Telecom role, emergency routing and incoming call testing. Keep Google Messages for RCS.
4. Audit Thunderbird, Breezy Weather, Tasks.org and Aegis upstream builds/licences and security maintenance before any fork. Keep official applications until replacements meet equivalent reliability. Never handle financial credentials or re-sign proprietary apps.
5. Add incoming share target and scoped imports; do not silently overwrite capture drafts.
6. Google Home and other established smart-home platforms as optional providers (see DOMESTIC-CONTROLS.md). No smart-home dependency for core operation.

## 0.8.6-dev — material character

A small, cached, deterministic grain tile varies the charcoal background by at most 3 sRGB channel levels. It stays stationary, opaque and non-interactive. Settings > Surface texture switches to a plain background. No animated noise, new dependencies, network or image assets. Shared page headings use a medium weight, slightly tighter tracking and a short sage datum rule; Home's existing spacing is preserved, and its clock uses tabular numerals. Calculator keys use very shallow tonal gradients, fine outlines and a sage equals key with dark text. Amber remains reserved for meaningful attention states. Contrast checks cover every grain level and key surface. Native external applications are unchanged. CI and physical appearance/accessibility/performance validation remain required; this is not a claim that those tests have passed.
