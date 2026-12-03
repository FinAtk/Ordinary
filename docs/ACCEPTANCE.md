# Acceptance gates — proposed, not passed
Use with VALIDATION.md. Record version, device, OS, task, outcome, observations. Start with emulator, then low-cost physical hardware. No screen-time reduction claim until field testing. Targets below are project choices, not experimental results.

| Gate | Test | Acceptance target |
|---|---|---|
| A01 | Open a primary tool from Home | 1 tap to open each listed tool; no intentional delay |
| A02 | Tools > Settings > Choose Mail > Back | Each Back returns to parent; no involuntary jump to Home; system Home resets hierarchy |
| A03 | Enter destination and mode, rotate, open Maps and return | Destination/mode survive activity recreation; external handler receives values |
| A04 | Search for missing app | Clear empty state, no surprise launching, keyboard accessible |
| A05 | Write note/tracking, rotate, restart | Contents preserved; explicitly test abrupt process death; no unsupported sync claims |
| A06 | Test TalkBack, Switch Access, 200% system text, landscape, small display | No clipped essential actions, coherent focus, controls described, scroll available, no gesture-only access |
| A07 | Check foreground/background colours | Normal text contrast >=4.5:1; important non-text control boundaries >=3:1; colour not sole state signal |
| A08 | Missing handler, removed storage, cancelled chooser | Remain in context, persistent explanation, no data deletion; retry path |
| A09 | Core app idle, launch, scroll | APK <3 MB, PSS <40 MB, median cold start <500 ms (provisional hardware targets); record five runs and frame timings; no periodic background work |
| A10 | All messaging adapters (future) | Bidirectional text/media/group tests, duplicate handling, offline queue/retry, no protocol change without consent, no false delivery claims |
| A11 | Notification and sound study (future) | Compare against stock sounds; randomise presentation; measure detection, recognition, urgency, startle, annoyance; test quiet room, street noise and pocket; goal >=90% recognition after familiarisation, refine rather than claim proven |
| A12 | Notification load (future) | One alert per event, silent backlog, no interruption while reading same conversation, configurable cooldown; verify alarms and emergency alerts remain functional |
| A13 | Camera import (future) | SHA-256 matches source, no source modifications, resume or safe rollback on unplug/storage full, preserve EXIF; share generated copy only with consent |
| A14 | Wallet/passes | Native wallet opens, valid passes accessible offline where issuer allows; no simulated payment; dynamic tickets use issuer flow |
| A15 | Connectivity | Hotspot reachable, verify real tether with iPad/laptop, reconnect, timeout OEM behaviour; no fake indicators |
| A16 | Mail/deliveries (future) | No automatic remote tracking images by default; ticket/parcel extraction reviewed; visible freshness and offline states |
| A17 | Security | Manifest permission audit, secrets not in logs or backups, threat model and OWASP MASVS review per adapter; no Apple account security downgrade as default |
| A18 | Daily life evaluation (future) | Baseline week on usual phone, then 1–2 weeks with RELAY, record task success, missed important events, perceived interruption, unnecessary checks, device handoffs and battery; local manual diary optional; no engagement optimisation |

Treat any failure of communication reliability, payment access, emergency calling, security or accessibility as a release blocker. Do not interpret passing source checks as runtime validation. Test accessibility with people whose needs differ; avoid generalising results from one designer.

## 0.4 correspondence gates
See CHANGES-0.4.0.md for the eight-axis on-device validation. Local store checks do not imply network or Android runtime validation. No message may be labelled sent merely because a native composer opened. No fallback across protocols without a user decision.
