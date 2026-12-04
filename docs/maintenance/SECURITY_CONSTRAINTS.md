# Security constraints for build tooling

Status: implemented in the security remediation PR; effective once merged. Scope: **build tooling only**. The
application's runtime and compile classpaths are not touched, Kotlin stays 2.0.21, AGP 8.13.2, Gradle 8.13.

Why: the Dependabot alerts on the Gradle graph (see `SECURITY_ASSESSMENT.md`) concern libraries pulled in by the Android
Gradle Plugin, the Kotlin Gradle plugin, the KSP/Room compiler and AGP's test tooling. Dependabot security updates cannot
bump them (`security_update_dependency_not_found`: they are undeclared transitive dependencies).

## 1. How the constraints work

- Source of truth: `gradle/security-constraints.txt`, one line per constraint: `group:artifact | version | reason`.
- They are Gradle **dependency constraints** (a minimum the resolver must respect), **not** a global `force` and not
  `resolutionStrategy.force`. A constraint that matches no module in a configuration is inert there.
- They are attached to exactly three scopes:

| Scope | Where applied | Configurations |
|---|---|---|
| Build-script classpath | root `build.gradle.kts`, `buildscript` dependency constraints | `classpath` (AGP, Kotlin and KSP Gradle plugins and their libraries) |
| KSP processor classpaths | `gradle/security-constraints.gradle.kts`, applied from `app/build.gradle.kts` | `ksp*ProcessorClasspath`, `_agp_internal_javaPreCompile*_kspClasspath` (the Room compiler's Guava) |
| AGP-managed test tooling | same script | `_internal-unified-test-platform-*` (Unified Test Platform, grpc-netty, Netty, protobuf, Guava) |

- Not applied to: `debug`/`release` `RuntimeClasspath`, `CompileClasspath`, unit-test or androidTest classpaths. The
  verification diff of those trees must be empty.
- Whether a constraint took effect is **verified in the resolved trees** (`buildEnvironment`, `:app:dependencies`),
  never assumed from the declaration.

## 2. Constraints, advisories, justification and removal conditions

Versions were approved by the maintainer on 4 December 2026 after a re-check. Advisories listed are the open
Dependabot alerts at that date (alert numbers in brackets). Dependabot's data did not yet include the 2 December 2026
Netty batch or the Netty 4.1.140 fixes; those are named separately.

### netty

- **Constraint:** `io.netty:netty-*` (buffer, codec, codec-http, codec-http2, codec-socks, common, handler,
  handler-proxy, resolver, transport, transport-native-unix-common) = **4.1.141.Final**, all aligned.
- **Open alerts (41 alerts):** GHSA-c4c3-7fpv-j4q5 (CVE-2026-75595, critical; alert #58); GHSA-3qp7-7mw8-wx86 (CVE-2026-44249, high; alert #37); GHSA-4g8c-wm8x-jfhw (CVE-2025-24970, high; alert #14); GHSA-558v-64gr-wgg4 (CVE-2026-59901, high; alert #52); GHSA-57rv-r2g8-2cj3 (CVE-2026-42584, high; alert #33); GHSA-6jqx-86gh-f27w (CVE-2026-55831, high; alert #45); GHSA-93wv-jw9v-4972 (CVE-2026-56819, high; alert #54); GHSA-c653-97m9-rcg9 (CVE-2026-50010, high; alert #41); GHSA-f6hv-jmp6-3vwv (CVE-2026-42587, high; alert #36, #35); GHSA-jppx-w49h-x2qq (CVE-2026-56745, high; alert #47); GHSA-mj4r-2hfc-f8p6 (CVE-2026-42583, high; alert #32); GHSA-mvh2-crg5-v77c (CVE-2026-55833, high; alert #46); GHSA-prj3-ccx8-p6x4 (CVE-2025-55163, high; alert #18); GHSA-pwqr-wmgm-9rr8 (CVE-2026-33870, high; alert #25); GHSA-w9fj-cfpg-grvv (CVE-2026-33871, high; alert #26); GHSA-x4gw-5cx5-pgmh (CVE-2026-45416, high; alert #38); GHSA-xpw8-rcwv-8f8p (-, high; alert #2); GHSA-389x-839f-4rhx (CVE-2025-25193, medium; alert #16); GHSA-38f8-5428-x5cv (CVE-2026-42585, medium; alert #34); GHSA-3p8m-j85q-pgmj (CVE-2025-58057, medium; alert #19); GHSA-4mp9-239f-g9hg (CVE-2026-59898, medium; alert #49); GHSA-563q-j3cm-6jxm (CVE-2026-50560, medium; alert #43); GHSA-5jpm-x58v-624v (CVE-2024-29025, medium; alert #7); GHSA-5x3r-wrvg-rp6q (CVE-2026-47244, medium; alert #39); GHSA-6cqp-g7gg-8hr5 (CVE-2026-56746, medium; alert #48); GHSA-6mjq-h674-j845 (CVE-2023-34462, medium; alert #1); GHSA-84h7-rjj3-6jx4 (CVE-2025-67735, medium; alert #23); GHSA-8c42-7qj2-3j46 (CVE-2026-59903, medium; alert #56); GHSA-c2gf-v879-257j (CVE-2026-48043, medium; alert #40); GHSA-c69g-56f8-xwqj (CVE-2026-59900, medium; alert #51); GHSA-fccg-mwvh-qqg4 (CVE-2026-75596, medium; alert #57); GHSA-gcjf-9mgh-3p7g (CVE-2026-59921, medium; alert #53); GHSA-hvcg-qmg6-jm4c (CVE-2026-50020, medium; alert #42); GHSA-m4cv-j2px-7723 (CVE-2026-42580, medium; alert #30); GHSA-q4f6-jm68-57ww (CVE-2026-59899, medium; alert #50); GHSA-v8h7-rr48-vmmv (CVE-2026-41417, medium; alert #28); GHSA-xq3w-v528-46rv (CVE-2024-47535, medium; alert #15); GHSA-xxqh-mfjm-7mv9 (CVE-2026-42581, medium; alert #31); GHSA-45q3-82m4-75jr (CVE-2026-42578, low; alert #29); GHSA-fghv-69vj-qj49 (CVE-2025-58056, low; alert #20).
- **Not yet in Dependabot, covered by 4.1.139 to 4.1.141:** GHSA-jp47-57pp-4qpp, GHSA-268p-9r42-7qp4,
  GHSA-x436-m93c-g2q9, GHSA-5h6f-wp3f-6hmv, GHSA-c7hc-m259-xhcr (4.1.139.Final, published 2 December 2026) and the
  advisories named in the 4.1.140.Final release notes (for example GHSA-6xv6-9mgg-mfvc, a netty-handler mTLS
  session-resumption bypass; the individual 4.1.140 advisory pages were not read). 4.1.141 reverts 4.1.140's glibc
  regression.
- **Justification:** UTP's gRPC stack (`grpc-netty`) and the AGP build classpath carry Netty 4.1.93 and 4.1.110.
- **Removal condition:** an AGP release whose own Netty resolves to >= 4.1.141.Final (or 4.2.x) in every scope; verify
  with `buildEnvironment` and the UTP configurations, then delete the lines.
- **Dates:** Netty 4.1 reaches end of life on **1 July 2027** (maintainer-provided; the netty.io page could not be
  opened by the automation). The toolchain migration must move off 4.1 before then.

### bouncy-castle

- **Constraint:** `org.bouncycastle:bcprov-jdk18on`, `bcpkix-jdk18on`, `bcutil-jdk18on` = **1.87**, aligned.
- **Open alerts (6 alerts):** GHSA-574f-3g2m-x479 (CVE-2025-14813, critical; alert #44); GHSA-9pwp-9qqc-pr26 (CVE-2026-8763, critical; alert #59); GHSA-p93r-85wp-75v3 (CVE-2026-5598, high; alert #61); GHSA-qp49-qgx5-5m26 (CVE-2026-13506, high; alert #60); GHSA-c3fc-8qff-9hwx (CVE-2026-0636, medium; alert #62); GHSA-wg6q-6289-32hp (CVE-2026-5588, medium; alert #27).
- **Justification:** AGP 8.13.2 resolves 1.79. The 1.86 release lists thirteen CVEs beyond the alert data, so the latest
  1.87 is used rather than the 1.85 floor.
- **Removal condition:** AGP resolves >= 1.87 itself. **Risk:** AGP signing uses Bouncy Castle; compatibility is shown by
  the disposable-key signing check (APK and AAB), not assumed.

### guava

- **Constraint:** `com.google.guava:guava` = **33.8.0-jre** (the JVM flavour; `failureaccess` follows from Guava's metadata).
- **Open alerts (3 alerts):** GHSA-xxph-c9ww-hj94 (CVE-2026-102554, high; alert #63); GHSA-7g45-4rm6-3mm3 (CVE-2023-2976, medium; alert #3); GHSA-5mg8-w23w-74h3 (CVE-2020-8908, low; alert #4).
- **Justification:** the Room compiler's KSP classpath resolves 31.1-jre and UTP/AGP resolve 32.0.1 and 33.3.1.
  33.8.0 also fixes the hash-flooding advisory GHSA-v5x9-67m3-7m56.
- **Removal condition:** Room compiler and AGP resolve >= 33.8.0-jre themselves.
- **Risk:** 33.8.0 changed `ForwardingMap.StandardValues` method signatures; the Room compiler is exercised by the build.

### protobuf

- **Constraint:** `com.google.protobuf:protobuf-java`, `protobuf-java-util`, `protobuf-kotlin` = **3.25.9**, aligned, 3.x line.
- **Open alerts (2 alerts):** GHSA-735f-pc8j-v9w8 (CVE-2024-7254, high; alert #64, #11) (reported on `protobuf-java` and, since AGP 8.13, `protobuf-kotlin`).
- **Removal condition:** AGP/UTP resolve >= 3.25.5 for all three artifacts.
- **Dates:** Java 3.25.x is under maintenance support until **31 March 2027** (maintainer-provided; protobuf.dev could
  not be opened by the automation). The toolchain migration must be planned before then.

### commons-compress

- **Constraint:** `org.apache.commons:commons-compress` = **1.28.0** (fallback 1.26.2 if 1.28.0 breaks AGP).
- **Open alerts (2 alerts):** GHSA-4265-ccf5-phj5 (CVE-2024-26308, medium; alert #5); GHSA-4g9r-vxhx-9pgx (CVE-2024-25710, medium; alert #6).
- **Removal condition:** AGP resolves >= 1.26.0. 1.27 and 1.28 changed exception types and stream-closing behaviour,
  so the build is the compatibility test.

### jose4j

- **Constraint:** `org.bitbucket.b_c:jose4j` = **0.9.7**. **Open alert:** GHSA-3677-xxcr-wjqv (CVE-2024-29371, high; alert #24). **Removal:** AGP's bundletool resolves >= 0.9.6.

### jdom2

- **Constraint:** `org.jdom:jdom2` = **2.0.6.1** (only/latest fixed version). **Open alert:** GHSA-2363-cqg2-863c (CVE-2021-33813, high; alert #21). **Removal:** AGP/jetifier resolves 2.0.6.1.

### commons-io (no constraint)

AGP 8.13.2 already resolves 2.16.1, which is fixed (GHSA-78wr-2p64-hpwj). Kept as is.

## 3. Residual risk and what is deliberately not done

- **Kotlin Gradle plugin alert #55 (GHSA-r937-wjx7-w2jp, CVE-2026-53914) stays open.** It is fixed only by Kotlin >= 2.4.20,
  which is part of the separately planned toolchain migration. This work does not fix or mitigate it beyond the
  existing CI hardening (build cache excluded from the Actions cache, `--no-build-cache` in CI), which is defence in
  depth, not a fix. Residual risk: see `SECURITY_ASSESSMENT.md`, section 5.3.
- Newly published advisories may still produce further alerts; they are reported, not silently ignored.
- No alert is dismissed by this work. Whether an alert closes is decided by GitHub after the dependency graph is
  resubmitted on `main`.

## 4. Verification (acceptance criteria)

Debug build, unit tests, lint; release APK and AAB; disposable-key signing and `apksigner verify`; the instrumented
smoke test passes (and the report states whether it exercised UTP/gRPC); resolved trees show the patched versions in
every targeted configuration with no older version left; the application classpaths are identical to `main`; the
APK/AAB contents and 16 KB checks remain valid. Results are recorded in the pull request.

### Verification results (GitHub Actions, 4 December 2026; same tree as this PR)

Run on throwaway branches (`experiment/sec-verify`, `experiment/sec-baseline`) with read-only tokens and a disposable
key. **Not run on a physical device or on your Windows emulator.**

| Check | Result |
|---|---|
| Debug build, full unit tests, lint | pass |
| Release APK and AAB build | pass |
| Disposable-key signing through AGP (Bouncy Castle 1.87 in the signing path) | pass; `apksigner verify`: "Verifies", scheme v2, 1 signer (the disposable certificate); `jarsigner -verify` on the AAB: "jar verified" |
| 16 KB: `zipalign -c -P 16`; AAB `PAGE_ALIGNMENT_16K`; ELF alignment | zipalign pass; AAB config 16K; all 64-bit libraries 16 KB aligned; the 32-bit ML Kit libraries stay 4 KB (unchanged, accepted) |
| Release APK dex / AAB metadata scan | none of the alerted libraries are in the artifacts |
| Instrumented smoke test, **baseline** (no constraints), API 36 x86_64 emulator, 4096-byte pages | pass (1 test) |
| Instrumented smoke test **with the constraints**, same emulator | pass (1 test) |
| Application runtime, compile, unit-test and androidTest classpaths vs `main` | **identical** (10 configurations compared) |

**Patched versions in the resolved trees** (every scope that contains the module; no older version left):
Netty 4.1.141.Final (all 11 modules) in the build-script classpath and the UTP configurations; Bouncy Castle 1.87
(`bcprov`, `bcpkix`, `bcutil`); Guava 33.8.0-jre in the build-script, KSP and UTP configurations (the Room compiler's
31.1-jre is gone); protobuf 3.25.9 (`java`, `java-util`, `kotlin`); commons-compress 1.28.0; jose4j 0.9.7; jdom2 2.0.6.1.

**Side effects on tooling-only artifacts** (27 artifacts resolve to a different version, none in the application
classpaths): `commons-lang3` 3.18.0 and `jspecify` 1.0.1 appear (from the newer commons-compress/Guava); `failureaccess`
1.0.3, `commons-io` 2.20.0 alongside 2.16.1, `commons-codec` 1.19.0, `error_prone_annotations` 2.52.0, `j2objc-annotations` 3.1;
`checker-qual` now resolves to 2.5.8 because Guava 33.8.0 no longer depends on it (an annotations-only jar). These are
checked by GitHub when the graph is resubmitted; I do not claim they are free of advisories.

**Did the smoke test exercise the affected tooling?** Yes. Class-load logging of every JVM during
`connectedDebugAndroidTest` shows Unified Test Platform plugins, gRPC (`grpc-netty`, `grpc-core`), Netty, protobuf, Guava
and Bouncy Castle classes loaded. Baseline: Netty **4.1.110 and 4.1.93**, Bouncy Castle **1.79**, protobuf **3.24.4 and
3.25.5**, Guava 32.0.1 / 33.3.1. With the constraints: Netty **4.1.141.Final** only (no 4.1.93 or 4.1.110 jar loaded),
Bouncy Castle **1.87**, protobuf **3.25.9**, Guava **33.8.0-jre**. A Guava 32.1.2-jre jar also loads in both runs. **Confirmed from the actual class-load path:** it is
`.../.gradle/wrapper/dists/gradle-8.13-bin/<hash>/gradle-8.13/lib/guava-32.1.2-jre.jar`, loaded by the Gradle JVMs
themselves (Gradle's own distribution `lib` directory, the only Guava jar there). It is not in the resolved-dependency
cache (`caches/modules-2`) and not in any resolved project configuration, so no constraint can or should affect it, and
Gradle's bundled libraries are intentionally not modified. It is out of Dependabot's reach; it is removed by moving to a
Gradle release that ships a newer Guava (part of the toolchain migration).

### Local instrumented test result (reported by the maintainer, 4 December 2026)

| Item | Result |
|---|---|
| Test class | `com.rahmanilab.yamora.MainActivitySmokeTest` |
| Tests / failures / skipped | 1 / 0 / 0 (100% success) |
| Duration | 3.712 seconds |
| Command | `.\gradlew.bat :app:connectedDebugAndroidTest --no-build-cache` (Gradle 8.13) |
| Environment | Windows 11; emulator `Yamora_API36_16KB`; Android API 36; x86_64; **page size 16384 bytes** |

The maintainer ran the branch at the commit given in the pull request, `45dd46d0d7137b0c05d90b528a7084e20d123c49`. The
automation could not independently verify the commit that was checked out locally (`git rev-parse HEAD` on the tested
checkout confirms it). Commits added after that one change documentation only (checked by diff against `45dd46d`). This
is the first run on a 16 KB-page emulator with the constraints applied; the CI runs earlier used 4 KB-page emulators.

## 5. Running the instrumented smoke test on Windows (PowerShell)

The test is `app/src/androidTest/java/com/rahmanilab/yamora/MainActivitySmokeTest.kt`. It launches `MainActivity`,
waits for RESUMED and checks that content is attached. It makes no reads or writes of its own, but launching the app
opens the app's normal local database like any launch: **run it on the emulator, not on a device with personal data.**

```powershell
# 1) Start the 16 KB emulator (AVD: Yamora_API36_16KB) and wait for it to boot.
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
$adb = "$sdk\platform-tools\adb.exe"
Start-Process "$sdk\emulator\emulator.exe" -ArgumentList "-avd","Yamora_API36_16KB"
& $adb wait-for-device
do { Start-Sleep 3 } until ((& $adb shell getprop sys.boot_completed).Trim() -eq "1")
& $adb shell getconf PAGE_SIZE      # expect 16384
& $adb devices                      # exactly one emulator listed

# 2) From the repository root, on the PR branch:
git fetch origin
git checkout chore/security-build-tooling-constraints
.\gradlew.bat :app:connectedDebugAndroidTest --no-build-cache

# 3) Expected: BUILD SUCCESSFUL, 1 test passed.
#    Report: app\build\reports\androidTests\connected\debug\index.html
# Optional afterwards (emulator only; this clears the debug app's data there):
# & $adb uninstall com.rahmanilab.yamora.debug
```

Also run the checks of `SDK36_VALIDATION.md` (debug build, unit tests, lint, release APK/AAB, 16 KB checks) if you
want a local confirmation of the same results.
