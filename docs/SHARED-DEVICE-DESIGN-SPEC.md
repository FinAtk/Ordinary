# Ordinary × ALPHA OS — shared device design specification
Review draft · 8 December 2026 · One page · No implementation authority

**Intent.** Calm, durable, purposeful devices. Ordinary is everyday coordination and handoff; ALPHA OS is a photography interface on the Sony a6000, retaining camera functions and a stock recovery path. Share semantic roles, not necessarily identical colours, layouts or code. Preserve each device's security, physical controls, native capabilities and limits.

| Palette role | Ordinary reference (existing source) | ALPHA OS direction (proposed unless separately verified) |
|---|---|---|
| Background / surface | #191B19 / #242724 | Deep neutral charcoal / elevated neutral surface; test LCD/viewfinder visibility |
| Primary / secondary | #E8E8DF / #A3A79D | Warm neutral reading hierarchy; exposure text remains legible in bright and dark scenes |
| Control / focus | #B7C3AC sage | Neutral or warm focus indicator distinct from capture/warning; dial selection visibly persistent |
| Attention | #D2AE79 amber | #D99B26 amber, previously selected accent; reserve for meaningful shooting/attention state, not ambient decoration |
| Divider / outline | #373C35 | Low-contrast structural boundaries; do not encode essential state with line/colour alone |
Use opaque sRGB token roles where supported; validate contrast (4.5:1 ordinary text, 3:1 large text and meaningful non-text controls as applicable), exposure/EVF legibility and grayscale. Ordinary touch minimum 48 dp, preferred rows 52 dp; camera hardware wheel/button targets and LCD targets assessed on device, not Android dp assumptions. No aesthetic overrides of OS security indicators.

**Feedback vocabulary.** Routine navigation: silent, immediate visual focus/selection; confirmation: concise result plus optional gentle pulse where supported; attention: subdued amber and readable cause/action; error/blocked: explicit text, preserve draft/record, offer retry or native fallback; in-progress: only factual state, no fabricated percentage; safety-critical: native system owns emergency, call and alarm semantics. No colour-only cue, compulsory sound, habitual badge/feed or decorative screen wake. Camera shutter/capture feedback distinguishes command submitted, media index advanced, saved/playable image verified and AF evidence; never treat a sharper image alone as half-press AF proof. Respect system reduced motion, physical control mapping and camera latency.

**SYSTEM section.** Proposed stable destination for device status, permissions/access, storage/export, software/version, diagnostics, accessibility/feedback, connectivity where relevant, and recovery/exit to native interface. Ordinary delegates payments, calls, emergency dialler and protected settings to Android; ALPHA OS delegates stock camera operations not validated by its app and preserves physical recovery. No privilege simulation, destructive defaults, hidden cloud dependencies or forced ecosystem coupling. Report actual state versus unknown/unavailable.

**Evidence tiers.** E0 design hypothesis/literature; E1 source and deterministic JVM checks; E2 actual pinned emulator/synthetic device tests with run/log provenance; E3 physical device observation (include model, firmware, action, outcome and reproducible evidence); E4 sustained real-world trial/independent validation. Not a universal certification ladder: a camera log alone is not E3 confirmation of saved image, AF or user observation; an emulator alarm is not proof of physical delivery. Record SHA/build, test conditions, pass/fail/not run, limitations and approval boundary. Ordinary reminders currently have a HIGH known gap; retain native alarms. No cross-project release or implementation implied.
