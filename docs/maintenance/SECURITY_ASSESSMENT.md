# Security assessment: Dependabot alerts on build tooling

Status: assessment only, December 2026. **Nothing described here as "proposed" has been applied.** No dependency was
changed, no alert was dismissed or closed, and no security fix was merged. All 63 alerts below are still open and
stay open until they are remediated and re-verified.

Scope: the 63 open Dependabot alerts GitHub raised after the Gradle dependency graph was first submitted
(`dependency-submission.yml`, section 4a of `DEPENDENCY_POLICY.md`). Related plans: `ANDROID_SDK_MIGRATION_PLAN.md`
(the SDK 36 / AGP 8.13.x migration) and `DEPENDENCY_POLICY.md`.

## 1. Summary

1. **Confirmed:** every alerted package is **build or test tooling**. Each resolves only on the Gradle build-script
   classpath (Android Gradle Plugin, Kotlin Gradle plugin), the KSP processor classpath (Room compiler), or the
   AGP-managed Unified Test Platform (UTP) test-tooling configurations. None resolves in any application
   `*RuntimeClasspath` or `*CompileClasspath`, so no application runtime dependency is affected.
2. **Confirmed:** the **release APK** (unsigned, R8 enabled) contains no classes from, and no native libraries of,
   these packages. **The release AAB has not been built or inspected yet.** It is expected to match the APK
   (same dependency graph and shrinker), but that is an assumption until it is inspected.
3. **Vulnerable package presence is not demonstrated exploitability.** For every critical and high advisory the
   exploitation prerequisites (section 5) depend on a feature or deployment we do not use, or on an attacker position
   (local write access, a Netty server we operate) that the build does not offer. No advisory was demonstrated to be
   exploitable in this repository's build.
4. **Planned AGP 8.13.0 alone is not a security fix.** It resolves 7 of the 63 alerts; all three critical alerts remain.
5. **Recommended remediation** is a narrowly scoped build-tooling constraint PR after the SDK 36 migration (section 7),
   not 63 upgrades and not a global force rule. The Kotlin Gradle plugin alert is handled by the later toolchain
   migration, not by a constraint.

## 2. Methodology

All evidence comes from read-only GitHub Actions diagnostics on throwaway branches (never merged, no secrets, token
`contents: read`): `experiment/alert-diag-current` (current toolchain: AGP 8.6.1, Gradle 8.9) and
`experiment/alert-diag-agp813` (AGP 8.13.0, Gradle 8.13, compileSdk/targetSdk 36, for the SDK 36 plan).

For each branch the workflow ran:

- `./gradlew buildEnvironment`: the resolved build-script classpath (AGP, Kotlin Gradle plugin, KSP plugin).
- `./gradlew :app:dependencies`: every resolved app configuration, including the KSP processor classpath and the
  AGP-created `_internal-unified-test-platform-*` configurations.
- `:app:assembleRelease` (unsigned, `isMinifyEnabled = true`), then `apkanalyzer dex packages --defined-only` over the
  release APK and `unzip -l` for native libraries.

The dependency-tree text was parsed to get, per alerted package, every resolved version, the shortest ancestor path
from a root, and the set of Gradle configurations it appears in. Each alert's `vulnerable_version_range` was then
evaluated against the resolved versions of the current and AGP 8.13.0 builds. Patched versions and newly published
advisories were re-checked against the GitHub advisory pages, the Kotlin release page and Maven Central metadata
(4 December 2026).

## 3. Limitations

- **AAB not inspected.** Only the release APK was built and scanned.
- The release APK was **unsigned**; signing was not exercised. Signing with a disposable key and `apksigner verify`
  is an acceptance criterion for the remediation (section 8).
- The dex scan matched the package prefixes of the alerted libraries in the minified dex. It shows those classes are
  absent; it is not a general SBOM of the APK.
- Instrumented or managed-device tests were **not run**, so UTP, grpc-netty and Netty were only resolved, never
  executed. Whether a given Netty class is loaded during an ordinary `assembleDebug` was not traced.
- Exploitability statements in section 5 come from the published advisory text and from the structure of this
  build, not from running exploits. Where a statement is an inference it is marked **assumption**.
- The advisory re-check was partial: GitHub advisory list pages were not fully paginated, the Bouncy Castle list was
  read on its first page only, and several Netty advisory pages contradict themselves ("Fix status: not fixed" in
  the text while a patched version is listed). Re-verify every selected version again at implementation time.
- The dependency graph snapshot has no Gradle scope metadata, and all alerts show `settings.gradle.kts` as the
  manifest. The resolved-configuration analysis above is what establishes scope.
- Kotlin advisory GHSA-r937-wjx7-w2jp does not state which cache is involved (section 5.3).

## 4. Findings by package

Versions are the resolved ones. "8.13.0" is the AGP 8.13.0 build. "Packaged in release APK": the classes were
searched for in the minified release dex and the native libraries listed; none were found for any row.

| Package | Resolved now | Resolved with AGP 8.13.0 | Dir./trans. | Main ancestor path | Configurations | Scope | Packaged in release APK |
|---|---|---|---|---|---|---|---|
| `io.netty:netty-*` (handler, codec, codec-http, codec-http2, codec-socks, common, buffer, resolver, transport, handler-proxy, native-unix-common) | 4.1.93.Final | 4.1.110.Final (and 4.1.93.Final in the UTP core) | transitive | UTP host plugins (`android-test-plugin-host-retention`, `-emulator-control`, `-result-listener-gradle`) > `grpc-netty` 1.57.0 (1.69.1) > `netty-codec-http2` > ... | build-script classpath, `_internal-unified-test-platform-*` | build and test tooling | no |
| `org.bouncycastle:bcprov-jdk18on`, `bcpkix-jdk18on`, `bcutil-jdk18on` | 1.77 | 1.79 | transitive | AGP `gradle` > `sdk-common` > `bcprov`; `gradle` > `bcpkix` > `bcutil` | build-script classpath | build tooling (signing and key handling) | no |
| `com.google.guava:guava` | 31.1-jre; 32.0.1-jre | 31.1-jre; 32.0.1-jre; 33.3.1-jre | transitive | 31.1: `room-compiler` > `room-compiler-processing`; 32.x/33.x: UTP and AGP | KSP processor classpaths, `_internal-unified-test-platform-*`, build-script | annotation processing and test tooling | no |
| `com.google.protobuf:protobuf-java` | 3.22.3 | 3.24.4 (UTP core); 3.25.5 | transitive | AGP `gradle` and UTP plugins | build-script, `_internal-unified-test-platform-*` | build and test tooling | no |
| `commons-io:commons-io` | 2.13.0 | 2.16.1 | transitive | UTP `emulator-control`, `retention`; AGP | build-script, UTP | build and test tooling | no |
| `org.apache.commons:commons-compress` | 1.21 | 1.21 | transitive | AGP `gradle` > `sdk-common` > `sdklib` | build-script | build tooling | no |
| `org.bitbucket.b_c:jose4j` | 0.9.5 | 0.9.5 | transitive | AGP `gradle` > `bundletool` > `jose4j` | build-script | build tooling | no |
| `org.jdom:jdom2` | 2.0.6 | 2.0.6 | transitive | AGP `gradle` > `jetifier-processor` > `jdom2` | build-script | build tooling | no |
| `org.jetbrains.kotlin:kotlin-gradle-plugin` | 2.0.21 | 2.0.21 | **direct** | `org.jetbrains.kotlin.android` plugin | build-script | build tooling | no |

Application runtime dependencies (androidx, Room runtime, Coil, ML Kit, DataStore, WorkManager, kotlinx) have no alerts.
The release APK does contain native libraries, but only `libtranslate_jni.so` (ML Kit), `libandroidx.graphics.path.so`
and `libdatastore_shared_counter.so`; their 16 KB alignment is a separate acceptance criterion of the SDK 36 plan.

### Corrections to the earlier draft (re-verified 2026-12-04)

- **Netty 4.1.137.Final is not enough.** Advisories published 2 December 2026 raise the 4.1 floor to
  **4.1.139.Final**: GHSA-jp47-57pp-4qpp (CVE-2026-142446, netty-handler, moderate; SNI routing bypass, an incomplete
  fix of GHSA-c4c3-7fpv-j4q5), GHSA-268p-9r42-7qp4 (netty-handler, high), GHSA-x436-m93c-g2q9 (netty-codec-http, high),
  GHSA-5h6f-wp3f-6hmv (netty-codec, high) and GHSA-c7hc-m259-xhcr (netty-codec-socks, moderate), among others. These
  were not yet in the 63 Dependabot alerts, and more alerts are expected once GitHub processes them.
- **Kotlin 2.4.20-Beta1 is the first patched version, not the only one.** The advisory lists `< 2.4.20-Beta1` as
  affected and its text says "before 2.4.20". Stable **2.4.20**, **2.4.21** and **2.5.0** are all available (confirmed on
  Maven Central; Kotlin release page: 2.4.20 on 7 Sep, 2.4.21 on 8 Oct, 2.5.0 on 2 Dec 2026). **Kotlin is not to be upgraded now.**
- **Guava: use the `-jre` flavour** for JVM tooling. GHSA-xxph-c9ww-hj94 names `33.7.2-android` as patched and
  affects up to `33.7.1-jre`, so `33.7.2-jre` meets the current alert. A further low advisory, GHSA-v5x9-67m3-7m56
  (hash flooding, affects up to `33.7.2-jre`), is fixed in **33.8.0-jre**.
- **Bouncy Castle:** `bcprov`, `bcpkix` and `bcutil` must move together. No advisory newer than the 1.85 fix was found
  in the (partial) check; `1.85.2`, `1.86` and `1.87` exist on Maven Central.

## 5. Exploitability of the critical and high alerts

Presence of a vulnerable library is not exploitability. For each class the question is whether its prerequisite exists
in our build.

### 5.1 Environments

| Environment | What matters |
|---|---|
| **APK signing tooling** (AGP + Bouncy Castle) | Runs on the developer's machine for release builds (and on CI for the debug keystore). Inputs are the maintainer's own keystore and certificates. The critical Bouncy Castle advisories need GOST 28147 CTR use (GHSA-574f-3g2m-x479), PKIX name-constraint validation of an attacker-supplied certificate chain (GHSA-9pwp-9qqc-pr26), or FrodoKEM decryption (GHSA-p93r-85wp-75v3). **Assumption:** AGP signing does none of these. The high ASN.1 depth advisory (GHSA-qp49-qgx5-5m26) needs attacker-supplied ASN.1; our signing inputs are our own. |
| **Developer workstation** | Netty, gRPC and protobuf run only when AGP's test tooling talks to an emulator or device (instrumented or managed-device tests). Those flows are local. Network-attacker advisories (HTTP/2 floods, SNI bypass) additionally need an attacker able to reach a Netty server we operate; none is configured by this repository. **Assumption:** UTP listens only on loopback. The Kotlin build-cache advisory is covered in 5.3. |
| **GitHub Actions runner** | Ephemeral, no listening Netty server exposed to the internet, token `contents: read`, no secrets referenced in any workflow. Android CI never runs instrumented tests, so UTP, grpc-netty and Netty are resolved but not exercised (not traced; **assumption**). |
| **Untrusted pull requests** | A PR author can already run arbitrary code in a Gradle build (build scripts, plugins, tests), so a library flaw does not widen what a PR can do; the boundary that matters is the runner sandbox and token. Android CI uses `pull_request` (never `pull_request_target`), a read-only token, `cache-read-only` for every ref except `main`, and no secrets. Dependency submission has no `pull_request` trigger, runs only from `main`, and uses no cache. **Not verified (API not readable here):** the repository's fork-PR approval setting and default workflow permission; see the manual actions in section 9. |

### 5.2 Advisory classes

| Alerts | Prerequisite | Present in this build? | Assessment |
|---|---|---|---|
| Netty SNI routing bypass: #58 critical (GHSA-c4c3-7fpv-j4q5), and GHSA-jp47-57pp-4qpp | A Netty server selecting `SslContext` per SNI (`SniHandler`) where the per-SNI route is the only mTLS gate; attacker TCP access | No server of ours uses Netty or SNI selection. Netty arrives only through grpc-netty in UTP | Present, not exploitable as configured |
| Netty hostname verification (#41, GHSA-c653-97m9-rcg9) and IPv6 subnet filter (#37, GHSA-3qp7-7mw8-wx86) | App code that passes a plain `X509TrustManager` to Netty, or uses `IpSubnetFilter` | Neither is used by our code (**assumption** for UTP internals) | Not exploitable as configured |
| Netty HTTP/2 floods and resets (#2, #18, #26, #54, #36) | A Netty HTTP/2 server (or decompression listener) reachable by the attacker | Only UTP's local gRPC channels, and only during instrumented tests | Not demonstrated; local-only exposure when tests run |
| Netty protocol decoders: SPDY (#45, #46, #47), HTTP smuggling and desync (#25, #33), Lz4/Bzip2/brotli decompression (#32, #52, #35) | The application builds a pipeline with those specific codecs and accepts attacker bytes | UTP uses gRPC (HTTP/2) only; these codecs are on the classpath, not configured | Not exploitable as configured (**assumption**: codecs not instantiated) |
| Netty native SSLEngine crash (#14, GHSA-4g8c-wm8x-jfhw) | The OpenSSL (tcnative) `SSLEngine` | No `netty-tcnative` in any resolved tree | Not exploitable |
| Bouncy Castle: #44, #59 (critical); #60, #61 (high) | See 5.1 (signing tooling) | Signing uses none of the named algorithms (**assumption**) | Present, not demonstrated |
| Guava deserialization (#63, GHSA-xxph-c9ww-hj94) | Java deserialization of an attacker-controlled stream containing CompactHash collections | Build tooling does not deserialize untrusted data with Guava (**assumption**) | Not exploitable as configured |
| protobuf-java unknown-fields recursion (#11, GHSA-735f-pc8j-v9w8) | Parsing an attacker-crafted protobuf message | AGP and UTP parse local build files and emulator replies | Local DoS at most |
| commons-io `XmlStreamReader` (#12, GHSA-78wr-2p64-hpwj) | Parsing attacker-controlled XML with that class | Unverified use; build inputs are our own | Not demonstrated |
| jose4j compressed JWE DoS (#24, GHSA-3677-xxcr-wjqv) | Server-side processing of an attacker JWE | AGP bundletool is offline | Not exploitable as configured |
| jdom2 XXE (#21, GHSA-2363-cqg2-863c) | `SAXBuilder` over attacker XML | `jetifier-processor` is on the AGP classpath, but `android.enableJetifier` is not set, so it does not run | Not exploitable as configured |

### 5.3 Kotlin build-cache advisory (GHSA-r937-wjx7-w2jp, CVE-2026-53914, #55, moderate)

- **What is published:** unsafe deserialization in the Kotlin build cache metadata allows code execution; affected
  `< 2.4.20-Beta1`; CVSS 3.1 6.7 (`AV:L/AC:H/PR:H/UI:N/S:C`). The advisory does **not** say which cache is involved or
  what the attacker needs beyond "local, high privileges, high complexity". Any prerequisite below is therefore our
  reading, not the advisory's.
- **This repository:** `org.gradle.caching=true` is set, so Gradle's local build cache is on. There is no remote build
  cache (`settings.gradle.kts` has no `buildCache` block). On CI, `setup-gradle` caches the Gradle user home.
- **Trust boundaries:**
  - *Local cache* (`~/.gradle/caches/build-cache-1`): writable by the same OS user; planting an entry already needs
    that user's privileges (the advisory's `AV:L/PR:H`).
  - *Remote cache:* none exists, so there is no network trust boundary.
  - *Actions cache:* PR and Dependabot builds are read-only (`cache-read-only` is true off `main`), and a cache
    created on a PR ref is not readable by `main`; entries are written only by builds of `main`, i.e. reviewed
    code, and `dependency-submission.yml` uses no cache. A PR therefore has no path to write into a cache that `main` reads.
- **Would disabling caches be an effective temporary mitigation?** Only partly, and this cannot be confirmed from the
  advisory: disabling Gradle's build cache (`org.gradle.caching=false` or `--no-build-cache`, optionally excluding
  `caches/build-cache-1` from the Actions cache with `gradle-home-cache-excludes`) removes the one cache we operate,
  but the advisory may also concern Kotlin's own incremental-compilation or build-history files under `build/`, which
  `org.gradle.caching` does not control. Treat it as defence in depth, not as a fix. No exploitation path was found, so it
  is **not** an emergency; the actual fix is Kotlin >= 2.4.20 in the toolchain migration.
- **Update (2027-01-01):**
  - **Annotation processing is KSP only** (the Room compiler). No module applies KAPT, so KAPT's stubs and caches do
    not exist here. KSP's and Kotlin's incremental data stay under `app/build/`.
  - With the owner's approval, the **local Gradle build cache is off** (`org.gradle.caching=false`) as a temporary
    mitigation. This is exception E-1 in `DEPENDENCY_POLICY.md` section 2-bis, with its end conditions and the
    maintainer's manual steps.
  - No remote build cache is configured, and the configuration cache is not enabled.
  - Stable patched Kotlin releases exist on Maven Central: 2.4.20, 2.4.21 and 2.5.0. They are assessed in M3, and the
    upgrade needs the owner's separate approval.
  - Alert #55 stays open until the remediation is verified.
  - **The assessment is done** (`TOOLCHAIN_MIGRATION_ASSESSMENT.md`). Every candidate resolves the Kotlin Gradle
    plugin at ≥ 2.4.20. The owner approved Kotlin 2.4.21 as milestone **M3a** (2027-01-01). The build cache stays off
    until alert #55 is verified closed on `main`, then a separate PR re-enables it.
- **Resolved (2027-01-02):**
  - M3a (PR #77, `456ed63`) resolves the Kotlin Gradle plugin at 2.4.21.
  - GitHub marked **alert #55 fixed** after the dependency graph was resubmitted from `main` (2027-01-02T15:26:30Z).
    It was not dismissed.
  - Exception E-1 is closed, and the local build cache is on again. CI keeps `--no-build-cache`.

### 5.4 Conclusion

No critical or high alert was found to be immediately exploitable in this repository's build. That conclusion rests on
the assumptions marked above and is revisited after each remediation step.

## 6. Proposed target versions (nothing applied)

> **Superseded by section 11** (re-checked on 4 December 2026 after the SDK 36 migration): Netty target 4.1.141.Final,
> Bouncy Castle target 1.87. The table below is kept as the earlier record.

Floors come from the Dependabot alert data plus the 2 December advisories. Targets must be re-verified at
implementation time and confirmed in the resolved dependency trees, not assumed from a declared constraint.

| Package(s) | Highest fixed version in current alerts | Floor after re-check | Proposed target | Notes |
|---|---|---|---|---|
| `io.netty:*` (4.1 line) | 4.1.137.Final | **4.1.139.Final** | 4.1.141.Final (latest 4.1.x on Central), aligned via `netty-bom`; floor 4.1.139.Final | Keep every `io.netty` module on the same version. Check the 4.1.140 and 4.1.141 advisories. Stay on 4.1; do not jump to 4.2. |
| `org.bouncycastle:bcprov/bcpkix/bcutil-jdk18on` | 1.85 | 1.85 | 1.87 (fallback 1.85.2) | Keep all three aligned. Advisory re-check incomplete, so re-check. |
| `com.google.guava:guava` | 33.7.2-android | 33.7.2-jre | **33.8.0-jre** | `-jre` for JVM tooling. 33.8.0-jre also fixes GHSA-v5x9-67m3-7m56. |
| `com.google.protobuf:protobuf-java` (and `protobuf-java-util`, aligned) | 3.25.5 | 3.25.5 | 3.25.9 (fallback 3.25.5, already shipped by AGP 8.13.0) | Stay on the 3.x line; 4.x is a major change. |
| `commons-io:commons-io` | 2.14.0 | 2.14.0 | 2.16.1 (already shipped by AGP 8.13.0) | No newer advisory found. |
| `org.apache.commons:commons-compress` | 1.26.0 | 1.26.0 | 1.28.0 (fallback 1.26.2) | |
| `org.bitbucket.b_c:jose4j` | 0.9.6 | 0.9.6 | 0.9.7 | |
| `org.jdom:jdom2` | 2.0.6.1 | 2.0.6.1 | 2.0.6.1 | Only/latest fixed version. |
| `org.jetbrains.kotlin:kotlin-gradle-plugin` | 2.4.20-Beta1 | >= 2.4.20 | **no constraint**: Kotlin toolchain migration (2.4.21 stable, or later 2.4.x; 2.5.0 to be evaluated then) | The plugin version is the project's Kotlin version; do not upgrade Kotlin now. |

## 7. Remediation order

The proposed sequence is sound with the adjustments below.

1. **Immediate mitigations (separate small PR), only if the maintainer wants them.** No immediately exploitable
   vulnerability was found, so nothing here is urgent. Optional hardening: keep `build-cache-1` out of the CI Actions
   cache, and confirm the repository settings in section 9. Do not postpone anything found to be exploitable.
2. **SDK 36 migration** (AGP 8.13.x, Gradle 8.13), which Google Play requires. It resolves 7 of the 63 alerts (commons-io,
   part of Bouncy Castle) and changes the resolved set, so constraints are designed against the final AGP.
3. **Re-submit the dependency graph** (dependency submission runs on the merge) and **reassess**: re-run the
   diagnostics and compare against section 4.
4. **Narrowly scoped build-tooling constraint PR.** Constraints (not a global `force`) for the versions in section 6,
   attached only to the affected configurations: the build-script classpath (`buildscript` `classpath`), the KSP
   processor classpaths (`ksp*`, `_agp_internal_javaPreCompile*_kspClasspath`) and the AGP-managed
   `_internal-unified-test-platform-*` configurations. No application runtime configuration is touched, and
   the Netty and Bouncy Castle modules are kept aligned. Verify with the resolved trees and the resubmitted dependency
   graph; never assume a declared constraint took effect.
5. **Verify** the resulting dependency graph and release artifacts (section 8).

The Kotlin alert follows the later Kotlin/AGP 9 toolchain migration. Any alert that remains afterwards needs an
explicit written decision; none is dismissed in advance.

## 8. Acceptance criteria for the future remediation

- Debug build, unit tests and Android lint pass.
- Release **APK and AAB** both build; the AAB is inspected like the APK (it has not been yet).
- The patched versions in section 6 are confirmed in the actual resolved dependency trees (`buildEnvironment`,
  `:app:dependencies`), not only declared.
- Application runtime dependencies are unchanged (diff of the `*RuntimeClasspath` trees).
- The Room schema and storage contracts are unchanged.
- A test APK signed with a **disposable test key** (never the production key) passes `apksigner verify`.
- Instrumented or managed-device testing runs and exercises the affected UTP/Netty tooling.
- Dependency submission succeeds, and every remaining alert is explicitly accounted for.

## 9. Manual actions for the maintainer

1. Settings -> Actions -> General: confirm **Approval for running fork pull request workflows** requires approval for
   external contributors, and **Workflow permissions** is set to read repository contents only.
2. Decide whether to apply the optional CI cache hardening of section 7, step 1.
3. Keep the alerts open. Dismissal, if ever used, is a maintainer decision after remediation, not part of this plan.

## Appendix: all 63 open alerts

Fix = first patched version listed by the alert. "AGP 8.13.0 status" is the alert's vulnerable range evaluated against
the versions resolved with AGP 8.13.0.

| # | Severity | Package | Resolved now | Advisory / CVE | Fix | Resolved with AGP 8.13.0 | AGP 8.13.0 status |
|---|---|---|---|---|---|---|---|
| 58 | critical | `netty-handler` (`io.netty`) | 4.1.93.Final | GHSA-c4c3-7fpv-j4q5 / CVE-2026-75595 | 4.1.137.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 44 | critical | `bcprov-jdk18on` (`org.bouncycastle`) | 1.77 | GHSA-574f-3g2m-x479 / CVE-2025-14813 | 1.80.2 | 1.79 | still-affected |
| 59 | critical | `bcprov-jdk18on` (`org.bouncycastle`) | 1.77 | GHSA-9pwp-9qqc-pr26 / CVE-2026-8763 | 1.85 | 1.79 | still-affected |
| 63 | high | `guava` (`com.google.guava`) | 31.1-jre, 32.0.1-jre | GHSA-xxph-c9ww-hj94 / CVE-2026-102554 | 33.7.2-android | 31.1-jre, 32.0.1-jre, 33.3.1-jre | still-affected |
| 11 | high | `protobuf-java` (`com.google.protobuf`) | 3.22.3 | GHSA-735f-pc8j-v9w8 / CVE-2024-7254 | 3.25.5 | 3.24.4, 3.25.5 | still-affected |
| 12 | high | `commons-io` (`commons-io`) | 2.13.0 | GHSA-78wr-2p64-hpwj / CVE-2024-47554 | 2.14.0 | 2.16.1 | resolved |
| 52 | high | `netty-codec` (`io.netty`) | 4.1.93.Final | GHSA-558v-64gr-wgg4 / CVE-2026-59901 | 4.1.136.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 32 | high | `netty-codec` (`io.netty`) | 4.1.93.Final | GHSA-mj4r-2hfc-f8p6 / CVE-2026-42583 | 4.1.133.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 33 | high | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-57rv-r2g8-2cj3 / CVE-2026-42584 | 4.1.133.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 45 | high | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-6jqx-86gh-f27w / CVE-2026-55831 | 4.1.136.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 35 | high | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-f6hv-jmp6-3vwv / CVE-2026-42587 | 4.1.133.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 47 | high | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-jppx-w49h-x2qq / CVE-2026-56745 | 4.1.136.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 46 | high | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-mvh2-crg5-v77c / CVE-2026-55833 | 4.1.136.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 25 | high | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-pwqr-wmgm-9rr8 / CVE-2026-33870 | 4.1.132.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 54 | high | `netty-codec-http2` (`io.netty`) | 4.1.93.Final | GHSA-93wv-jw9v-4972 / CVE-2026-56819 | 4.1.136.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 36 | high | `netty-codec-http2` (`io.netty`) | 4.1.93.Final | GHSA-f6hv-jmp6-3vwv / CVE-2026-42587 | 4.1.133.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 18 | high | `netty-codec-http2` (`io.netty`) | 4.1.93.Final | GHSA-prj3-ccx8-p6x4 / CVE-2025-55163 | 4.1.124.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 26 | high | `netty-codec-http2` (`io.netty`) | 4.1.93.Final | GHSA-w9fj-cfpg-grvv / CVE-2026-33871 | 4.1.132.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 2 | high | `netty-codec-http2` (`io.netty`) | 4.1.93.Final | GHSA-xpw8-rcwv-8f8p / - | 4.1.100.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 37 | high | `netty-handler` (`io.netty`) | 4.1.93.Final | GHSA-3qp7-7mw8-wx86 / CVE-2026-44249 | 4.1.135.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 14 | high | `netty-handler` (`io.netty`) | 4.1.93.Final | GHSA-4g8c-wm8x-jfhw / CVE-2025-24970 | 4.1.118.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 41 | high | `netty-handler` (`io.netty`) | 4.1.93.Final | GHSA-c653-97m9-rcg9 / CVE-2026-50010 | 4.1.135.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 38 | high | `netty-handler` (`io.netty`) | 4.1.93.Final | GHSA-x4gw-5cx5-pgmh / CVE-2026-45416 | 4.1.135.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 24 | high | `jose4j` (`org.bitbucket.b_c`) | 0.9.5 | GHSA-3677-xxcr-wjqv / CVE-2024-29371 | 0.9.6 | 0.9.5 | still-affected |
| 61 | high | `bcprov-jdk18on` (`org.bouncycastle`) | 1.77 | GHSA-p93r-85wp-75v3 / CVE-2026-5598 | 1.80.2 | 1.79 | still-affected |
| 60 | high | `bcprov-jdk18on` (`org.bouncycastle`) | 1.77 | GHSA-qp49-qgx5-5m26 / CVE-2026-13506 | 1.85 | 1.79 | still-affected |
| 21 | high | `jdom2` (`org.jdom`) | 2.0.6 | GHSA-2363-cqg2-863c / CVE-2021-33813 | 2.0.6.1 | 2.0.6 | still-affected |
| 3 | medium | `guava` (`com.google.guava`) | 31.1-jre, 32.0.1-jre | GHSA-7g45-4rm6-3mm3 / CVE-2023-2976 | 32.0.0-android | 31.1-jre, 32.0.1-jre, 33.3.1-jre | still-affected |
| 19 | medium | `netty-codec` (`io.netty`) | 4.1.93.Final | GHSA-3p8m-j85q-pgmj / CVE-2025-58057 | 4.1.125.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 34 | medium | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-38f8-5428-x5cv / CVE-2026-42585 | 4.1.133.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 49 | medium | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-4mp9-239f-g9hg / CVE-2026-59898 | 4.1.136.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 7 | medium | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-5jpm-x58v-624v / CVE-2024-29025 | 4.1.108.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 48 | medium | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-6cqp-g7gg-8hr5 / CVE-2026-56746 | 4.1.136.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 23 | medium | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-84h7-rjj3-6jx4 / CVE-2025-67735 | 4.1.129.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 56 | medium | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-8c42-7qj2-3j46 / CVE-2026-59903 | 4.1.137.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 53 | medium | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-gcjf-9mgh-3p7g / CVE-2026-59921 | 4.1.136.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 42 | medium | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-hvcg-qmg6-jm4c / CVE-2026-50020 | 4.1.135.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 30 | medium | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-m4cv-j2px-7723 / CVE-2026-42580 | 4.1.133.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 50 | medium | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-q4f6-jm68-57ww / CVE-2026-59899 | 4.1.136.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 28 | medium | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-v8h7-rr48-vmmv / CVE-2026-41417 | 4.1.133.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 31 | medium | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-xxqh-mfjm-7mv9 / CVE-2026-42581 | 4.1.133.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 43 | medium | `netty-codec-http2` (`io.netty`) | 4.1.93.Final | GHSA-563q-j3cm-6jxm / CVE-2026-50560 | 4.1.135.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 39 | medium | `netty-codec-http2` (`io.netty`) | 4.1.93.Final | GHSA-5x3r-wrvg-rp6q / CVE-2026-47244 | 4.1.135.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 40 | medium | `netty-codec-http2` (`io.netty`) | 4.1.93.Final | GHSA-c2gf-v879-257j / CVE-2026-48043 | 4.1.135.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 51 | medium | `netty-codec-http2` (`io.netty`) | 4.1.93.Final | GHSA-c69g-56f8-xwqj / CVE-2026-59900 | 4.1.136.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 16 | medium | `netty-common` (`io.netty`) | 4.1.93.Final | GHSA-389x-839f-4rhx / CVE-2025-25193 | 4.1.118.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 15 | medium | `netty-common` (`io.netty`) | 4.1.93.Final | GHSA-xq3w-v528-46rv / CVE-2024-47535 | 4.1.115.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 1 | medium | `netty-handler` (`io.netty`) | 4.1.93.Final | GHSA-6mjq-h674-j845 / CVE-2023-34462 | 4.1.94.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 57 | medium | `netty-handler` (`io.netty`) | 4.1.93.Final | GHSA-fccg-mwvh-qqg4 / CVE-2026-75596 | 4.1.137.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 5 | medium | `commons-compress` (`org.apache.commons`) | 1.21 | GHSA-4265-ccf5-phj5 / CVE-2024-26308 | 1.26.0 | 1.21 | still-affected |
| 6 | medium | `commons-compress` (`org.apache.commons`) | 1.21 | GHSA-4g9r-vxhx-9pgx / CVE-2024-25710 | 1.26.0 | 1.21 | still-affected |
| 22 | medium | `bcpkix-jdk18on` (`org.bouncycastle`) | 1.77 | GHSA-4cx2-fc23-5wg6 / CVE-2025-8916 | 1.79 | 1.79 | resolved |
| 27 | medium | `bcpkix-jdk18on` (`org.bouncycastle`) | 1.77 | GHSA-wg6q-6289-32hp / CVE-2026-5588 | 1.84 | 1.79 | still-affected |
| 8 | medium | `bcprov-jdk18on` (`org.bouncycastle`) | 1.77 | GHSA-4h8f-2wvx-gg5w / CVE-2024-34447 | 1.78 | 1.79 | resolved |
| 17 | medium | `bcprov-jdk18on` (`org.bouncycastle`) | 1.77 | GHSA-67mf-3cr5-8w23 / CVE-2025-8885 | 1.78 | 1.79 | resolved |
| 9 | medium | `bcprov-jdk18on` (`org.bouncycastle`) | 1.77 | GHSA-8xfc-gm6g-vgpv / CVE-2024-29857 | 1.78 | 1.79 | resolved |
| 62 | medium | `bcprov-jdk18on` (`org.bouncycastle`) | 1.77 | GHSA-c3fc-8qff-9hwx / CVE-2026-0636 | 1.80.2 | 1.79 | still-affected |
| 13 | medium | `bcprov-jdk18on` (`org.bouncycastle`) | 1.77 | GHSA-m44j-cfrm-g8qc / CVE-2024-30172 | 1.78 | 1.79 | resolved |
| 10 | medium | `bcprov-jdk18on` (`org.bouncycastle`) | 1.77 | GHSA-v435-xc8x-wvr9 / CVE-2024-30171 | 1.78 | 1.79 | resolved |
| 55 | medium | `kotlin-gradle-plugin` (`org.jetbrains.kotlin`) | 2.0.21 | GHSA-r937-wjx7-w2jp / CVE-2026-53914 | 2.4.20-Beta1 | 2.0.21 | still-affected |
| 4 | low | `guava` (`com.google.guava`) | 31.1-jre, 32.0.1-jre | GHSA-5mg8-w23w-74h3 / CVE-2020-8908 | 32.0.0-android | 31.1-jre, 32.0.1-jre, 33.3.1-jre | still-affected |
| 20 | low | `netty-codec-http` (`io.netty`) | 4.1.93.Final | GHSA-fghv-69vj-qj49 / CVE-2025-58056 | 4.1.125.Final | 4.1.110.Final, 4.1.93.Final | still-affected |
| 29 | low | `netty-handler-proxy` (`io.netty`) | 4.1.93.Final | GHSA-45q3-82m4-75jr / CVE-2026-42578 | 4.1.133.Final | 4.1.110.Final, 4.1.93.Final | still-affected |

## 10. Reassessment after the SDK 36 migration (4 December 2026)

State: `main` at the merge of the SDK 36 / AGP 8.13.2 / Gradle 8.13 migration (PR #26); dependency submission
re-ran successfully on that commit and GitHub recomputed the alerts. Nothing was dismissed.

| | Before (AGP 8.6.1) | After (AGP 8.13.2) |
|---|---|---|
| Open alerts | 63 | **57** |
| Critical / high / medium / low | 3 / 24 / 33 / 3 | **3 / 24 / 27 / 3** |
| Fixed by the migration | | 7 (#8, #9, #10, #13, #17, #22 Bouncy Castle 1.77 to 1.79: medium; #12 commons-io 2.16.1: high), as predicted |
| New alert | | **#64** (high): `com.google.protobuf:protobuf-kotlin` 3.24.4, GHSA-735f-pc8j-v9w8 (fixed in 3.25.5). `protobuf-kotlin` is one of the 12 tooling artifacts the new AGP added; the same advisory already applied to `protobuf-java`. |

Still open by package: netty-codec-http 19, netty-codec-http2 9, netty-handler 7 (1 critical), bcprov 5 (2 critical),
guava 3, netty-codec 3, netty-common 2, commons-compress 2, and 1 each for protobuf-java, protobuf-kotlin, kotlin-gradle-plugin,
netty-handler-proxy, bcpkix, jose4j and jdom2. Every one is still build or test tooling; application runtime
classpaths are unchanged (see `SDK36_VALIDATION.md`).

**Not yet reflected by Dependabot:** the five Netty advisories published on 2 December 2026 (GHSA-jp47-57pp-4qpp,
GHSA-268p-9r42-7qp4, GHSA-x436-m93c-g2q9, GHSA-5h6f-wp3f-6hmv, GHSA-c7hc-m259-xhcr) are not among the open alerts, and
Dependabot's own advisory data for `netty-handler` stops at 4.1.136.Final. Expect additional alerts; the Netty target
below accounts for them.

**Dependabot security updates cannot fix these.** The `gradle ... for <package>` security-update runs fail with
`security_update_dependency_not_found`: the vulnerable libraries are transitive tooling dependencies that are not declared
in the manifest, so Dependabot has nothing to update. No security PR was opened and none is expected.

## 11. Scoped remediation proposal (not implemented, requires approval)

Versions re-checked on 4 December 2026. This is a proposal: no dependency constraint exists in the repository.

| Package family | Resolved now | Proposed target | Floor and reasoning |
|---|---|---|---|
| `io.netty:*` (every module aligned) | 4.1.93 / 4.1.110 | **4.1.141.Final** | Floor 4.1.139.Final (the 2 December batch). The 4.1.140 release notes list eight further advisories (including a netty-handler mTLS session-resumption bypass, GHSA-6xv6-9mgg-mfvc, and netty-buffer/codec-http2/codec-http fixes) and 4.1.140 had a glibc regression that 4.1.141 reverts. Netty 4.1 reaches end of life on 1 July 2027. Compatibility note: HTTP/2 header validation is on by default since 4.1.138. |
| `org.bouncycastle:bcprov/bcpkix/bcutil-jdk18on` (aligned) | 1.77 / 1.79 | **1.87** | Alerts floor 1.85. The 1.86 tag lists thirteen CVEs I could not read, so 1.85 is not a safe stopping point; 1.87 is the latest. Release notes were unreachable, so compatibility with AGP signing is verified only by the acceptance test. |
| `com.google.guava:guava` | 31.1-jre, 32.0.1-jre, 33.3.1-jre | **33.8.0-jre** | Floor 33.7.2-jre (GHSA-xxph-c9ww-hj94). 33.8.0 adds hash-flooding defences and a `ForwardingMap.StandardValues` signature change that the Room compiler and AGP could in theory hit; verified only by the build. |
| `com.google.protobuf:protobuf-java`, `-java-util`, `-kotlin` (aligned) | 3.22.3 to 3.25.5 | **3.25.9** | Floor 3.25.5 (GHSA-735f-pc8j-v9w8). Stay on 3.x. Whether 3.25.x is still maintained was not determined. |
| `commons-io:commons-io` | 2.16.1 | keep (no action) | Fixed; AGP 8.13.2 already ships 2.16.1. |
| `org.apache.commons:commons-compress` | 1.21 | **1.28.0** (fallback 1.26.2) | Floor 1.26.0. 1.27/1.28 changed exception types and stream-closing behaviour (from a summarised change list); verify with the build. |
| `org.bitbucket.b_c:jose4j` | 0.9.5 | **0.9.7** | Floor 0.9.6. |
| `org.jdom:jdom2` | 2.0.6 | **2.0.6.1** | Only/latest fixed version. |
| `org.jetbrains.kotlin:kotlin-gradle-plugin` | 2.0.21 | **no constraint** | Fixed only by the Kotlin upgrade (alert #55); remains open until the toolchain migration. **Fixed 2027-01-02 by M3a (Kotlin 2.4.21; alert #55 fixed, not dismissed).** |

Evaluated against the 57 open alerts, these targets clear **56**; only #55 remains. The alerts are re-evaluated by GitHub
after the dependency graph is resubmitted, which is the authoritative check.

### Mechanism (no global force)

Constraints are attached only to the configurations that carry the vulnerable libraries and only to the modules
above, each with a `because` reason:

- the **build-script classpath** (`buildscript` / plugin classpath: AGP, Kotlin plugin, KSP plugin),
- the **KSP processor classpaths** (`ksp*`, `_agp_internal_javaPreCompile*_kspClasspath`: Room compiler's Guava 31.1),
- the AGP-managed **`_internal-unified-test-platform-*`** configurations (UTP, grpc-netty, Netty, protobuf, commons-io).

No `force` on all configurations, no change to any application `*RuntimeClasspath` or `*CompileClasspath`. Whether a
constraint takes effect on each of these configurations is **not assumed**: it is proven by the resolved trees
(`buildEnvironment`, `:app:dependencies`) in the PR. Some AGP-created configurations are created late, so the rule
may need `configurations.matching { ... }.configureEach { ... }` rather than a plain `constraints` block.

### Acceptance criteria (agreed earlier, restated)

Debug build, unit tests and lint pass; release APK **and AAB** build; patched versions confirmed in the actual resolved
trees; application runtime dependencies unchanged (tree diff); Room schema and storage contracts unchanged; signed
test APK passes `apksigner verify` with a **disposable** key; instrumented or managed-device testing exercises the
affected test tooling; dependency submission succeeds and each remaining alert is accounted for.

Open point needing a decision: the project has **no instrumented test sources** (`app/src/androidTest` does not exist),
so UTP would only be resolved, not exercised. Proposal: add one minimal instrumented smoke test in the same PR (test
code only; the `androidTestImplementation` dependencies already exist) and run it on the 16 KB x86_64 emulator with
`connectedDebugAndroidTest`.

### Order

1. Approve the target table (or adjust it).
2. One PR implementing the scoped constraints, plus the optional smoke test, with the verification above.
3. Resubmit the graph (automatic on merge) and re-assess; alert #55 and any newly published advisories stay open and
   are reported.
4. Kotlin / AGP 9 migration remains separate and not started.
