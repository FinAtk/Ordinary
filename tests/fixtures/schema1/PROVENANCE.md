# Step 3.1 historical fixture provenance
4 December 2026. Genuine exports, synthetic inputs only. No production source modification.

## Historical selection and comparison
- 530194f6dca9f67bdf8528de22c2c385a2faec60 original import; initial [run 47029560123](https://github.com/FinAtk/Ordinary/actions/runs/47029560123) failed SDK setup before compilation. Exact original build in run 47336766942 failed at HomeActivity lines 221/258 because Settings.ACTION_NOTIFICATION_SETTINGS is not defined in the public SDK35. Immediate successor 75a819b677930a800ecfcd199b9c2302317a7b03 modified CI only and failed the same compilation in [47029888768](https://github.com/FinAtk/Ordinary/actions/runs/47029888768).
- 6c790cf82f38c900dde7d37154fd30309712a761 is the first verified buildable source, [47030334876](https://github.com/FinAtk/Ordinary/actions/runs/47030334876). No intervening application changes beyond HomeActivity settings/role correction; original-to-selected comparison includes two commits. OrganiserStore identical Git blob 4801e8fc792e14242c923716aba70f7f902d2177. Original never verified buildable against its declared public SDK; no claim about other toolchains.
- Accepted aa3d4314e0dcc0a3689a5e0b2bb7c130983a7aaf OrganiserStore Git blob 40a6f0d3f204bdc24f45f9fd5be5cc5dd4d5f04e differs through c0ae4014a99bb5a9e2e207e661b95f569577f1d9: bounded reading, duplicate property and exact key-count rejection, digest framing, snapshot verification. Same seven record fields, record ordering, identity and kind validation, 2000-record and 2 MiB caps, atomic replacement, quote and exportJson; new integrity overhead changes near-cap usable content and damaged-store semantics. OrganiserPlan blob 8cff471e48f3aca6d0d4306af87bc5daa14605d9 identical across all three. HomeActivity exportOrganiser/writeOrganiser methods identical (SAF create-document, UTF-8 output). Not equivalent for all corrupt or near-cap storage states.
- JVM original OrganiserStore source SHA-256 ec199a3391c7cd3ae2c804d3b6242810128181172820a08a4fcc18c36bb262f8; baseline 5874d0c1253d982fb3c85b8201fd85ed916651ddb5bb3d995e5cd8de3ae7e70d. OrganiserPlan SHA-256 6e1b2dae8efa0a5c9a122c00b4e11cac7e479cbf928fcaaa98511522a0d1aa4b. Exact source compiled in JVM, labelled "same code, isolated harness", not APK evidence.

## Verified artifact contents
[Run 47339615344](https://github.com/FinAtk/Ordinary/actions/runs/47339615344), codec/test revision 8570e827a79ee9f526e2a99cadc3339d884027e0. Historical source above unchanged; separate instrumentation and APK share disposable CI signing identity. Temurin JDK 17.0.21.1+2, Gradle 8.9, AGP 8.7.3, SDK platform/build-tools 35. Export method: instrumentation invokes the original OrganiserStore.exportJson on synthetic stores in target cache; not UI/SAF. Fixtures: empty (0), typical (3), edge (9 all kinds, deleted record absent), lone-surrogate (1 intentionally rejected by strict codec).

| Fixture | Bytes | SHA-256, identical API29/API35/original JVM/baseline JVM |
|---|---:|---|
| empty.json | 26 | deac17c2870ce4eaf420f47db50d5861e0228885b012a2b681c93ee9798d3d82 |
| typical.json | 463 | 09f7bcb09607114d8992371d3ab225a4c9ba44664573543254e292ad31b4a264 |
| edge.json | 102267 | 56be5d98a7fd88476e089ed095ac51cd7edf5584df829ec01d89e9ce479d8db8 |
| lone-surrogate.json | 168 | de00f1f3d1a522e157df6a3c005d358e1117d98417cc1a790120a012e641917c |

| API | Artifact | Historical APK SHA-256 | Probe APK SHA-256 |
|---|---|---|---|
| 29 | [15843331785](https://github.com/FinAtk/Ordinary/actions/runs/47339615344/artifacts/15843331785) | 3f6457565e60b3dfe4703cacf757082a708756ca35cef9de073695a4061dd6dd | 201e10067382dca6bd83c07e01403945f211ac0d73643478fcd6e136b392cc77 |
| 35 | [15844257205](https://github.com/FinAtk/Ordinary/actions/runs/47339615344/artifacts/15844257205) | 9c30f360a952ebf420e0c5354a67d876997ebf363fb81a1430a83ef58dbba945 | 278b0c7f1c7ee6904067029a64e2e4e4471e4edf85bc7487dfc7b84dc9bbf603 |

- API29 fingerprint Android/sdk_phone_x86_64/generic_x86_64:10/QSR1.210820.001/7663313:userdebug/test-keys; archive SHA-256 c19221d7f7dd92575acc7529cc3c4cc0523cca5445ac8f66b00c84c364b6cb9d.
- API35 fingerprint Android/sdk_phone64_x86_64/emu64x:15/AE3A.240806.019/12368160:userdebug/test-keys; archive SHA-256 918dd751a7e6c77fac1f773c092f10385ee32fde8cc0a3e6ce663d50a670b51e.
- Downloaded both archives and independently recalculated SHA-256 of each actual JSON file, compared against each manifest and original/baseline JVM hash log; additionally directly compared Android file bytes, parsed schema/counts/kinds and verified escaped lone surrogate and deletion exclusion. All comparisons passed.
- Instrumentation PASS and result code -1 on both. Platform UUID.fromString accepted the 37-unit input on API29 (normalised to ...0010), rejected on API35; codec rejected with IDENTIFIER_TOO_LONG on both. This confirms the platform divergence and necessity of the explicit ceiling.
- Run overall failed after successful fixture collection because reactivecircus splits multi-line script into individual shell invocations (expecting done); harness defect, not codec or fixture failure. bd6d369 makes the comparison a single shell invocation; [run 47340167045](https://github.com/FinAtk/Ordinary/actions/runs/47340167045) is the final matrix, not claimed here as passed. Earlier db55002 run 47339278961 passed both historical builds and JVM comparisons but failed before emulator at assumed debug.keystore path; 8570e82 fixed signing. No timeout or assertion changes.
- CI artifacts expire on 4 March 2027; downloads should be retained. No historical APK/fixture bytes are fabricated or hand-authored. The original and current baseline JVM outputs are separate cross-checks, not historical APK evidence. No physical device or Android heap validation.

## Final matrix — terminal success
[Run 47340167045](https://github.com/FinAtk/Ordinary/actions/runs/47340167045), exact revision bd6d36950f6aa6f0b7d743a4dbdc3d0888e690e5: JVM job 145065648033 PASS (including -Xmx64m, reported heap-pool peaks 37,172,736 bytes, 1.362s); API29 145065648113 PASS; API35 145065648149 PASS. Both Android jobs include all four direct cmp assertions and identifier instrumentation. General SDK build [47340166927](https://github.com/FinAtk/Ordinary/actions/runs/47340166927) PASS. Downloaded both final archives; independently checked archive SHA-256, fixture manifests, JVM hash logs, all four cmp PASS records, and exact fixture-byte equality with previous verified archives. Fixture SHA-256 table above unchanged.

| API | Final artifact | Historical APK SHA-256 | Probe APK SHA-256 |
|---|---|---|---|
| 29 | [15844133401](https://github.com/FinAtk/Ordinary/actions/runs/47340167045/artifacts/15844133401) | 3e555320f91ee5b813fdf83d53121d3031f66280a196b63907a4dd44d0b81ecb | 5b1454a588cf7557b46b0d6c76805d1aadcdc76a55fe23583b57fe99e3cc8c03 |
| 35 | [15842952925](https://github.com/FinAtk/Ordinary/actions/runs/47340167045/artifacts/15842952925) | 623b68373f9f8c990bfc2f0e76b5dcf995f4ae9336f1959cbd75333ea3c86c20 | 91250a8728514eda1ab1c1ccd670ed9d9fbdc7254c5de51af9fc721c96b3ff94 |

Final archive SHA-256: API29 89c061b69ab648549f62543bfd010d7811ef60290870e794fc5a735c0e53df4b; API35 e50c4f38fa0300150786025c789bfd3438e4bff99e9fe27e42bacd486e4b5fad. Both retained until 4 March 2027 in Actions; fixture bytes also delivered as downloads. Evidence supports the owner's conditional Step 3.1 acceptance gate. No merge or Step 3.2/3.3 implementation authorised. No real-device, SAF UI or Android heap validation claim.

## Permanent repository retention — 5 December 2026
The four JSON files in this directory are byte-identical to the final API29 and API35 archives. Their Git blob hashes were calculated from the downloaded bytes and matched against the newly created and read-back repository blobs. The transfer used lossless reconstruction of the exact UTF-8 contents including escapes and final newline; the original historical APK exports, not the reconstruction procedure, establish provenance. See SHA256SUMS. Keep these files immutable; future changes require a separately identified fixture.

Signing: the workflow generates a disposable RSA key per historical job in RUNNER_TEMP, with public test credentials, a two-day certificate and no private key uploaded or committed. The historical APK and probe share only that job's key and the certificate digests are compared. It is test-only, not an authorised release or stable upgrade identity, and must never sign a distributed/release APK. Its ephemeral private key is not retained; the public test certificate fingerprints are evidence only. No release signing material is involved.
