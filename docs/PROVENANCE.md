# Source and asset provenance register

13 December 2026 · Baseline `22fe6b5e4962a765ca76c8e592f40321e656aa20` · Review evidence, not a legal clearance.

## Evidence categories

| Category | Meaning | Required evidence |
|---|---|---|
| Original project work | Project-specific code, text or assets represented as independently developed | Commit history, author/contribution records and known inputs; disclose AI assistance. |
| Incorporated external source | Copied, adapted or vendored source/assets | Exact upstream path, revision, author/copyright, licence, modifications and required notices. |
| Linked/bundled dependency | Third-party code resolved or included in a distribution | Exact coordinates, archive hashes, notices and package membership. |
| Platform or tool | SDK, language/runtime, build/test or generation tooling | Version and role; distinguish redistributed tool bundles from ordinary use. |
| Design influence or reference | Research or product studied for ideas | Citation, observed version/date if known, relevant decision; no implication of copied source or permission. |
| Unresolved | Insufficient evidence for a stronger claim | Record missing facts and review before reuse/distribution. |

## Current register

| Area | Evidence and current conclusion | Open work |
|---|---|---|
| Ordinary / RELAY Java and resources | Existing [NOTICE](../NOTICE.md) describes independent AI-assisted development; Git history records development. No third-party launcher implementation identified by the prior review. | File-level source and snippet review; do not infer full originality from absence of a known match. |
| Android API usage | Stock Android APIs, intents, document/provider access and native Views; see [AOSP](https://source.android.com/docs/setup/about). | Source-derived snippets, if any, need exact attribution; API use is not vendoring AOSP. |
| AndroidX and transitive libraries | `app/build.gradle` declares `androidx.core:core:1.15.0`; historical inventory has 24 coordinates. | Exact archive, notice and release membership review; see [THIRD-PARTY.md](THIRD-PARTY.md). |
| Six audio prototypes | [`assets/acoustic/synth.py`](../assets/acoustic/synth.py) implements deterministic synthetic damped resonators and PCM output; [asset README](../assets/acoustic/README.txt) describes no recorded samples. | Regenerate, compare to packaged WAV bytes, record Python/NumPy versions and hashes; independent originality review not complete. |
| Haptics | `assets/acoustic/haptics.json` records proposed timing/amplitude patterns; generation code is included. | Record implementation status, hardware behaviour and any incorporated external patterns. |
| Icon, grain, typography, screenshots | Native styling and drawable resources are present; no complete asset-level clearance asserted. | Record icon/vector origin, generator/source, font provenance and licences, image/photography rights; no third-party screenshots redistributed by this package. |
| Backup fixtures | [Schema 1 fixture provenance](../tests/fixtures/schema1/PROVENANCE.md) and checksums preserve historical evidence. | Keep synthetic fixture origin, generator and hashes with each change. |
| Interface precedents and research | [Acknowledgements](../ACKNOWLEDGEMENTS.md) and [research](DESIGN-RESEARCH.md). | Record original screenshot/project/version and comparison date; Grace identification provisional. |
| AI assistance | Research, drafts, code, review and testing supported by AI; human maintainer controls decisions. | Record reviewed inputs, actual verification, material external snippets and unresolved origins. AI output is not evidence of rights or independent validation. |

## Record template for future additions

Before incorporating an external item, record: repository-relative path; purpose; provenance category; exact source URL/revision or archive SHA-256; author/copyright; applicable licence and notices; changes made; redistribution location; reviewer and date; outstanding checks. If origin or rights cannot be established, keep it out of a release until resolved. For original work, record known inputs and generation method where useful, without inventing authors or dates. Preserve required notices even when code is adapted.

This register does not change the proposed project licence, grant permissions, certify ownership or replace NOTICE. See [third-party release checks](THIRD-PARTY.md).
