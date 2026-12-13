# Ordinary — architecture and ownership boundaries

Source snapshot: integrated development commit `22fe6b5e4962a765ca76c8e592f40321e656aa20` (13 December 2026). This is a navigational summary, not a replacement for the source, [status register](../STATUS.md) or acceptance evidence. Unmerged PRs and offline candidates are excluded from this snapshot.

## Boundaries

| Layer | Source / responsibility | Boundary |
|---|---|---|
| Android | Stock framework, native intents, system providers | Owns calls, emergency functions, system security, protected settings and external app execution. Ordinary is an application, not a replacement firmware. |
| Presentation | `app/src/main/java/org/relay/home/HomeActivity.java`, `RelayDesign`, `RelayUi`, `HomeLayout`, `NavigationRoute` | Native Views and navigation. HomeActivity remains a substantial integration point; modular extraction is not complete. |
| People and correspondence | `MessageStore`, `PhoneDirectory`, `DevicePeople`, `MessageIndicator`, `MessageObserver` | Local identities, drafts and composer handoff history; not protocol-level message sync or delivery receipts. |
| Organiser and time | `OrganiserStore`, `OrganiserPlan`, `ReminderPlan`, `ReminderAlerts`, `ReminderReceiver`, `DeviceAgenda` | Local records and Android-managed alarm/notification mechanisms; actual device reliability still requires validation. |
| Files and migration | `ImportStore`, `ImportSession`, `ExportSession`, `OrganiserBackup`, `BoundedInput` | Explicit local import/export; current organiser export does not cover all records and settings. |
| Independent logic | `codec/`, `policy/`, `contract/` | Separately tested backup, merge and restore policy/contract code. Directory presence alone does not establish application runtime inclusion. |
| Utilities and integration | `CalculatorEngine`, `ClockScreen`, `DomesticLinks`, `EssentialLinks`, `MailCapture` | Keep optional services independent; use native handoffs where sufficient. |
| Evidence | `tests/`, `.github/workflows/`, `docs/milestones/`, `docs/reviews/` | JVM, build and emulator evidence is revision-specific and distinct from physical or sustained trials. |

## Data and failure rules

Local storage is authoritative for Ordinary-owned records. Native and external applications own their own records and credentials. Do not imply that a handoff sends a message, that an opened payment app completes a transaction, or that a scheduled alarm was delivered. Prefer bounded reads, validated writes, explicit user-selected destinations and retention of prior data on refusal. A failed read is not an empty store. A proposed complete recovery workflow is not yet an accepted feature.

No mandatory account, server or subscription is part of the architectural intent. External apps may have independent network, account or subscription requirements. Compatibility is not security support. See [compatibility](compatibility.md), [messaging](MESSAGING.md), [domestic controls](DOMESTIC-CONTROLS.md), and [design principles](../PHILOSOPHY.md).

## Change discipline

Use narrowly scoped modules when a real responsibility or ownership boundary justifies them; avoid speculative frameworks. Compare resource and task outcomes against the current implementation. Preserve established safety assertions and obtain explicit approval for new permissions, external services, production changes and release claims. Keep optional integration separate from core operation. Record provenance for added source, assets and dependencies in [PROVENANCE.md](PROVENANCE.md).
