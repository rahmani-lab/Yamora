# Toolchain migration assessment (M3, OD-3)

**Status: assessment complete; decided by the owner on 2027-01-01 (§16).** It was prepared on unmerged spike branches
(`spike/m3-*`), which are kept unchanged with their results; this copy is identical to the one committed there at
`b91e0ee`, except for this status and §16. The approved migration is milestone **M3a**
(`docs/engineering/M3A_TOOLCHAIN_MIGRATION.md`).

* **Date:** 2027-01-01.
* **Base:** `main` at `b8fdb5f` (M1 merged, main green).
* **CI:** every result is from GitHub Actions on `rahmani-lab/Yamora`, on image ubuntu-26.04 20261220.41.1 unless stated.
* **Devices:** no phone was used. All device results are from CI emulators, API 26 and API 36.

## 1. Summary and recommendation

**Recommended combination:**

| Component | Today | Recommended | Changed? |
|---|---|---|---|
| Kotlin (Gradle plugin, compiler, stdlib, Compose compiler, serialization plugin) | 2.0.21 | **2.4.21** | yes |
| KSP | 2.0.21-1.0.28 (KSP1) | **2.3.16** (KSP2; KSP now has its own version line) | yes |
| Room | 2.6.1 (sqlite 2.4.0) | **2.7.2** (sqlite 2.5.1, resolved) | yes |
| AGP | 8.13.2 | 8.13.2 | no |
| Gradle | 8.13 | 8.13 | no |
| JDK | 17 (Temurin) | 17 | no |
| Compose BOM / Compose runtime | 2024.09.03 / 1.7.3 | unchanged | no |
| kotlinx-serialization runtime / coroutines | 1.7.3 / 1.8.1 | unchanged | no |
| DataStore, WorkManager, Lifecycle, Navigation, ML Kit Translate | 1.1.1, 2.9.1, 2.8.6, 2.8.3, 17.0.3 | unchanged | no |
| compileSdk / targetSdk / minSdk | 36 / 36 / 26 | unchanged | no |

**Why this combination:**
* It **remediates Dependabot alert #55.** The resolved Kotlin Gradle plugin is 2.4.21, and the alert's range is below
  2.4.20.
* It is the **smallest change that does so**: four files, plus a regenerated Baseline Profile (§9).
* It **passes every M3 acceptance criterion on CI**, on API 26 and API 36 (§4):
  * build, 404 unit tests, lint, and the Room schema check;
  * 385 instrumented tests, 0 failed;
  * every primary benchmark run within its gate;
  * the release APK and AAB built, signed with a disposable key, 16 KB aligned;
  * `10.json`'s difference explained: format only, with the same identity hash.

**Why not the alternatives:**
* **Kotlin 2.4.20** gives the same result. 2.4.21 is the later bug-fix release of the same line.
* **Kotlin 2.5.0** also passes. But it adds:
  * a Gradle change (it requires Gradle ≥ 8.14);
  * 16 new compiler warnings;
  * a deprecation that points to AGP 9.

  It is also one month old, and it shows no performance advantage (§8).

**Order:** doing this migration **before M2** reduces later work (§12).

**Integrated plan (§13):**
* **Stage A (this recommendation), before M2:** the minimal security migration.
* **Stage B, after M2 and before M4:** the platform upgrade, separately assessed and approved. It covers AGP 9 and
  Gradle 9, the Compose BOM, AndroidX, DataStore, coroutines, kotlinx-serialization and Room 2.8. It comes before the
  redesigns so that they are built and accepted on the final Compose (roadmap M3, "Why before the redesigns").

## 2. What was run

All branches start from `main` at `b8fdb5f`. **None will be merged, and no pull request exists for them.**

| Branch | Head | What it is |
|---|---|---|
| `spike/m3-baseline` | `21c2425` | Today's toolchain, plus the assessment-only CI job `m3_assessment` and `.github/m3/elf_align.py` (§2.1) |
| `spike/m3-kotlin-2.4.20` | `ba8e152` | Kotlin 2.4.20, KSP 2.3.16, Room 2.7.2, plus the required changes (§9) |
| `spike/m3-kotlin-2.4.21` | `3640407` | Kotlin 2.4.21, KSP 2.3.16, Room 2.7.2, plus the required changes (**recommended**) |
| `spike/m3-kotlin-2.5.0` | `190d043` | Kotlin 2.5.0, KSP 2.3.16, Room 2.7.2, **Gradle 8.14.9**, plus the required changes |
| `spike/m3-kotlin-2.5.0-room-2.8` | `20c9522` | As 2.5.0, with Room 2.8.5 |
| `spike/m3-probe-room-2.6.1` | `9f0d0f9` | Probe: Kotlin 2.4.21 and KSP 2.3.16 with the current Room 2.6.1 |
| `spike/m3-probe-room-2.7-kotlin-2.0.21` | `4ba5045` | Probe: Room 2.7.2 on today's Kotlin 2.0.21 and KSP1, to tell Room's effect from the compiler's. **Green:** 404 unit tests, lint, the schema check, 385/0 on both APIs, primary 18/18 on both |

### 2.1 The assessment-only CI job (never to be merged)

`m3_assessment` runs on each spike branch with Android CI. It:

1. lists the stable versions published on Google Maven and Maven Central (§3);
2. prints the resolved Kotlin Gradle plugin, KSP and AGP, and the release runtime classpath's Kotlin stdlib,
   serialization, coroutines, Room, sqlite and Compose runtime;
3. builds `assembleRelease` and `bundleRelease`, signed with a **disposable key**. The keystore is generated in the
   runner's temporary directory with a random password that is masked in the log, and deleted afterwards;
4. verifies the result:
   * `apksigner verify`;
   * `jarsigner -verify` on the AAB;
   * `zipalign -c -P 16`;
   * each `.so`'s ELF `PT_LOAD` alignment in the APK and the AAB (`elf_align.py`);
   * bundletool's `uncompressNativeLibraries` setting;
   * sizes and the number of dex files.

## 3. Versions available (stable, 2027-01-01, as the CI job read them)

| Artifact | Latest stable versions (most recent last) |
|---|---|
| Kotlin Gradle plugin | 2.3.21, 2.4.0, 2.4.10, **2.4.20, 2.4.21, 2.5.0** (Maven Central dates: 2026-09-07, 2026-10-08, 2026-12-02) |
| KSP Gradle plugin | 2.3.12 … **2.3.16** (KSP2 only; independent of the Kotlin version) |
| Room | 2.6.1, **2.7.0, 2.7.1, 2.7.2**, 2.8.0 … **2.8.5** |
| androidx.sqlite | … 2.5.1, 2.5.2, 2.6.x, 2.7.1 |
| AGP | 9.3.x, 9.4.x, **9.5.0 … 9.5.3** (8.13.2 in use) |
| Gradle | 8.14.9 (the latest 8.14); 9.9.4 |
| Compose BOM | … 2026.11.01, **2026.12.00** |
| Navigation Compose / Lifecycle | 2.10.2 / 2.11.1 |
| DataStore / WorkManager / ProfileInstaller | 1.3.0 / 2.12.0 / 1.4.1 |
| kotlinx-serialization / kotlinx-coroutines | 1.13.0 / 1.11.0 |

## 4. Results

Final heads only. Each earlier failure, and the change it led to, is listed in §9.

| | Baseline (2.0.21) | **2.4.21** | 2.4.20 | 2.5.0 | 2.5.0 + Room 2.8.5 |
|---|---|---|---|---|---|
| **Unit tests, lint, debug build** (the required check) | 404 / 0 failed | **404 / 0** | 404 / 0 | 404 / 0 | 404 / 0 |
| **Room schema regenerated from nothing equals the committed `10.json`** | yes | **yes** (Room 2.7 format, §7) | yes (§7) | yes (§7) | yes (§7) |
| **Instrumented, API 26** | 385 / 0 failed / 4 skipped | **385 / 0 / 4** | 385 / 0 / 4 | 385 / 0 / 4 | **22 failed** (§6.3) |
| **Instrumented, API 36** | 385 / 0 / 2 | **385 / 0 / 2** | 385 / 0 / 2 | 385 / 0 / 2 | **22 failed** |
| **Primary benchmark gates** (18 runs per API) | 18/18 and 18/18 | **18/18 and 18/18** | 18/18 and 18/18 | 18/18 and 18/18 | did not run |
| **In-app benchmark** (X-2, complementary: runs beyond 600 ms, API 26 / API 36; sample 1, then sample 2) | 0/9, 0/9; then **3/9, 2/9** | 1/9, 0/9; then 3/9, 0/9 | 2/9, 1/9; then 0/9, 0/9 | 3/9, 0/9; then 2/9, 2/9 | — |
| **Release APK and AAB, signed with a disposable key** | built; APK "Verifies" (v2); AAB "jar verified." | **same** | same | same | same |
| **16 KB** (`zipalign -P 16`; 64-bit `.so` `PT_LOAD` 0x4000; `PAGE_ALIGNMENT_16K`) | "Verification successful"; all 64-bit 0x4000 | **same** | same | same | same |
| **Sizes: APK / AAB (bytes)** | 66,879,430 / 35,374,271 | 66,954,742 / 35,488,270 | 66,954,742 / 35,488,257 | 66,954,774 / 35,501,246 | — |
| **Resolved Kotlin Gradle plugin** | 2.0.21 (**alert #55 applies**) | **2.4.21 (fixed)** | 2.4.20 (fixed) | 2.5.0 (fixed) | 2.5.0 (fixed) |
| **Compiler warnings (main + test)** | 4 | 8 | 8 | 24 | — |
| **Kotlin Gradle plugin notices** | — | Gradle 8.13 deprecated; 2.5.0 will need ≥ 8.14.4 | same | `kotlin-android` plugin not needed from AGP 9 | same |

**Notes on the table:**
* The 32-bit ML Kit libraries (`armeabi-v7a`, `x86` `libtranslate_jni.so`) stay at 4 KB (0x1000) on every branch,
  baseline included. This is unchanged and is the recorded maintainer decision (`SDK36_VALIDATION.md` §3: the 16 KB
  requirement concerns 64-bit devices).
* There is one dex file on every branch.
* The AAB's size varies by a few bytes between builds: its jar signature uses a new disposable key each time.

**Runs:**

| Branch | Android CI | Instrumented |
|---|---|---|
| Baseline | 53176104353 (`81e2f86`), 53176924743 (`21c2425`) | 53176106507 (`81e2f86`) |
| 2.4.21 | 53179156700 | 53179159174 |
| 2.4.20 | 53179165786 | 53179168372 |
| 2.5.0 | 53179175901 | 53179178587 |
| 2.5.0 + Room 2.8.5 | 53179184917 | 53179187464 |
| Sample 2 (same commits) | — | baseline 53183190410, 2.4.20 53183192496, 2.4.21 53183194359, 2.5.0 53183196355 |
| Room 2.7.2 on Kotlin 2.0.21 (probe) | 53183186011 | 53183188330 |

In sample 2, every instrumented job was again 385 tests with 0 failed and primary 18/18 on both APIs. Two API 36 jobs
(the 2.4.20 and Room probe runs) ran on image 20261214.36.1.

## 5. Compatibility matrix

| | Kotlin 2.4.20 / 2.4.21 | Kotlin 2.5.0 |
|---|---|---|
| **AGP 8.13.2** | works (CI green) | works (CI green). Notice: the `kotlin-android` plugin is no longer needed from AGP 9 |
| **Gradle 8.13** | works. Notice: deprecated by the Kotlin Gradle plugin; Kotlin 2.5.0 will need ≥ 8.14.4 | **refused**: "The applied Kotlin Gradle is not compatible with the used Gradle version (Gradle 8.13) … at least Gradle 8.14" |
| **Gradle 8.14.9** | not tried (not needed) | works (CI green) |
| **JDK 17** | works | works |
| **KSP** | 2.3.16 works. KSP1 (`2.0.21-1.0.28`) is tied to Kotlin 2.0.21; KSP2 is the only option | same |
| **Compose compiler** | follows Kotlin (`org.jetbrains.kotlin.plugin.compose` 2.4.x). Compose runtime 1.7.3 unchanged; all UI tests pass | same |
| **Room 2.6.1** | **fails** with KSP2: `e: [ksp] java.lang.IllegalStateException: unexpected jvm signature V` in `kspDebugKotlin` (probe `9f0d0f9`) | not tried (same KSP) |
| **Room 2.7.2** | works. `10.json` is written in Room 2.7's format (§7). Room 2.7.2 also works on today's Kotlin 2.0.21 with KSP1 (probe `4ba5045`) | works |
| **Room 2.8.5** | not tried | builds; **22 instrumented tests fail** until kotlinx-serialization is upgraded (§6.3) |
| **kotlinx-serialization 1.7.3** (runtime; the plugin follows Kotlin) | works; backup, identity and compatibility unit tests pass | works |
| **kotlinx-coroutines 1.8.1** | works | works |
| **DataStore 1.1.1, WorkManager 2.9.1, Lifecycle 2.8.6, Navigation 2.8.3** | work (unchanged, tests pass) | work |
| **ML Kit Translate 17.0.3** | works; native libraries unchanged | works |
| **compileSdk 36, targetSdk 36** | work | work |
| **minSdk 26** | works: the API 26 suite and its benchmarks pass | works |

**Also checked:**
* **The `kotlinOptions` DSL:** `android { kotlinOptions { jvmTarget = "17" } }` is an error from Kotlin 2.2. It becomes
  `kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }`, with the same JVM target.
* **Annotation processing:** KSP only (Room); no KAPT.
* **Warnings-as-errors:** not enabled.

## 6. Security

### 6.1 Alert #55 (GHSA-r937-wjx7-w2jp, CVE-2026-53914)

* **The alert:** open, medium (CVSS 6.7, `AV:L/AC:H/PR:H/UI:N/S:C`, CWE-502).
  * It concerns unsafe deserialization of the Kotlin build cache's metadata, on build machines only.
  * Package `org.jetbrains.kotlin:kotlin-gradle-plugin`; manifest `settings.gradle.kts`; vulnerable below
    2.4.20-Beta1.
* **Remediation verified on the spike branches:** every candidate resolves the plugin at ≥ 2.4.20 (§4, "Resolved
  Kotlin Gradle plugin").
* **When the alert closes:** GitHub reads alerts from the default branch only. It closes when the migration is on
  `main` and the dependency graph is resubmitted, as happened for the 63 alerts in `INFRASTRUCTURE_CLOSURE.md` §2.
  It cannot be verified closed before then, and it stays open, never dismissed (owner, 2027-01-01).
* **Exception E-1** (`DEPENDENCY_POLICY.md` §2-bis) ends on that merge. Re-enabling the local build cache
  (`org.gradle.caching`) is then allowed, but it is the owner's decision (§14).

### 6.2 Other alerts

Alert #55 is the only open Dependabot alert (the REST API, 2027-01-01). The candidates add Room 2.7.2 and
androidx.sqlite 2.5.1 to the application. The migration PR's dependency review will check them; no advisory is known
to this assessment.

### 6.3 Room 2.8.5 (not recommended now)

22 instrumented tests fail on both APIs:
* 12 `Migration9To10Test`;
* 4 `MigrationRepairRecordTest`;
* 4 `MigrationSafetyExperimentsTest`;
* 2 `SchemaBaselineTest`.

The error in each is `java.lang.AbstractMethodError: abstract method "kotlinx.serialization.KSerializer[]
kotlinx.serialization.internal.GeneratedSerializer.typeParametersSerializers()"`.

The test APK runs kotlinx-serialization 1.7.3, the application's version. Room 2.8's schema-reading classes call an
interface method that 1.7.3 does not provide as a default. This inference is from the error; Room 2.8.5's POM could not
be read here.

Room 2.8 therefore needs a kotlinx-serialization upgrade together with it. That is a further runtime library change,
not needed for alert #55. It belongs in Stage B. Dependabot PR #21 (Room 2.8.5) passed only the unit workflow, which
does not run these tests.

## 7. The schema file `10.json`

* **The result:** Room 2.7 writes `10.json` without its default values: `"notNull": false`, `"foreignKeys": []` and
  `"views": []` are omitted. Regenerated from nothing on CI, the file differs from the committed one only by those omissions
  and the commas they leave (39 changed lines in the diff).
* **SHA-256:** committed `a81bac54…91fd`; Room 2.7's `8fa84975…8d4f`.
* **What is identical:**
  * the **identity hash**, `734d51ef5a82612fcfe6c1ba8fd5cb9a`;
  * every table's `createSql`;
  * the setup queries;
  * with the omitted defaults restored, the whole document.
* **Consequences:** there is no schema change and no migration. Databases written by either version are expected to
  open with the other, because both store version 10 and the same hash in `room_master_table`. The rollback rehearsal
  verifies this (§11).
* **On the candidates:** the committed `10.json` is replaced by the file CI generated. The existing CI check (committed
  equals regenerated from nothing) passes.
* **The historical files** `1.json`–`9.json` are read by `HistoricalSchemas` with `optBoolean("notNull", false)`, so
  either format reads the same. The historical export workflow uses each commit's own toolchain and is not affected.

## 8. Performance

**The gates are unchanged.** Every primary run on every branch, in both samples, is within its gate (§4). The
numbers below are the *margins*: how close the runs came.

### 8.1 The Baseline Profile must be regenerated

The profile generated on API 36 was rebuilt from each job's log (printed gzip and base64; SHA-256 matches the printed
one). It was then compared with the committed `app/src/main/baseline-prof.txt` (30,880 rules).

| | Lines only in the committed profile | Lines only in the new profile |
|---|---|---|
| Baseline (same code: the normal drift between runs) | 833 | 883 |
| 2.4.20 | 2,768 | 3,112 |
| 2.4.21 | 4,111 | 5,482 (1,332 of them from ML Kit and OkHttp activity during that run) |
| 2.5.0 | 2,206 | 2,601 |

The additional differences have two causes:
* **Room 2.7's generated DAO code.** It binds through `androidx.sqlite.SQLiteStatement` instead of
  `SupportSQLiteStatement`, and its `CardDao_Impl$N` classes are different. About 430 new `androidx.room` lines appear,
  and about 200 of the DAOs' committed lines no longer exist.
* **The new compiler's names** for lambdas, `ComposableSingletons` and synthetic classes.

On the candidates, the benchmarks' "baseline-profile" state therefore ran with a partly stale profile. **The migration
regenerates and commits the profile** (a non-functional file; §9, step 6). The measurements are then repeated.

### 8.2 Margins, in two samples per branch

Each cell gives the slowest run of that benchmark in each sample (sample 1 / sample 2, in ms). Each sample is one
instrumented job on the same commit, and the app code is identical between samples.
* **Primary (gated, 600 ms):** the first-run rows.
* **In-app (X-2):** complementary, not gating.

**API 26:**

| Benchmark (state) | Baseline | Room 2.7 on 2.0.21 | 2.4.20 | **2.4.21** | 2.5.0 |
|---|---|---|---|---|---|
| List, collapsed 250 rows, first run (uncompiled) | 348 / 500 | 525 | 413 / 348 | **428 / 489** | 496 / 450 |
| List, all 5,000 rows, first run (uncompiled) | 116 / 126 | 137 | 144 / 117 | 138 / 134 | 130 / 169 |
| Focused view, expanded, first run (uncompiled) | 102 / 122 | 139 | 124 / 98 | 123 / 132 | 156 / 132 |
| List, collapsed, first run (Baseline Profile) | 156 / 204 | 206 | 185 / 147 | 168 / 185 | 236 / 180 |
| List, collapsed, first run (full AOT) | 156 / 220 | 232 | 208 / 169 | 190 / 221 | 225 / 198 |
| In-app Home → Decks, first opening (uncompiled; X-2) | 502 / 762 | 927 | 701 / 525 | 633 / 887 | 779 / 646 |
| In-app Home → Decks, first opening (Baseline Profile; X-2) | 275 / 337 | 383 | 396 / 319 | 334 / 396 | 424 / 367 |

**API 36:**

| Benchmark (state) | Baseline | Room 2.7 on 2.0.21 | 2.4.20 | **2.4.21** | 2.5.0 |
|---|---|---|---|---|---|
| List, collapsed 250 rows, first run (uncompiled) | 240 / 282 | 207 | 291 / 206 | **197 / 272** | 229 / 297 |
| List, collapsed, first run (Baseline Profile) | 280 / 306 | 204 | 278 / 221 | 200 / 286 | 250 / 280 |
| List, collapsed, first run (full AOT) | 254 / 297 | 215 | 315 / 237 | 214 / 285 | 276 / 271 |
| In-app Home → Decks, first opening (uncompiled; X-2) | 504 / 650 | 444 | 633 / 461 | 431 / 554 | 586 / 598 |

**What this shows:**
* **The candidates' slowest runs lie within the baseline's own range.** The closest gated benchmark is API 26's
  uncompiled first run of the collapsed list. It ran 348 and 500 ms on the unchanged baseline, and at most 489 ms on
  2.4.21 and 496 ms on 2.5.0.
* **Sample 1 alone suggested an increase.** The candidates had 413–496 ms against the baseline's 348 ms. The
  baseline's second sample, on the same code, reached 500 ms. With two samples, **no effect of the toolchain can be
  shown. A small effect, of tens of milliseconds, cannot be excluded.**
* **The breakdown does not point to one component.** Over the six API 26 runs per branch, the medians of the first
  run were:
  * presentation: 135 ms on the baseline, 145–164 ms on the candidates;
  * the deck-stats query: 33 ms on the baseline; 33, 47 and 42 ms on 2.4.20, 2.4.21 and 2.5.0;
  * main-thread CPU: 228 ms on the baseline, 196–246 ms on the candidates.

  The differences go both ways between 2.4.20 and 2.4.21, which have the same code generation.
* **The margin is about 100 ms today, with or without the migration.** This is the pre-existing risk recorded at
  `e21cc16`: unchanged code ran 632–698 ms on one runner. The migration neither creates it nor relaxes anything.
* **The in-app benchmark (X-2) varies as before:** the baseline was 0/9 in one sample and 3/9 in the other, on the
  same code.
* **On API 36, no difference is visible.**
* **For the migration PR:** the benchmarks are measured on its final head with the regenerated profile. Any primary
  gate failure is investigated as option A requires, never rerun to get a green result.

## 9. Required changes, and the failures that found them

| # | Change | Found by | Files |
|---|---|---|---|
| 1 | `kotlin`, `ksp`, `room` versions | — | `gradle/libs.versions.toml` |
| 2 | `kotlinOptions` → `kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }` | the Kotlin ≥ 2.2 DSL error (known beforehand) | `app/build.gradle.kts` |
| 3 | **Room ≥ 2.7** | probe `9f0d0f9`: Room 2.6.1 fails with KSP2 (`unexpected jvm signature V`) | (in 1) |
| 4 | `10.json` in Room 2.7's format (identity hash unchanged, §7) | run 53176926720: "the committed 10.json differs from the schema Room generates from nothing" | `app/schemas/…/10.json` |
| 5 | An explicit `List<Any?>` in a test helper | run 53177947801, `compileDebugAndroidTestKotlin`: "Type argument for reified type parameter 'T' was inferred to the intersection of ['Comparable<*>?' & 'Serializable?']" (an error from 2.4) | `app/src/androidTest/…/migration/HistoricalSchemas.kt` (test code only) |
| 6 | The Baseline Profile regenerated (§8.1) | the profile comparison | `app/src/main/baseline-prof.txt` |
| 7 | 2.5.0 only: Gradle ≥ 8.14 | run 53176928796: "Please update the Gradle version to at least Gradle 8.14" | `gradle/wrapper/gradle-wrapper.properties` |

**There is no production code change.** No Kotlin source under `app/src/main` is changed on any candidate.

**The new warnings do not block the build** (warnings-as-errors is off):
* Kotlin 2.4: `FsrsScheduler.kt`'s always-non-null elvis, and three unnecessary `!!` in two tests.
* Kotlin 2.5.0 only: 14 "unused return value of `runCatching`" warnings in production code, and 2 "unused return value
  of `next`" warnings in a test.

## 10. Risks

| Risk | Likelihood / impact | Mitigation |
|---|---|---|
| **Benchmark margins on API 26** (first runs, uncompiled; about 100 ms today) | no toolchain effect shown in two samples, but a small one cannot be excluded (§8.2) | The gates are kept. The profile is regenerated. The benchmarks are measured on the PR's final head. Any gate failure is investigated, never rerun for green. |
| **Room 2.7's new runtime paths** (generated Kotlin DAO code, the androidx.sqlite driver API, changed coroutine dispatch and invalidation) change the **timing** of writes and observation | low probability; medium impact (races such as `DecksStaleDatasetTest`) | The whole suite passes, including the transaction, migration, stale-dataset and concurrency tests. The stale-dataset tests are run 10 + 10 times per API on the PR (as in B2.4e), and the intermittent assertion is fixed at its cause (roadmap M3). |
| **Stricter compiler inference** (found once, in test code) | low; a compile error, not a runtime change | Found by CI. The whole build compiles. |
| **The serialization plugin** changes with Kotlin, and backups depend on it | low; high impact | The 404 unit tests pass, including the backup identity, historical backup shapes, Lexico compatibility, hostile-file and import limits tests. Restore tests pass on both APIs. |
| **The Gradle deprecation** (Kotlin 2.5 needs ≥ 8.14.4) | certain, later | Stage B |
| **Emulator variance** | known: `e21cc16` missed a gate on code that passes elsewhere | Nothing relaxed (option A stands) |
| **Downgrade compatibility** of the database file, for rollback | low (same version 10 and identity hash) | The rollback rehearsal on an emulator (§11) |

## 11. Rollback strategy

1. **The code:** the migration is one squash merge. Reverting it restores Kotlin 2.0.21, KSP1 and Room 2.6.1 exactly,
   with the committed `10.json` and Baseline Profile. CI then runs on the revert as on any commit.
2. **The data:**
   * The schema is unchanged: version 10, identity hash `734d51ef…`. A database written by the Room 2.7 build opens with
     Room 2.6.1 without a migration.
   * Backups use the same runtime format.
   * **This is rehearsed before merge, on an emulator only.** Install the candidate debug build, create data (a
     backup, reviews, nested decks), then install the current `main` build over it with `adb install -r -d`. The data
     must open and read unchanged; then go forward again.
   * **Never on the owner's phone:** there, installs are `adb install -r` updates only, and downgrades are forbidden.
3. **For installed users:** a rollback is shipped as a new build with the reverted toolchain and a higher
   `versionCode`. It is never a downgrade.
4. **Security, if reverted:** alert #55 would apply again, with exception E-1's mitigations (build cache off)
   restored until the owner decides.

## 12. Should M3 come before M2?

**Recommendation: yes**, for Stage A. The reasons:

* **M2 is measured and accepted once.** M2's acceptance re-runs the B2.4 targets and gates, with deep chains expanded
  and on the large datasets, plus a device acceptance. The toolchain changes the generated code, so the Baseline Profile must be
  regenerated and every benchmark measured again (§8). So M2 accepted on Kotlin 2.0.21 would need its benchmarks, profile and device pass
  repeated after the migration.
* **M2's new transactional code is written on its final Room.** Merge and Group Decks is atomic, with stale-preview
  protection and checksum-verified identities. Room 2.7 changes exactly the layer it relies on (transactions,
  invalidation, the driver). Building it on Room 2.6.1 and then switching would re-open its guarantees for
  re-verification.
* **The migration's own regression pass is smaller before M2.** After M2, it would also cover merge, group,
  study-this-deck and the search actions.
* **The security exception ends sooner.** E-1 expires on 2027-03-31. M2 is large, and Stage A now closes alert #55
  well before then.
* **The cost is small.** The change is prepared, with four files, and CI is green. What remains is the
  `DecksStaleDatasetTest` fix, the Baseline Profile, the rollback rehearsal and one device regression pass.

**It changes the approved order** (roadmap §7: M3 "runs after M2 and before M4"). Moving Stage A ahead of M2 needs the
owner's decision. Stage B stays where the roadmap places M3: after M2, before M4.

## 13. Integrated migration plan

### Stage A: the security migration (this recommendation; before M2)

Each step needs the approval noted:

1. **The owner approves this assessment and Stage A.**
2. **Branch** `feat/m3-toolchain-kotlin-2.4.21` from `main`. Its commits:
   1. versions and the `compilerOptions` DSL (§9, 1–3);
   2. `10.json` in Room 2.7's format (§9, 4);
   3. the test helper's explicit type (§9, 5);
   4. **`DecksStaleDatasetTest` fixed at its cause.** The known race is in a B2.4d search assertion read a moment
      after the state that showed it (B2.4 report §5). No assertion is relaxed. The two stale-dataset tests are run
      10 + 10 times per API;
   5. the Baseline Profile regenerated on API 36 (workflow dispatch) and committed;
   6. the documents:
      * this report;
      * `DEPENDENCY_POLICY.md` (E-1's end);
      * `SECURITY_ASSESSMENT.md` §5.3;
      * `INFRASTRUCTURE_CLOSURE.md` §5;
      * the roadmap.
3. **CI on the final head:**
   * the required check;
   * instrumented tests on API 26 and API 36, with the benchmarks (dispatch);
   * the release APK and AAB checks, run once through a verification branch (the PR head plus the assessment-only
     job, never merged);
   * the results compared with §4: identical test outcomes, every gate met.
4. **The rollback rehearsal** on an emulator (§11).
5. **The device regression pass on the owner's phone**, as an in-place update (`adb install -r`). It checks that the
   certificates match, the owner's data is intact, and there is no crash, ANR or migration error. A checklist is
   provided.
6. **Merge** with the owner's approval.
7. **After the merge:**
   * verify `main`'s CI;
   * verify that **alert #55 closes**;
   * end E-1;
   * the owner decides whether the local build cache is re-enabled.

**Alternative, not recommended:** Room 2.7.2 first, on today's Kotlin (the probe shows it works), then Kotlin in a
second PR. Each step could then be reverted alone, but it costs two device regression passes, and alert #55 stays
open until the second PR. One PR with separate commits keeps the same reviewability.

### Stage B: the platform upgrade (after M2, before M4; a separate assessment and approval)

* **The upgrade:**
  * AGP 9.x with Gradle 9.x (built-in Kotlin, the `kotlin-android` plugin removed);
  * the Compose BOM (2026.12.00 is current), with its UI behaviour review;
  * Lifecycle, Navigation and Activity;
  * DataStore (#22), coroutines (#20), kotlinx-serialization, then Room 2.8 (#21);
  * the lines of `gradle/security-constraints.txt` removed as the toolchain resolves patched versions.
* **When:** its spike can run while M2 is reviewed. Its migration lands before M4, so that the redesigns are built and
  accepted on the final Compose.
* **targetSdk 37:** expected by Google Play in about August 2027 (not verified). It is a separate step after Stage B.

## 14. Decisions requested from the owner

1. **Approve the recommended combination** for Stage A: Kotlin 2.4.21, KSP 2.3.16, Room 2.7.2, everything else
   unchanged.
2. **Approve Stage A before M2**, changing roadmap §7's order, or keep M3 after M2.
3. **Approve the `10.json` format change** (§7). No schema change, same identity hash.
4. **After the merge, the local build cache:** re-enable it (`org.gradle.caching=true`, as before E-1) or keep it off.
5. **Stage B:** approve its assessment (spike branch) to run alongside M2.

## 15. Limitations (not verified here)

* **No phone was used.** All device results are from CI emulators.
* **UI screenshots were captured but not viewed.** The artifacts could not be downloaded here (storage host blocked).
  They are on the runs above for 14 days. The UI tests' assertions pass.
* **No Google Maven page** could be read from this session. Versions were read by the CI job.
* **The Room 2.8 cause** is inferred from the error (§6.3).
* **The AAB was checked, but not installed.** Installs are debug builds on CI emulators.
* **Alert #55's closure** can only be verified after a merge to `main` (§6.1).

## 16. The owner's decisions (2027-01-01)

1. **Approved:** Kotlin 2.4.21, KSP 2.3.16 and Room 2.7.2, everything else unchanged.
2. **Approved: the migration before M2.** M3 is split into two explicitly documented stages (roadmap §5, M3):
   * **M3a:** this approved minimal security and toolchain migration, strictly scoped, with no unrelated dependency
     upgrades;
   * **M3b:** a separate assessment of the broader AGP, Gradle, Compose and AndroidX modernization, after M2 and
     before M4.
3. **Approved: the `10.json` format change** (§7, recommendation a). The existing strict schema verification is kept.
   Database identity and SQL equivalence are verified, and every historical migration test and the emulator rollback
   rehearsal are run.
4. **The local Gradle build cache stays disabled throughout M3a** (§14, recommendation a). A separate one-line PR
   re-enables it, only after alert #55 is verified closed on `main`.
5. **M3a's acceptance:**
   * the Baseline Profile regenerated, and performance verified with it;
   * database identity, SQL schema and historical migration compatibility confirmed;
   * the rollback rehearsed on an isolated emulator, never by downgrading the owner's phone;
   * every existing unit and instrumented test, the release artifact checks, signing and 16 KB alignment verified;
   * every performance threshold unchanged;
   * the previously uninspected UI screenshots verified;
   * one consolidated, targeted device-acceptance package with an in-place installation and data-preservation
     safeguards;
   * alert #55 kept open until the remediation on `main` is verified.
6. **The assessment branches and their results are preserved.** M3a is not merged without the owner's final device
   acceptance and explicit approval. M2 stays pending until M3a is complete.
