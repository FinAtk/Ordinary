# Third-party components — evidence and release attribution

13 December 2026 · Review register, not a distribution NOTICE, complete SBOM or licence election. The integrated source baseline `22fe6b5e4962a765ca76c8e592f40321e656aa20` declares AndroidX Core 1.15.0. The exact resolved coordinates below come from the **historical** `d724410` audit; they are not asserted to be a freshly resolved graph for the current revision or a release APK.

## Runtime graph — historical selected coordinates

Source: [inventory](reviews/0.8.7-notice-inventory.md), [APK membership follow-up](reviews/0.8.7-notice-membership-followup.md), [retained licence texts](reviews/notice-upstream/README.md). Each coordinate in a grouped row remains individually subject to archive verification.

| Family / upstream | Selected coordinates (group:artifact:version) | Evidence boundary |
|---|---|---|
| [AndroidX](https://github.com/androidx/androidx) | `androidx.core:core:1.15.0`; `androidx.annotation:annotation:1.8.1`; `androidx.annotation:annotation-jvm:1.8.1`; `androidx.annotation:annotation-experimental:1.4.1` | Root upstream licence retained; exact archives/notices pending. |
| AndroidX | `androidx.collection:collection:1.4.2`; `androidx.collection:collection-jvm:1.4.2`; `androidx.concurrent:concurrent-futures:1.1.0`; `androidx.interpolator:interpolator:1.0.0` | Same boundary; variant aliases are not proof of duplicate bundled code. |
| AndroidX | `androidx.lifecycle:lifecycle-runtime:2.6.2`; `androidx.lifecycle:lifecycle-common:2.6.2`; `androidx.arch.core:core-common:2.2.0`; `androidx.arch.core:core-runtime:2.2.0` | Same boundary. |
| AndroidX | `androidx.profileinstaller:profileinstaller:1.3.0`; `androidx.startup:startup-runtime:1.1.1`; `androidx.tracing:tracing:1.2.0`; `androidx.versionedparcelable:versionedparcelable:1.1.1` | Same boundary. |
| [Kotlin](https://github.com/JetBrains/kotlin) | `org.jetbrains.kotlin:kotlin-stdlib:1.8.22`; `org.jetbrains.kotlin:kotlin-stdlib-common:1.8.22` | Tagged source licence retained; compiler NOTICE is not automatically a stdlib notice. |
| [JetBrains annotations](https://github.com/JetBrains/java-annotations) | `org.jetbrains:annotations:13.0` | Newly located [archived exact-version POM](https://android.googlesource.com/platform/prebuilts/tools/+/b7fcb9f48f5bc62f89295f00f8e5e2ed4c675c15/common/m2/repository/org/jetbrains/annotations/13.0/annotations-13.0.pom) identifies Apache 2.0; exact distributed JAR and notices still pending. |
| [Kotlin coroutines](https://github.com/Kotlin/kotlinx.coroutines) | `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.6.4`; `org.jetbrains.kotlinx:kotlinx-coroutines-core:1.6.4`; `org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.6.4`; `org.jetbrains.kotlinx:kotlinx-coroutines-bom:1.6.4` | Tagged source licence retained; BOM is metadata, not runtime code. Exact archives pending. |
| [Guava](https://github.com/google/guava) | `com.google.guava:listenablefuture:1.0` | Exact published metadata indicates Apache 2.0; related v27 source text is not exact artifact proof. |

The historical graph contains 24 coordinates including one BOM. Debug class-family evidence exists; release membership has not been verified. Do not conflate selected coordinates, build-plugin dependencies and actual packaged classes/resources.

## Platform and development tools

| Project | Role / known revision |
|---|---|
| [Android Open Source Project](https://source.android.com/docs/setup/about), [Android SDK](https://developer.android.com/) | Platform APIs and compile/target SDK 35; API 29 minimum, API 26 experimental. Not a redistributed Android OS. |
| [AndroidX Core](https://developer.android.com/jetpack/androidx/releases/core) | Direct dependency; version above. |
| [OpenJDK](https://openjdk.org/) / Java | JDK 17 source/build/test environment. Exact JDK vendor depends on environment; no bundled JDK claimed. |
| [Gradle](https://gradle.org/), [Android Gradle Plugin](https://developer.android.com/build/releases/gradle-plugin) | Gradle 8.9, AGP 8.7.3 build tooling. |
| [GitHub Actions](https://docs.github.com/en/actions), [ReactiveCircus Android Emulator Runner](https://github.com/ReactiveCircus/android-emulator-runner) | CI and emulator orchestration; workflow refs such as v2 identify requested versions, not immutable resolved commit hashes. |
| [Python](https://www.python.org/), [NumPy](https://numpy.org/citing-numpy/) | Test/tool scripting and acoustic synthesis; exact NumPy generation version not established. Not declared application runtime libraries. |

Optional Google, Apple, WhatsApp, banking and domestic platforms remain external service providers. Naming or linking does not imply affiliation, bundled code, working protocol integration or permission to use their branding.

## Distribution gate (open)

1. Resolve the exact release classpath and variants at the approved release SHA. Obtain exact POM/module/AAR/JAR archives from authorised sources; record SHA-256, licences, copyright and all embedded notices. Do not substitute related upstream versions.
2. Build and inspect the actual release APK; map classes and resources to the resolved artifacts. Preserve evidence of exclusions, metadata-only constraints and generated classes. Record hashes and signing identity without private signing material.
3. Review copied/adapted source and assets separately, including AI-assisted snippets, fonts, icons, sounds and photographs. Identify additional notice obligations and compatibility questions.
4. Prepare the final NOTICE and licence bundle, decide readable distribution placement, and seek explicit maintainer approval. Do not elect or change the project licence as a side effect of this audit.
5. Keep outstanding items explicit; a passing build is not licence clearance. Use the original [NOTICE](../NOTICE.md) until a separately reviewed replacement is approved.
