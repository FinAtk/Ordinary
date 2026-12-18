# Roadmap

Current ordering, 18 December 2026. Ordinary is still pre-alpha. This is an ordering proposal, not authorisation to begin or merge held work. The [feature register](PROJECT-REGISTER.md) is the single current feature-status inventory; [STATUS](../STATUS.md) records integrated revision and evidence.

| Order | Outcome | Exit evidence |
|---|---|---|
| 1 — Protect existing work | Verified export destinations, bounded file imports, explicit partial failure and non-destructive recovery; retain existing reminder/outbox safeguards. Resolve held-lane decisions separately. | JVM and Android boundary tests, interrupted and repeated attempts, actual SAF provider/grant tests; no lost saved data or alert obligations. |
| 2 — Reduce the interaction cost | Review #34 directory/conservation candidate; preserve native navigation and accessible text; remove duplicate queries and redundant confirmations where evidence supports it. | Characterisation parity on API 29/35, real Back/Home, keyboard/IME, one-handed use, denied permissions, measured memory and latency. |
| 3 — Controlled everyday trial | Stable signed spare-device build, installation and reversible Home selection; local capture, People, organiser, utility handoffs, native reminder health. | Physical supported OEM with synthetic data; seven-day trial, no critical dependence; recovery rehearsed. |
| 4 — Optional interoperability | Official app handoffs first; provider-neutral sync/export, domestic controls and native device-wide content filtering as independently removable options. | Per-provider, per-device permission and security evidence; no compulsory account or unreliable essential workflow. |
| 5 — 0.9 and later | Proposed everyday readiness, then 1.0 only after essential phone, messaging, payment, travel and recovery workflows are proven independently. | Device/carrier matrix, supported security posture, upgrade/restore and physical validation; explicit release approval. |

Security, accessibility, local ownership and reversibility are acceptance conditions at every step. Features that require protected APIs or undermine these conditions remain unavailable rather than simulated. No legacy API expansion, signing change, new CI rerun, Stage 5.3 work or public release is implied.

## Historical milestone sketch

The original milestone roadmap is preserved below as design history, not current feature or support claims.

- **0.8.6 — consolidated foundations:** verified SDK build, compatibility audit and basic installation/navigation/launcher recovery on API 26, 29 and 35 AOSP emulators. API 29 remains default minimum; physical-device testing and feature acceptance are still pending.
- **0.8.7 — organisation:** feature-specific tests for capture, local records and reminder permission states; reviewed universal capture to notes, calendar, reminders, checklist, shopping and deliveries; safe calendar create/edit/delete with explicit ownership; unified Today and recovery. Defer new permissions until the preceding acceptance tests pass.
- **0.8.8 — communication and interoperability:** protocol-aware correspondence, shared lists and sync; no silent routing changes. iMessage and FaceTime feasibility research continues in parallel.
- **0.8.9 — everyday, domestic and sensory integration:** native utility gaps, shared design system, accessibility, navigation and performance; optional integration with existing smart-home platforms (Google Home first; Home Assistant and SmartThings next), considered sound and haptics, native attention controls.
- **0.9 — hardware validation:** real calls, emergency-service compatibility (never test by calling emergency numbers), messaging, payments, battery, accessibility, recovery and daily operation.
- **1.0 — reliable daily use:** only after essential workflows are verified on supported devices.

Feature requests should explain the everyday need and what can be removed or simplified. No claims of carrier, banking or protocol compatibility without evidence.
