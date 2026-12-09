# RELAY — evidence-led design register
Revision 0.1.1 | 2 December 2026

Purpose: a calm, second-hand Android companion for communication, coordination, transactions and connectivity, not entertainment. Dedicated devices retain their specialist functions. This is a targeted literature and standards review, not a systematic review. Evidence from other contexts motivates hypotheses; it does not establish effects for RELAY. The register distinguishes published research (R), conceptual/design precedent (P), engineering guidance (G), and RELAY-specific design decisions (D).

## Research-to-design traceability
| ID | Subsystem | Reference and evidence type | RELAY application | Status |
|---|---|---|---|---|
| R01 | Whole ecosystem | Hollan, Hutchins & Kirsh (2000), Distributed cognition, ACM TOCHI [R/conceptual] | Keep the camera, audio player, tablet and computer independent; reliable handoffs through files, sharing and tethering. | Architecture; native shortcuts available; direct camera transfer pending |
| R02 | Attention | Weiser & Brown (1996), The Coming Age of Calm Technology [P] | Information remains peripheral until needed; avoid home feed, ambient animation and unnecessary screen wake. | Minimal home in source; notification implementation pending |
| R03 | Checking habits | Oulasvirta et al. (2012), Habits make smartphone use more pervasive [R] | Stable home ordering; no rotating suggestions, inbox counters on home or infinite content. | Home source; long-term field test pending |
| R04 | Interruption | Fitz et al. (2019), Batching smartphone notifications can improve well-being [R, field experiment n=237]; Adamczyk & Bailey (2004), If not now, when? [R] | Silent routine email/parcel updates; optional digest; defer routine alerts at task boundaries where technically possible; never delay urgent calls or alarms. | Historical 2 Dec status; current source inventory below |
| R05 | Autonomy | Ryan & Deci (2000), Self-determination theory [R/theory]; 2023 PNAS one sec study [R] | Optional, reversible friction for user-selected distracting apps; no streaks or moralising; never block core tasks. | Policy only; stock home restoration implemented |
| R06 | Navigation and feedback | Norman (2013), Design of Everyday Things [P/research synthesis]; Nielsen (1994), usability heuristics [P]; Shneiderman (1982), Direct manipulation [R/conceptual] | Visible labels, explicit Back with parent, stable ordering, local error guidance, no unnecessary pop-ups. | Parent stack, status messages, search empty state and context retention added in source |
| R07 | Typography | Legge & Bigelow (2011), Does print size matter for reading? [R/review] | Adjustable type with system font scaling, non-clipping clock, high contrast. | Source changes; test on hardware with large font |
| R08 | Accessibility | Wobbrock et al. (2011), Ability-based design [R]; Android accessibility and WCAG 2.2 [G] | At least 48 dp targets, labelled buttons, semantic headings, TalkBack and keyboard access, no colour-only state. | Source semantics/minimum sizes; assistive testing pending |
| R09 | Sound | McFarlane et al. (2020), Auditory Countermeasures for Sleep Inertia [R, small experimental study]; systematic review 2020 [R] | Melodic alarm candidates; shorter ordinary notification signals; match perceived urgency to event; no routine completion sound. | Prior sound study exists; new family and validation pending; sleep findings not general notification evidence |
| R10 | Haptics | Brown, Brewster & Purchase (2005), Effectiveness of Tactons [R] | Limited rhythmic vocabulary, multimodal alternatives; tune for inexpensive motors. | Prior proposed patterns; physical testing pending |
| R11 | Ownership and resilience | Kleppmann et al. (2019), Local-first software [P/research agenda]; Android offline-first guidance [G] | Local notes, offline tickets and camera copies; export without proprietary service; explicit queued/sent/failed states; no silent protocol fallback. | Scratchpad and tracking locally saved; actual copies, outbox and export formats pending |
| R12 | Privacy and security | Saltzer & Schroeder (1975), Protection of information [R/principles]; OWASP MASVS [G] | Least privilege; no unnecessary network access; separate bank/Wallet; secure credential storage and threat model before messaging adapters. | Historical source status superseded by 9 Dec inventory below; no security certification |
| R13 | Longevity | Blevis (2007), Sustainable interaction design [R/conceptual]; Rams principles [P] | Reuse supported devices, native framework, avoid unnecessary dependencies, export data, maintainable modules. | Native source; hardware lifecycle and performance validation pending |
| R14 | Everyday objects | Sellen & Harper (2002), The Myth of the Paperless Office [R/field research]; Hassenzahl (2010), Experience Design [P/research synthesis] | Complement physical notebooks, readers and other specialist tools; assess quality of life and ease of tasks, not engagement. | Scope and planned evaluation |

## Product and implementation precedents
- Light Phone (https://www.thelightphone.com/lightii): task-specific toolbox; do not adopt hardware limitations or require cloud provisioning.
- Olauncher (https://github.com/tanujnotes/Olauncher): text-first Android launcher; use stable direct access and native app escape hatch, not necessarily its exact code or layout.
- Wisephone (https://wisephone.com/): essential service categories; avoid mandatory paid restrictions.
- Apple Messages / Beeper (https://www.beeper.com/): people-first correspondence and cross-network adapters; never imply every protocol is interoperable or equally secure.
- OpenBubbles (https://openbubbles.app/): experimental iMessage dependency, not official Apple support. Unmodified iPhone relay support remains unresolved; no Apple credentials collected in RELAY core.
- Google Maps URLs (https://developers.google.com/maps/documentation/urls/get-started): explicit destination and transport; delegate map rendering and navigation.
- Google Wallet (https://support.google.com/wallet/): secure payments and issuer-supported tickets. No bank card numbers stored by RELAY; PDFs/static tickets separate; issuer-specific dynamic codes may require an external app.
- Android Storage Access Framework (https://developer.android.com/training/data-storage/shared/documents-files): user-selected file access; v0.1.1 bookmarks URIs only, not import copies. Future camera imports must preserve originals and handle removed media, insufficient storage and interrupted transfers.
- Android notification channels (https://developer.android.com/develop/ui/views/notifications/channels): granular user settings; channel ownership and permission limitations apply. No promise of cross-app control.
- Android tether settings and native system services: do not simulate connection status or claim privileged control. Use actual Android settings; verify each OEM.
- Android app performance guidance (https://developer.android.com/topic/performance): measure startup, PSS and frame times, no idle polling.

## Subsystem requirements beyond the current build
Messaging: one person directory with distinct thread identities; visible service and delivery state; drafts and retry; explicit route changes; group membership and attachments preserved; no plaintext logs; independent adapters, security and ToS/account risk review, end-to-end claims verified per route. SMS/MMS first; WhatsApp linked-device feasibility separate; no RCS/iMessage guarantee. Never downgrade silently. No media feed; only contextual file viewing.
Mail: existing client first, quiet by default; plain text where feasible, remote tracking images off, attachment preview/export, ticket/tracking extraction with confirmation; no credential storage in launcher. OAuth and IMAP/SMTP integration require provider-specific review.
Files: original byte-for-byte copies, SHA-256 verification, collision-safe names, progress and cancel, enough space check, no deletion of camera originals, user initiated imports, metadata preservation. Support standard Android document access before camera-specific PTP/Wi-Fi. Offline copies separate from bookmarks.
Passes/banking: native secure apps; no simulated credentials or payment success. Offline document retrieval, distinguish static from issuer-controlled dynamic passes; never claim a barcode is valid without issuer validation.
Notes/calendar/deliveries: local export and import, editable plain text, clear reminder state, time zones, last updated timestamps, explicit offline status, no fabricated tracking estimates, optional mail extraction with confirmation. No promotional content.
Connectivity: direct settings shortcut, clear actual state only if observable, explain unavailable network, no simulated toggles. Tethering depends on OEM/carrier; monitor only when user needs it. Native emergency calls/alerts remain unchanged.
Motion: native feedback now; future transitions 180–240 ms as a hypothesis, follow Android animator settings, no gratuitous motion; test reduced motion. No sounds for routine touches by default. Do not wake screen for routine updates.
Hardware: security support, local VoLTE/emergency compatibility, NFC/Play certification, GPS, battery health, USB OTG; cost is not the only gate. Use stock Android and do not compromise primary Apple devices. Core launcher no runtime network or background service, separate adapters need resource budgets.

## Bibliography / primary records
1. Weiser, M. & Brown, J.S. (1996). The Coming Age of Calm Technology. https://calmtech.com/papers/coming-age-calm-technology
2. Hollan, J., Hutchins, E. & Kirsh, D. (2000). Distributed cognition: toward a new foundation for human-computer interaction research. https://doi.org/10.1145/353485.353487
3. Oulasvirta, A., Rattenbury, T., Ma, L. & Raita, E. (2012). Habits make smartphone use more pervasive. https://doi.org/10.1007/s00779-011-0412-2
4. Fitz, N. et al. (2019). Batching smartphone notifications can improve well-being. https://doi.org/10.1016/j.chb.2019.07.016
5. Adamczyk, P.D. & Bailey, B.P. (2004). If not now, when? https://doi.org/10.1145/985692.985727
6. Directing smartphone use through the self-nudge app one sec (2023). https://doi.org/10.1073/pnas.2213114120
7. Ryan, R.M. & Deci, E.L. (2000). Self-determination theory and the facilitation of intrinsic motivation, social development, and well-being. https://pubmed.ncbi.nlm.nih.gov/11392867/
8. Norman, D. (2013). The Design of Everyday Things, revised edition. https://jnd.org/books/the-design-of-everyday-things-revised-and-expanded-edition/
9. Nielsen, J. (1994; updated web resource). Ten usability heuristics. https://www.nngroup.com/articles/ten-usability-heuristics/
10. Shneiderman, B. (1982). The future of interactive systems and the emergence of direct manipulation. https://doi.org/10.1080/01449298208914450
11. Legge, G.E. & Bigelow, C.A. (2011). Does print size matter for reading? https://pubmed.ncbi.nlm.nih.gov/21828237/
12. Wobbrock, J.O. et al. (2011). Ability-based design. https://www.eecs.harvard.edu/~kgajos/papers/2011/wobbrock11abd.shtml
13. McFarlane, S.J. et al. (2020). Auditory Countermeasures for Sleep Inertia. https://doi.org/10.3390/clockssleep2020017 ; systematic review https://pmc.ncbi.nlm.nih.gov/articles/PMC7711682/
14. Brown, L.M., Brewster, S.A. & Purchase, H.C. (2005). A first investigation into the effectiveness of Tactons. https://eprints.gla.ac.uk/3209/
15. Kleppmann, M. et al. (2019). Local-first software. https://doi.org/10.1145/3359591.3359737
16. Saltzer, J.H. & Schroeder, M.D. (1975). The protection of information in computer systems. https://www.cs.virginia.edu/~evans/cs551/saltzer/
17. Blevis, E. (2007). Sustainable interaction design: invention & disposal, renewal & reuse. https://doi.org/10.1145/1240624.1240705
18. Sellen, A.J. & Harper, R.H.R. (2002). The Myth of the Paperless Office. https://mitpress.mit.edu/9780262692830/the-myth-of-the-paperless-office/
19. Hassenzahl, M. (2010). Experience Design: Technology for All the Right Reasons. https://link.springer.com/book/10.1007/978-3-031-02191-6
20. Rams, D. Ten principles for good design. https://www.vitsoe.com/gb/about/good-design
21. W3C WCAG 2.2. https://www.w3.org/TR/WCAG22/
22. Android accessibility. https://developer.android.com/guide/topics/ui/accessibility/apps
23. Android offline-first architecture. https://developer.android.com/topic/architecture/data-layer/offline-first
24. OWASP MASVS. https://mas.owasp.org/MASVS/

## Ordinary — decisions and evidence update, 8 December 2026
RELAY was renamed Ordinary; historical research register above retained for provenance, not a current implementation inventory. Current verified development base d724410, protected app/src tree bfc5d64edc4509b5f81aaa395df040bb8724e479. Proposed and unmerged features are not current app capabilities.

| Decision | Rationale and related register IDs | Evidence / open boundary |
|---|---|---|
| Purposeful dedicated devices, stable direct Home and native escape | R01–R06, R13–R14; sufficiency and agency rather than maximising engagement | Step 2 emulator baseline, native Home/dialler handoff verified; actual calls, carrier/emergency availability, seven-day physical dogfood not verified |
| Warm restrained material system | R06–R08; semantic contrast and coherent control cues, not decoration | RelayDesign and RelayUi source: charcoal, warm off-white, sage interaction, amber attention, 52 dp rows, stationary optional grain; contrast JVM check, new selected 48 dp/large-font runtime checks pending; TalkBack and physical motor accessibility open |
| Feedback tied to action significance | R02, R04, R09–R10; routine silence, optional brief signals, no unsolicited animation | No causal wellbeing or alarm-sleep benefit established for Ordinary; test physical acoustic/haptic cues and accessibility |
| Local ownership and explicit correspondence handoff | R11–R13; preserve drafts and exact identity; distinguish composer opened from message sent | Local organiser and schema-1 export/import, draft and handoff evidence; complete backup/restore not implemented; #9/#10 pure Java unmerged, exact ID/additive/no overwrite, local alert proposals only. Export-only remains proposal |
| Reliability before convenience | R11–R12; native safety pathways independent, existing eligible alerts must not be lost/delayed | Step 2 accepted with HIGH known reminder reliability gap. Source/JVM counterexample verified, Android reproduction pending after cancelled diagnostic. Do not rely on Ordinary reminders for important events; independent native alarms/calendar throughout trials. Owner approved separate test-first fix; no production changes in docs |
| No implicit cloud/transfer or provider writes | R11–R13; user chooses export destination; EXTRACT-1 approved only manifest/XML scope with same-key, current export/reimport and OEM evidence | Current allowBackup false is not universal OEM guarantee. No new extraction rules yet. No complete restore/journal or provider-write authority |
| SYSTEM as transparent functional boundary | R06, R11–R13; local device status, native delegated controls, permissions and recovery, no simulated privilege | Proposed shared naming/information architecture, not implemented. Preserve native Android security/emergency and camera stock escape paths |
| Evidence and maintenance | R07–R08, R12–R13; evidence ladder, physical-device fidelity, pinned revisions, bounded tests, release attribution | New quality checks: two clean signed debug builds, selected UI bounds/labels and large-font smoke; pending. Performance emulator-only and vulnerability scan informational queued; release membership/NOTICE incomplete |
 
The literature is supporting context, not proof of product effects. Published findings, precedents, proposed decisions, code inspection, actual CI output and physical observation are distinct. Refer to [shared device design spec](SHARED-DEVICE-DESIGN-SPEC.md), [dogfood checklist](reviews/0.8.7-spare-phone-dogfood-week.md), STATUS.md and the current PRs for exact revision/status. No ALPHA OS repository edits or camera behavior claims from this Ordinary review.

## Everyday readiness review — 9 December 2026
The next product milestone proposal is [Ordinary 0.9 — Everyday readiness](milestones/0.9-everyday-readiness-proposal.md): task-based navigation, People-first interaction, evidence-bounded attention, earlier spare-phone trials and dependency-ordered acceptance. E2 #13 at 96e30e1 passed the three original red and four exactly-once cases on API29/35 plus required Step 2 rows; not merged or physical validation. #11 required summaries cancelled; existing organiser-import reserved batch gap RESTORE-OUTBOX-01 remains open. Public Apple/OpenBubbles/BlueBubbles documentation reviewed 9 Dec shows no established safe existing-number route for the owner's current constraints; retain explicit native/invitation handoffs. No changes to production, permissions, account settings or roadmap authority. See proposal for primary-source links and evaluation boundaries.

## Current source inventory and principle review — 9 December 2026
At 044015f1c47e9890c5f5daf86821aaab2849cabb (app/src fa16e1f6e11e1bc746a84034542ba09a5fbb41ef), the source manifest declares ACCESS_NETWORK_STATE, VIBRATE, READ_CALENDAR, READ_CONTACTS, POST_NOTIFICATIONS, RECEIVE_BOOT_COMPLETED and SCHEDULE_EXACT_ALARM. MessageObserver is a permission-protected notification listener service; its generic active-notification signal is not unread, sender-specific access, delivery or suppression. No INTERNET declaration in this source manifest is not a claim about external apps or merged manifest/runtime permissions. Grants, OEM behaviour, physical evidence and security certification remain distinct. The early research register is historical, not evidence of current absence. See [direction and scope review](reviews/0.8.7-principles-review.md): favour necessary tasks and native handoffs, explicit user ownership and recovery, readable failures, no compulsory cloud or engagement mechanisms. Minimal Home is a hypothesis requiring task and accessibility validation; no application design changes in this lane.
