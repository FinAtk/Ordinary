# Upstream licence-text collection — draft, 8 December 2026

Source-text collection only, not an approved distribution NOTICE. Preserve exact fetched UTF-8 text without substitutions. Git blob IDs are recorded below; verify copied blobs on the docs branch. Source refs are retrieval selectors; content identity is the recorded blob SHA. No project LICENSE/NOTICE change or election. See [selected baseline graph](../0.8.7-notice-inventory.md) for 24 coordinates. Actual binary archive membership, exact packaged notices, third-party embedded terms and release attribution remain to be established.

| Retained file | Upstream source | Upstream blob SHA | Evidence boundary |
|---|---|---|---|
| [kotlin-1.8.22-LICENSE.txt](kotlin-1.8.22-LICENSE.txt) | [JetBrains/kotlin v1.8.22 license/LICENSE.txt](https://github.com/JetBrains/kotlin/blob/v1.8.22/license/LICENSE.txt) | `d645695673349e3947e8e5ae42332d0ac3164cd7` | version-tagged source; stdlib archive mapping pending |
| [kotlin-1.8.22-compiler-NOTICE.txt](kotlin-1.8.22-compiler-NOTICE.txt) | [JetBrains/kotlin v1.8.22 license/NOTICE.txt](https://github.com/JetBrains/kotlin/blob/v1.8.22/license/NOTICE.txt) | `dad8493892a75c045237ca8edf0da21023242ce9` | compiler distribution notice, not automatically applicable to stdlib |
| [coroutines-1.6.4-LICENSE.txt](coroutines-1.6.4-LICENSE.txt) | [Kotlin/kotlinx.coroutines 1.6.4 LICENSE.txt](https://github.com/Kotlin/kotlinx.coroutines/blob/1.6.4/LICENSE.txt) | `9c308d958bf91eafe83f66106ca692ff414a4965` | version-tagged source; archive notices pending |
| [guava-v27.0-COPYING.txt](guava-v27.0-COPYING.txt) | [google/guava v27.0 COPYING](https://github.com/google/guava/blob/v27.0/COPYING) | `d645695673349e3947e8e5ae42332d0ac3164cd7` | related source release only, not listenablefuture 1.0 archive |
| [androidx-source-LICENSE.txt](androidx-source-LICENSE.txt) | [androidx/androidx androidx-main LICENSE.txt](https://github.com/androidx/androidx/blob/androidx-main/LICENSE.txt) | `e454a52586f29b8ce8a6799163eac1f875e9ac01` | current upstream source root, not exact 16 selected coordinates |

## Gaps by selected family
- AndroidX (16 selected coordinates): collected upstream root text, not per-version archive licence/NOTICE. Acquire each exact Google Maven POM/AAR/JAR/module; Google Maven Core AAR direct retrieval not available in this review. Map variants and verify component-specific notices.
- Kotlin stdlib/common 1.8.22: tagged source licence retained. Tagged NOTICE explicitly concerns Kotlin Compiler distribution; retain for review, do not blindly attach to runtime. Determine actual stdlib/common embedded terms and copyrights.
- Coroutines android/core/core-jvm and BOM 1.6.4: tagged licence retained. Source root NOTICE.txt returned 404; not proof notices absent from archives. BOM metadata is not runtime code. [Published core metadata](https://central.sonatype.com/artifact/org.jetbrains.kotlinx/kotlinx-coroutines-core/1.6.4) identifies Apache 2.0.
- Guava listenablefuture 1.0: [published metadata](https://central.sonatype.com/artifact/com.google.guava/listenablefuture/1.0) identifies Apache 2.0 and parent 26.0-android; retained Guava v27.0 COPYING is related reference only, not exact artifact proof. Obtain exact archive and source notice before closure.
- JetBrains annotations 13.0: attempted source ref 13.0 LICENSE.txt not found; exact Central metadata page retrieval unavailable. Do not substitute modern annotations licence without version evidence. Exact POM/JAR and licence/NOTICE outstanding.

## Close-out procedure
Collect each resolved artifact from its authorised upstream distribution in a future approved evidence-only run; SHA-256 the archive and POM/module metadata, extract all licence/NOTICE/copyright entries without alteration, record exact variant/version and map packaged DEX/resources against release artifact. Check terms and attribution placement, review third-party/asset rights, then seek owner approval for final NOTICE and distribution bundle. No claim these five documents alone satisfy all 24 components. No CI dispatched or build changes for collection.
