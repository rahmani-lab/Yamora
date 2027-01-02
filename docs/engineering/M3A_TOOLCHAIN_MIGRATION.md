# M3a: the minimal security and toolchain migration

**Status (2027-01-02): complete.**
* **Device acceptance:** passed (owner, 2027-01-02, acceptance commit `caf6e51`).
* **Merged:** PR #77, as `456ed63`, after its final head `4e46244` was green. Its production code is identical to the
  accepted commit's.
* **`main`'s CI on `456ed63`:** green (§12).
* **Alert #55:** fixed by the remediation, not dismissed.
* **Exception E-1:** closed, with the local build cache re-enabled in the separate PR #78.
* **Next:** M2 stays pending until its design proposal is approved. M3b stays pending until after M2.

**The decisions it implements (owner, 2027-01-01)** are recorded in `docs/maintenance/TOOLCHAIN_MIGRATION_ASSESSMENT.md`
§16:
* Kotlin 2.4.21, KSP 2.3.16 and Room 2.7.2, before M2;
* M3 split into M3a and M3b;
* Room 2.7's `10.json` format accepted;
* the build cache kept off throughout M3a.

## 1. What changed

| Commit | Change | Files |
|---|---|---|
| `762471f` | Kotlin 2.4.21, KSP 2.3.16, Room 2.7.2; `kotlinOptions` becomes `kotlin { compilerOptions { jvmTarget } }` (JVM 17, as before) | `gradle/libs.versions.toml`, `app/build.gradle.kts` |
| `8d59821` | `10.json` as Room 2.7 writes it: default values omitted; the same identity hash and SQL (§4) | `app/schemas/…/10.json` |
| `3781859` | A test helper's value list gets an explicit type (a Kotlin 2.4 error) | `app/src/androidTest/…/migration/HistoricalSchemas.kt` |
| `4c10539` | The owner's decisions recorded; M3 split into M3a and M3b | documents |
| `fb6eaf9`, `d42d168` | `DecksStaleDatasetTest`'s intermittent failure fixed at its cause (§3). `d42d168` replaces `fb6eaf9`'s first, partial fix | `app/src/main/…/ui/decks/DecksViewModel.kt`, `app/src/androidTest/…/ui/decks/DecksStaleDatasetTest.kt` |
| `54bf385` | The Baseline Profile regenerated from M3a's code (§5) | `app/src/main/baseline-prof.txt` |

**Nothing else changed:**
* AGP 8.13.2, Gradle 8.13, JDK 17, the Compose BOM 2024.09.03 and every other library are as before;
* compileSdk and targetSdk 36, minSdk 26;
* `gradle.properties` is unchanged: the build cache stays off (exception E-1);
* no CI workflow is changed on this branch.

**Production code:** two files change, `DecksViewModel.kt` (the fix) and `baseline-prof.txt`.

**Resolved on CI** (the release runtime classpath):
* `kotlin-gradle-plugin` 2.4.21 and `kotlin-stdlib` 2.4.21;
* KSP 2.3.16;
* Room 2.7.2 with androidx.sqlite 2.5.1;
* unchanged: Compose runtime 1.7.3, kotlinx-serialization 1.7.3, kotlinx-coroutines 1.8.1.

## 2. The acceptance criteria (owner, 2027-01-01)

| # | Criterion | Result | Evidence |
|---|---|---|---|
| 1 | Baseline Profile regenerated; performance verified with it | **Met** | §5; run 53228829382 |
| 2 | Database identity, SQL schema and historical migration compatibility | **Met** | §4; runs 53228827402, 53228829382, 53228846962 |
| 3 | Rollback rehearsed on an isolated emulator, never on the owner's phone | **Met** (API 26 and API 36) | §4.3; run 53228846962 |
| 4 | Every unit and instrumented test, release artifacts, signing, 16 KB | **Met** | §6; runs 53228827402, 53228829382, 53228848931 |
| 5 | Every performance threshold unchanged | **Met**: no target, gate or exception was changed; every primary run passed | §5 |
| 6 | The previously uninspected screenshots verified | **Met** (see §7 for API 26's dialog dimming) | §7; runs 53228846962 and the control |
| 7 | One consolidated, targeted device-acceptance package, in-place install, data safeguards | **Met**: passed on the phone (owner, 2027-01-02) | §9 |
| 8 | Alert #55 open until the remediation on `main` is verified | **Kept open** | §8 |

## 3. `DecksStaleDatasetTest`: the cause and the fix

### 3.1 The symptom

The final check of `afterAnUndoTheReplacedDecksNeverOpen` failed once in the B2.4e runs (B2.4 report §5). The check
was `canOpenSearchResult(10)` on the state as it was a moment after the restored data's search results were shown.

### 3.2 The evidence

A diagnostic polled the current state every 0.2 ms for 3 s after the results were shown, and recorded every emitted
state with its search input and settled epoch. It ran on `verify/m3a-stale-diag`, never merged; run 53210883213, API
36, 20 runs each of `main`'s toolchain and M3a's.
* **The unopenable state:** it found states in which the result could not be opened in **9 of 20 runs on `main`'s
  toolchain and 6 of 20 on M3a's**. Each lasted 1–3 polls, which is why the single original check rarely caught one.
* **The recorded sequence:**
  1. the results are shown (`open10=true`);
  2. a state follows without search (`search=null`) while the search input is open for the current dataset;
  3. the results return, about 0.3 ms later.
* **Conclusion:** the race is in `DecksViewModel`, and it predates M3a.

### 3.3 The cause

`searchResults` combines the search input with two values derived from it: the debounced query (`settledQuery`) and
the index (`searchIndex`). Each derived value observes the input on its own, and each can lag behind the combine's own
view of it.

The test's stale window produces exactly that case:
1. the search opened on the replaced dataset closes itself;
2. it is reopened at once;
3. "book" is typed.

The lagging values then spoil the reopened search in two ways:
* **A late "closed" from the index flow** can arrive after the reopened search's results were computed, and takes
  them away. This is what the diagnostic recorded.
* **The debounced query can still hold "book" from the closed search.** Results are then built before the reopened
  search's own `""` and "book" arrive, and are taken back by them.

On the screen this is a flicker of about a millisecond. A tap on a result in that instant is ignored (the screen checks
a tap against its latest state).

### 3.4 The fix (`d42d168`)

* Each opening of search mode is a **session**. The debounced query and the index carry the session they were computed
  for.
* `searchResults` uses a query or an index only if it belongs to the current session; one of an earlier session counts
  as not there yet.
* Within each flow the values keep their order, so no value of an earlier session can arrive after the current
  session's and take its results back.
* Typing, the debounce, paging, the lazy index (S-4) and every dataset and workspace check are unchanged.

`fb6eaf9` had fixed only the index path. The A/B runs below showed it was partial, and `d42d168` replaces it.

### 3.5 The test

Every existing assertion is kept. One is added: **once the result is shown, it stays openable in every state the screen
receives in the next second.**

### 3.6 Before and after

`DecksStaleDatasetTest`'s two stale-window tests with the added check, repeated on an emulator. **A** is `main`'s
toolchain and `main`'s `DecksViewModel`; **B** is M3a.

| | A, API 26 | A, API 36 | B, API 26 | B, API 36 |
|---|---|---|---|---|
| `fb6eaf9` (index only; run 53215604731, 20 runs each) | 2 failed | 8 failed | **1 failed** (the debounced query) | 0 failed |
| `d42d168` (sessions; run 53222050483, 30 runs each) | 4 failed | 3 failed | **0 failed** | **0 failed** |

On M3a's final code, no run failed out of 120 test executions. The full suite passes on both APIs (§6).

## 4. The database

### 4.1 Identity and the schema file

Room 2.7 writes `10.json` without default values (`"notNull": false`, `"foreignKeys": []`, `"views": []`).
* **Unchanged:**
  * the identity hash, `734d51ef5a82612fcfe6c1ba8fd5cb9a`;
  * every `createSql`;
  * the setup queries;
  * the whole document, once the defaults are restored (assessment §7).
* **The strict check is kept.** CI's check that the committed file equals the one Room generates from nothing passes.
* **`SchemaBaselineTest`** opens a database created from the committed JSON with the app's Room and compares the
  stored identity hash. It passes on both APIs.

### 4.2 The SQL the app creates

This comparison ran on an isolated emulator, through the app's own database builder on the real database file
(`RollbackRehearsal.dumpSchema`, a verification-only test). It compares a database created fresh by `main`'s build
(Room 2.6.1) with one created fresh by M3a's (Room 2.7.2).

Every `sqlite_master` row (34 lines: tables, indices, triggers, with their SQL), the identity row in `room_master_table`
and `user_version` are **identical**, on API 26 and on API 36.

### 4.3 The rollback rehearsal (isolated emulator; API 26 and API 36)

On the real database file, through the app's repositories:
1. `main`'s build restores the B2.4d acceptance dataset (2 workspaces, 281 decks, 318 cards, 41 reviews). It then
   writes a deck, a card and a review, and saves a SHA-256 digest of every table.
2. M3a's build is installed over it (`adb install -r`). Every table equals the digest. It writes more, and saves a new
   digest.
3. `main`'s build is installed back over it (`adb install -r -d`, on the emulator only). It opens with Room 2.6.1, and
   every table equals M3a's digest. It writes more.
4. M3a's build again: every table equals.

All 13 tables were equal at each step. The schema after the update and after the rollback was identical to a fresh
database's.

**Result: passed on both APIs** (run 53228846962). **The owner's phone is never downgraded:** its acceptance is an
`adb install -r` update only (§9).

### 4.4 Historical migrations

Every historical migration test passes on both APIs with Room 2.7.2:
* `HistoricalMigrationChainTest`;
* `Migration9To10Test`;
* `MigrationRepairRecordTest`;
* `MigrationSafetyExperimentsTest`;
* `HistoricalBackupShapesTest` (unit).

In them, every historical schema migrates to v10, repairs are recorded, failures leave the database unchanged, and
Room's validator accepts the result against `10.json`. `HistoricalSchemas` reads `1.json`–`9.json` either way; those
files are unchanged.

## 5. Performance, with the regenerated profile

### 5.1 The profile

It was generated from M3a's final code `d42d168`, on the API 36 emulator (run 53222055538). The SHA-256 printed by CI
is `c3c6f29f…`, and the file has 31,549 rules, 4,712 of them Yamora's own.
* **Why it was needed:** the old profile no longer matched the code. Room 2.7 generates its DAOs differently, and the
  compiler names lambdas and `ComposableSingletons` differently.
* **Re-generated on `54bf385`**, it differs from the committed one mainly in third-party background work, which varies
  between runs:
  * ML Kit and Play services: 1,583 lines only in the committed profile, 2,428 only in the new one;
  * OkHttp: 229 and 314;
  * Yamora's own code: 796 and 1,063 lines, of which 780 differ only in their hotness flags;
  * Room's rules now match (2 and 4).

### 5.2 Results on `54bf385`

**Gates and targets:** unchanged. **Primary runs:** 18 of 18 within the gate on each API. **In-app benchmark (X-2):**
0 of 9 beyond the gate on each API.

The slowest run per benchmark, in ms, against the baseline's two samples from the assessment (the same gate, 600 ms):

| Benchmark (state) | API 26: baseline | API 26: **M3a** | API 36: baseline | API 36: **M3a** |
|---|---|---|---|---|
| List, collapsed, first run (uncompiled) | 348 / 500 | **354** | 240 / 282 | **201** |
| List, all 5,000, first run (uncompiled) | 116 / 126 | **102** | 97 / 141 | **76** |
| Focused view, first run (uncompiled) | 102 / 122 | **126** | 96 / 126 | **77** |
| List, collapsed, first run (Baseline Profile) | 156 / 204 | **172** | 280 / 306 | **170** |
| Focused view, first run (Baseline Profile) | 77 / 84 | **78** | 96 / 113 | **76** |
| List, collapsed, first run (full AOT) | 156 / 220 | **158** | 254 / 297 | **182** |
| In-app Home → Decks, first (uncompiled; X-2) | 502 / 762 | **581** | 504 / 650 | **418** |
| In-app Home → Decks, first (Baseline Profile; X-2) | 275 / 337 | **242** | 484 / 538 | **362** |

**What this shows:**
* Every M3a value lies within or below the baseline's own range.
* The closest gated value is the same as before the migration: API 26's uncompiled first run of the collapsed list,
  354 ms. The margin is as before, and the migration neither creates that risk nor relaxes anything.

## 6. Tests, release artifacts, signing and 16 KB

**Tests** (runs 53228827402 and 53228829382, on `54bf385`):
* **Unit tests, lint and the debug build:** 404 tests, 0 failed. The Room schema check passes.
* **Instrumented, API 26:** 385 tests, 0 failed, 4 skipped (as on `main`).
* **Instrumented, API 36:** 385 tests, 0 failed, 2 skipped (as on `main`).

**Release artifacts** (run 53228848931; the assessment's job on `verify/m3a-checks2`, never merged):
* `assembleRelease` and `bundleRelease`, signed with a disposable key generated and deleted in the runner;
* the APK "Verifies" (APK Signature Scheme v2), and the AAB reports "jar verified.";
* 16 KB:
  * `zipalign -c -P 16`: "Verification successful";
  * every 64-bit `.so` has `PT_LOAD` alignment 0x4000;
  * the bundle sets `PAGE_ALIGNMENT_16K`;
  * the 32-bit ML Kit libraries stay at 0x1000, as on `main` (`SDK36_VALIDATION.md` §3);
* sizes: APK 66,954,742 bytes, AAB 35,491,522; one dex file.

## 7. Screenshots

The comparison (run 53228846962, `verify/m3a-checks2`):
* All **109** UI screenshots were written by `main`'s build and by M3a's on each API, with the System UI demo mode on
  (fixed clock and icons): `DecksScreenshots`, `BackupRestoreUiTest` and `RecoveryBackupScreenshots`.
* They were compared pixel by pixel. Differences only in the status bar (top 150 px) or the gesture handle (bottom
  48 px), which demo mode does not fully freeze, were counted as System UI.

| | Identical | System UI only | Content differs |
|---|---|---|---|
| API 36 | 13 | 96 | **0** |
| API 26 | 69 | 33 | 7 |

**API 26's seven:** `*-06-undo`, `*-08-running-saving` and `*-10-delete` on the Recovery backups screen, all dialogs.
* The dialogs' content is pixel-identical.
* What differs is the dimmed background behind them, in a whole-screen pattern that fits the window's dim animation
  being captured at a slightly different moment.
* On API 36 the same seven are identical.

**The control** (run 53231011744, `verify/m3a-shots26`, API 26) captured `main`'s build twice, then M3a's.
* **Two captures of `main`'s own build** differ on the same kind of screen: 2 dialogs (`large-font-06-undo` and
  `large-font-10-delete`). The differences are whole-screen, at most 2–4/255.
* **M3a against `main` in the same run:** 2 dialogs (`dark-06-undo`, at most 3/255, and `large-font-06-undo`, at most
  13/255, mean 3.0/255).
* **Which screenshots differ changes from run to run:** 7 in the first pass, 2 in the control.
* **Where:** in every case the dialog itself is pixel-identical; only the dimmed background around it differs.

**Conclusion:** API 26 captures the window's dim at a different level from run to run, whichever build. **No content
difference is caused by M3a.**

**Every screenshot was looked at** on contact sheets, 218 in all. Nothing is clipped, misaligned or unreadable in
light, dark, Persian RTL, the large-font sizes or 360×640.
* A pre-existing detail, **not** changed by M3a: on API 26, some dialogs show the emulator's focus highlight on their
  first control. It appears identically in `main`'s screenshots.
* The screenshots that the assessment could not download are the same 109 per API, now inspected.

## 8. Security

* **Alert #55** (GHSA-r937-wjx7-w2jp, CVE-2026-53914):
  * on this branch the resolved Kotlin Gradle plugin is 2.4.21, outside the affected range (below 2.4.20);
  * GitHub reads alerts from the default branch, so the alert **stays open** until M3a is on `main` and its closure is
    verified there;
  * it is never dismissed.
* **Exception E-1** stays in force throughout M3a, with the local build cache off. After the alert is verified closed
  on `main`, a **separate one-line PR** re-enables it (`DEPENDENCY_POLICY.md` §2-bis).
* **Dependencies:** the new libraries are Room 2.7.2 and androidx.sqlite 2.5.1. The PR's dependency review checks them.

## 9. Device acceptance: passed (owner, 2027-01-02)

**The result:** every section, §3 to §9 and the wrap-up, **passed**.
* **Device:** the owner's Samsung Galaxy A73, Android 16 (API 36).
* **Acceptance commit:** `caf6e5183c7f64d59c06db859426564ee03c9980` (PR #77). Its app code is `54bf385`'s.
* **The update:** an in-place `adb install -r` over the M1 acceptance build (`491ecc8`).

**The package:** `yamora-m3a-acceptance.zip`, SHA-256 `9b22781218f973ddbdd260dfd98ad6405e81c5d6aa761a1743983509fcafd779`.

**Verified by the owner:**

| Check | Result |
|---|---|
| The build's toolchain | Kotlin 2.4.21 and KSP 2.3.16 |
| Signing | the acceptance build's certificate matches the installed app's |
| In-place update | `firstInstallTime` unchanged (2026-12-07 23:47:53); `lastUpdateTime` 2027-01-02 15:33:50 |
| The owner's data after the update | opened unchanged; no migration |
| §5: the new build's backup against the old build's (apart from `exportedAt`) | **0 differences** |
| Wrap-up: the owner's data restored, against the first backup | **0 differences** |
| The three normalized backups (before, after the update, after the final restore) | one SHA-256: `63718c1baf8f44aea29502f759613659a1572f12de7eba4e87526d40a9b1db36` |
| Crashes, ANRs, migration errors | **none from Yamora** in the collected logs. An unrelated, historical crash of another app (Bamooz) is not a Yamora failure |
| After the run | the original data and settings restored |

**The evidence:**
* The archive was inspected independently by the owner: all 14 files present, SHA-256
  `7228f7637dfffd4c0ba9b38243e3867a54d7bca2c71f5b2c0b45c6da954aa258`.
* The archive itself has not reached the development session, so its hash and contents are recorded as the owner
  reported them. They were **not re-checked** here.

## 10. The branches

**`feat/m3a-toolchain`:** this milestone, for review.

**Verification only, never merged, kept with their runs:**
* `verify/m3a-stale-diag` (the diagnostic);
* `verify/m3a-stale-ab` and `verify/m3a-stale-ab2` (before and after);
* `verify/m3a-checks` (the first pass, before the fix) and `verify/m3a-checks2` (the final pass);
* `verify/m3a-shots26` (the API 26 screenshot control).

**The assessment branches `spike/m3-*`** are unchanged.

## 11. Limitations

* The device evidence archive was verified by the owner, not re-checked in the development session (§9).
* The UI screenshots were reviewed from compressed contact sheets; the pixel comparison used the full images.
* The benchmarks ran once on M3a's final head. The assessment's two-sample comparison (assessment §8.2) showed no
  toolchain effect, but cannot exclude a small one.
* Alert #55's closure can only be verified after the merge.

## 12. Close-out (2027-01-02)

| Step | Result |
|---|---|
| **Final head** | `4e46244`, documents only after the accepted `caf6e51`: no change in `app/`, `gradle/`, `gradle.properties` or the build files (checked locally and through GitHub's compare). Unit tests 404, 0 failed; instrumented 385, 0 failed, on API 26 and API 36 |
| **Merge** | PR #77 merged as `456ed63` (2027-01-02T15:24:52Z). `main`'s tree equals the accepted head's |
| **`main`'s CI on `456ed63`** | Unit tests, lint and debug build: 404 tests, 0 failed. Instrumented, API 26: 385 tests, 0 failed, 4 skipped; primary benchmarks 18/18; in-app (X-2) 0 of 9 beyond 600 ms. API 36: 385 tests, 0 failed, 2 skipped; primary 18/18; in-app (X-2) 1 of 9 beyond 600 ms (complementary, not gating; the job passed). Dependency graph submitted |
| **Alert #55** | **fixed** at 2027-01-02T15:26:30Z, when the graph was submitted from `main`. **Not dismissed** (no dismissal fields set). No Dependabot alert is open |
| **Exception E-1** | Closed. PR #78 re-enables the local build cache (`org.gradle.caching=true`, exactly as before the exception). CI keeps `--no-build-cache` |
| **`DecksStaleDatasetTest`** | Fixed at its cause and merged; the follow-up is closed |
| **Kept** | The assessment branches `spike/m3-*` and the verification branches `verify/m3a-*`, never merged, with their runs |

