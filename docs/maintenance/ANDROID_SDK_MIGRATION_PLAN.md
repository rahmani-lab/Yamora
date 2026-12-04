# Android SDK and Google Play release-compatibility migration plan

Status: **plan only. Nothing in this document has been implemented in the app.** No application code, storage
contract, learning algorithm or user data is touched by this plan.

Scope: what is needed to publish Yamora on Google Play, which Gradle/AGP path is the smallest reliable one, what changes
in platform behaviour when the target moves from API 34 to API 36, and what to expect for 2027.

## 1. Where we are

| Item | Today |
|---|---|
| compileSdk / targetSdk / minSdk | 34 / 34 / 26 |
| Gradle / AGP | 8.9 / 8.6.1 |
| Kotlin / KSP / Compose compiler plugin | 2.0.21 / 2.0.21-1.0.28 / 2.0.21 |
| Compose BOM / Room / WorkManager / navigation | 2024.09.03 / 2.6.1 / 2.9.1 / 2.8.3 |
| JDK (CI and code) | 17 |
| Distribution goal | public Google Play release |

## 2. The requirement

Google Play target API level page (developer.android.com/google/play/requirements/target-sdk), as read on 2026-12-03:

- From **31 August 2026**, new apps and app updates must target **Android 16 (API 36) or higher** to be submitted.
  (Wear OS and Automotive: API 35; Android TV and XR: API 34.)
- An extension to **1 November 2026** could be requested. That date has also passed, so assume **no extension is
  available**.
- Existing apps must target API 35 or higher to stay available to new users on newer Android versions.
- Apps below the requirement "will only be available on devices running Android OS that are the same or lower than
  your app's target API level".
- The page gives no date or level for the next step. Google has raised the level by one each year, so plan for
  **API 37 around August 2027**, but treat that as an expectation to confirm on the page, not as a fact.

Conclusion: **targetSdk 34 cannot be published as a new app.** A move to targetSdk 36 is a release blocker. It is
independent of the Modern Premium UI work, but it changes some platform behaviour (section 6), so it should be done
and device-tested **before** Phase B visual work is validated on devices, or at the latest before the first release
candidate.

## 3. Toolchain constraints (from developer.android.com/build/releases/about-agp)

| AGP | Min Gradle | Min Android Studio | Notes |
|---|---|---|---|
| 8.9 | 8.11.1 | Meerkat 2024.3.1 | compileSdk 36 needs **8.9.1** (Studio Meerkat 2024.3.1 Patch 1) |
| 8.13 | 8.13 | Narwhal 3 Feature Drop 2025.1.3 | last 8.x line |
| 9.0 / 9.1 | 9.1.0 / 9.3.1 | Panda 1 / Panda 2 | compileSdk 37 needs AGP 9.1.1 |
| 9.4 / 9.5 | 9.6.0 | Quail 4 / Rabbit 2 | AGP 9.5: max API 37, JDK 17, Build Tools 36.0.0 |

Other hard facts established by the audit (see `DEPENDENCY_POLICY.md`, experiments #11 and #12):

- AGP 9 has built-in Kotlin and conflicts with `org.jetbrains.kotlin.android` (`Cannot add extension with name
  'kotlin'`). The app must drop that plugin and review `kotlinOptions` before it can use AGP 9.
- KSP 2.3.x needs a newer AGP API than 8.6.1 provides (`addKspConfigurations`).
- The newest AndroidX libraries (navigation 2.10, lifecycle 2.11, core 1.18, activity 1.13, work 2.12, splashscreen 1.2)
  require compileSdk 35-37 and AGP 8.9.1 / 9.1.0 or newer, so they are only usable after the SDK step.
- **compileSdk 36 does not require AGP 9.** AGP 8.9.1 and later support it.

## 4. The two options

### Option A - minimal stable migration (recommended)

Change only what Google Play requires.

1. `compileSdk = 36`, `targetSdk = 36` (keep `minSdk = 26`).
2. AGP **8.13.x** with Gradle **8.13** (or **8.9.1 + Gradle 8.11.1** as the smaller step; both passed CI, see section 5).
3. Keep Kotlin 2.0.21, KSP 2.0.21-1.0.28, the Compose compiler plugin, Compose BOM, Room 2.6.1, WorkManager, DataStore,
   Coil and the other libraries unchanged. Move a library only if CI, lint or a device test shows it must move.
4. Keep JDK 17 and the `kotlin.android` plugin. No `kotlinOptions` rewrite is required.
5. Fix whatever the new target SDK changes in behaviour (section 6), then device-test.

### Option B - coordinated modern toolchain migration

Gradle 9.6+ with AGP 9.x, drop `org.jetbrains.kotlin.android` (built-in Kotlin), a Kotlin 2.x line matching AGP 9 and
KSP 2.3.x, matching Compose compiler plugin and BOM, and the newer AndroidX libraries (Room 2.8, navigation 2.10, work
2.12, ...), `kotlinOptions` -> `compilerOptions`, and re-validation of every plugin against Gradle 9.

### Comparison

| Criterion | Option A | Option B |
|---|---|---|
| Satisfies the Play requirement (target 36) | Yes | Yes |
| Compatibility | Everything else stays on tested versions; AGP 8.13 officially supports compileSdk 36 | Many versions change at once; relies on the Kotlin/KSP/AGP 9 combination working together |
| Implementation complexity | Low: a few version numbers and manifest/theme fixes | High: plugin removal, Gradle 9 deprecations, KSP and Room generated-code changes |
| Regression risk | Low to medium, limited to platform behaviour at target 36 | Medium to high: toolchain regressions on top of the behaviour changes, hard to separate in bisecting |
| Google Play readiness | Ready after device testing | Ready after device testing, later |
| Long-term maintenance | AGP 8.13 is the end of the 8.x line, so it receives only fixes; a second migration to AGP 9 is still due before API 37 tooling | Single, forward-looking migration; AGP 9.1.1+ is needed for compileSdk 37 anyway |
| Android Studio | Narwhal 3 Feature Drop 2025.1.3 (8.13) or Meerkat 2024.3.1 Patch 1 (8.9.1) | Panda 2 2025.3.2 or newer; Rabbit 2 for AGP 9.5 |
| Device testing | Needed for the target-36 behaviour changes only | Same, plus broader smoke testing for toolchain-induced changes (R8/shrinking, Room, WorkManager, Compose runtime) |

### Recommendation

**Do Option A now. Schedule Option B as a separate follow-up, after the first release and before the API 37 deadline
(expected 2027).**

Why: Option A is the smallest change that satisfies the current Play requirement, keeps the diff reviewable, and
separates platform-behaviour regressions (target 36) from toolchain regressions. Doing Option B first would couple
them. Option A does not block Option B: the same compileSdk/targetSdk changes carry over unchanged.

Choice inside Option A: **AGP 8.13.x + Gradle 8.13** (approved). Fall back to **AGP 8.9.1 + Gradle 8.11.1** only if
8.13 causes an unexplained problem, and only with the maintainer's agreement. Pin the exact AGP patch version in the
migration PR (the plan intentionally does not guess patch numbers).

### Decision (maintainer, approved)

**Option A is approved**, with these exact targets:

- `compileSdk = 36`, `targetSdk = 36`; `minSdk` unchanged (26).
- AGP **8.13.x** and Gradle **8.13**.
- Kotlin, KSP, Compose, Room and every unrelated dependency unchanged.

Sequencing: the SDK migration is a **separate PR, prepared only after the maintenance PRs (#4, #5, #7, #15, #16, #19)
are merged** and `main` is confirmed green. The AGP 9 migration (Option B) and Phase B are **not** started and need
separate approval. This document is the plan only.

### Acceptance criteria for the SDK migration PR

Build and static checks:
1. Android CI green: `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug`, no tests disabled, no lint
   suppressions added to get green.
2. A release build (`assembleRelease` or `bundleRelease`, R8 and resource shrinking enabled) completes.
3. The diff is limited to AGP version, Gradle wrapper, `compileSdk`/`targetSdk`, the manifest back-callback and inset
   fixes that the review in section 6 shows are needed. No other version changes.

16 KB native-library alignment:
4. Every `.so` in the release APK/AAB (including ML Kit Translate and transitive libraries) is listed, and each is
   confirmed 16 KB-aligned (ELF `LOAD` segment alignment of at least 0x4000, and uncompressed/zip-aligned in the APK),
   using Google's alignment-check tooling or Android Studio's APK Analyzer alignment warnings.
5. The app is launched on an Android 16 emulator image with 16 KB pages enabled, and the core flows run without the
   page-size compatibility dialog.
6. If a library is not aligned, the PR names it and proposes the smallest fix (a patched version) for separate approval.

Runtime compatibility (device or emulator, recorded in the PR):
7. Android 16 phone, an older device (Android 8-9, minSdk 26) and an Android 13/14 device; a tablet-size emulator;
   light and dark; English and one RTL language (Persian or Arabic); gesture and 3-button navigation.
8. Flows: first launch, notification permission grant/deny, study reminder delivery (including after reboot),
   review session, reading and word lookup, Quick Word Lookup from another app, selective export/import, full
   backup/restore, image picking, and back navigation from every screen and sheet (predictive back enabled).
9. No change to storage contracts, Room schema, learning/scheduling results or exported file formats; the existing
   export/import round-trip tests pass.

## 5. Verification already done (throwaway CI experiments, not merged)

Two throwaway draft PRs applied **only** `compileSdk = 36`, `targetSdk = 36`, an AGP version and the Gradle wrapper
version. Kotlin 2.0.21, KSP, Compose, Room and every other dependency were left untouched. The existing Android CI
(`:app:testDebugUnitTest :app:lintDebug :app:assembleDebug`, JDK 17) was run on each. Both PRs were closed unmerged;
their branches are kept so the result is reproducible.

| PR / branch | Configuration | Result |
|---|---|---|
| #17 `experiment/sdk36-agp813-gradle813` | AGP 8.13.0, Gradle 8.13, SDK 36 | **Green**: unit tests, lint and debug build all passed. |
| #18 `experiment/sdk36-agp891-gradle8111` | AGP 8.9.1, Gradle 8.11.1, SDK 36 | **Green**: unit tests, lint and debug build all passed. |

What this shows: the smallest route (Option A) **builds, lints and passes the existing unit tests** with the current
Kotlin/KSP/Compose/Room versions. What it does not show: runtime behaviour on Android 16, release (R8) builds, or
16 KB alignment. Those are the device-testing items in sections 6 and 7.

## 6. Platform behaviour changes when targeting API 36 (what to check in Yamora)

Source: developer.android.com/about/versions/16/behavior-changes-16 and `-all`. Items are mapped to what the code
base actually does today.

| Area | Platform change | Yamora today | Action |
|---|---|---|---|
| **System insets / edge-to-edge** | Apps can no longer opt out of edge-to-edge on Android 16 (`windowOptOutEdgeToEdgeEnforcement` is deprecated and disabled). Since API 35 the system draws behind the bars. | `MainActivity` already calls `enableEdgeToEdge()`; `navigationBarsPadding()` is used in `ReaderScreen` and `WordLookupSheet`; `windowSoftInputMode="adjustResize"`; Compose Material 3 `Scaffold` handles insets. | Verify every screen on gesture and 3-button navigation: top app bars, bottom sheets, bottom navigation, dialogs, the IME (keyboard) over the editor and reader. Check the quick-lookup activity (`Theme.Yamora.Lookup`) and the splash theme too. |
| **Predictive back / navigation** | Back-to-home, cross-activity and cross-task animations are on by default; `onBackPressed()` is no longer called and `KEYCODE_BACK` is not dispatched. Temporary opt-out: `android:enableOnBackInvokedCallback="false"`. | No `onBackPressed` or `BackHandler` in the code base; navigation is Navigation Compose. | Set `android:enableOnBackInvokedCallback="true"` explicitly, test back from every screen, sheets and dialogs, and unsaved-edit flows (edit card, import/export). Do not rely on the temporary opt-out. |
| **Large screens / adaptive layouts** | On displays with smallest width >= 600dp, `screenOrientation`, `resizeableActivity`, `min/maxAspectRatio` and `setRequestedOrientation()` are ignored. Per-app opt-out exists for 36 but **ends at API 37**. | No orientation lock or resizability flags in the manifest. | Test rotation, split-screen and a tablet/foldable emulator; layouts must reflow without clipping. Not a blocker for 36, a requirement for 37 (section 8). |
| **Permissions** | `POST_NOTIFICATIONS` is unchanged. The new local-network permission (rollout "between 25Q2 and 26Q2", enforced later) is relevant only if the app talks to LAN addresses. Health, body-sensor and media changes do not apply. | Notification permission is requested at runtime (`SettingsScreen`) and checked in `ReminderWorker`. Photo picker (`PickVisualMedia`) and Storage Access Framework (`CreateDocument` / `OpenDocument`) are used; no broad storage permission. `INTERNET` is used for dictionary/AI providers. | Re-test the notification permission flow on Android 16 (grant, deny, "don't ask again"). If a user-configured AI provider can point at a local network host (for example a self-hosted model), re-test it or document the new permission. |
| **Notifications** | No change in the API 36 pages for plain notifications. | One channel created in `ReminderWorker`; reminder is a WorkManager one-time worker that re-arms itself. | Verify reminder delivery after reboot, update and force-stop on a real device. |
| **Background work** | JobScheduler/WorkManager runtime quota now depends on the standby bucket and whether the job started while the app was top; check `WorkInfo.getStopReason()`. Exact alarms are not used. | `ReminderScheduler` uses WorkManager only (no foreground service, no exact alarm). | Low risk. Verify the reminder over 2-3 days on a device in different standby buckets. Do not introduce exact alarms or foreground services for this. |
| **Backup and restore** | No behaviour change documented for API 36. Existing rules still apply. | `allowBackup="true"` with `backup_rules.xml` (API <= 30) and `data_extraction_rules.xml` (API 31+). Yamora also has its own JSON export/import (SAF). | Verify cloud backup/restore and device-to-device transfer with the existing rules (Room DB and DataStore included, caches excluded), and re-test selective export/import. Storage contracts must not change. |
| **Text** | `elegantTextHeight` is deprecated and ignored when targeting 36 (relevant to platform TextViews and Arabic/Persian line height). | UI is Compose; classic Views appear only in splash/lookup themes and AppCompat widgets. | Visual check of Persian and Arabic text on Android 16, in the lookup sheet and dialogs. |
| **Intents** | Intent-redirection hardening is on by default; Safer Intents are opt-in. | `PROCESS_TEXT` activity-alias and the SAF/picker contracts. | Re-test Quick Word Lookup from another app's selection menu. |
| **16 KB page size** | Native libraries must be 16 KB-aligned; 4 KB apps run in a compatibility mode on Android 16 with a dialog. | ML Kit Translate (`mlkitTranslate 17.0.3`) ships native code. AGP 8.5.1+ aligns packaging. | Check the release APK/AAB with Google's alignment tooling and the Play Console pre-launch report. Upgrade ML Kit only if it is not 16 KB-aligned. |
| **Android 15 changes carried by target 35+** | Edge-to-edge default, foreground-service type rules, 16 KB. | No foreground services. | Covered by the rows above. |

## 7. Migration steps (when approved)

1. Branch `chore/sdk-36-option-a`. Change AGP, Gradle wrapper (`distributionUrl` only, regenerate the jar if the wrapper
   task says so), `compileSdk`, `targetSdk`. Remove the `tools:targetApi="34"` pin in the manifest. Nothing else.
2. Run the full Android CI (tests, lint, assemble). Fix only errors caused by the SDK (for example new lint checks).
   Do not suppress lint or skip tests.
3. Add `android:enableOnBackInvokedCallback="true"` and fix inset or back issues found in the review (section 6).
4. Update the CI Android SDK expectation if needed (the GitHub runner image already includes recent SDK platforms).
5. Device test matrix: Android 16 phone, an older phone on Android 8 (minSdk 26) and Android 13/14, a 7-10 inch tablet
   or tablet emulator, light/dark, Arabic/Persian (RTL), gesture and 3-button navigation. Cases: first launch,
   notification permission, reminder, import/export, backup/restore, reading, review, quick lookup.
6. Build a signed release AAB with R8/shrinking enabled and run the same smoke test on the release build.
7. Play Console: internal testing track, pre-launch report, data-safety and target-audience forms.
8. Then, separately, open the Option B toolchain migration (section 8).

## 8. 2027: API 37 and adaptive layouts

- **Next target requirement:** expected API 37 for submissions after about August 2027 (confirm on the Play page). The
  AGP release table lists compileSdk 37 as supported from **AGP 9.1.1** (Studio Panda 3 2025.3.3 Patch 1), which is why
  Option B is due before then.
- **Android 17 (API 37) behaviour for apps targeting 37** (developer.android.com/about/versions/17/behavior-changes-17):
  - The Android 16 large-screen restrictions become mandatory: "apps targeting 17 will no longer be able to opt out" of
    ignoring orientation, resizability and aspect-ratio constraints on displays >= 600dp. Layouts must be genuinely
    adaptive (window-size classes, no fixed-orientation assumptions, no clipping on resize).
  - `ACCESS_LOCAL_NETWORK` becomes a mandatory runtime permission for local-network access.
  - Stricter background-audio rules, Certificate Transparency on by default, native libraries loaded with
    `System.load()` must be read-only, and a `RemoteViews` bitmap budget (none of these apply to Yamora today).
  - Platform changes for all apps include stricter memory limits and a keystore key limit.
  - These pages do not describe backup changes.
- **Adaptive-layout work for Yamora:** treat it as part of the redesign. The Phase A tokens already carry spacing
  tokens; Phase B/C screens should be designed with compact / medium / expanded window-size classes (list-detail for
  decks and reading, a centred max content width for Home and Review) so that API 37 needs no extra layout work.
- Re-read the Play requirements page and the Android 17 behaviour pages before starting the API 37 work. They may have changed.

## 9. Risks and limits of this plan

- The experiment results in section 5 prove only that the project **builds, lints and passes unit tests** with each
  configuration in CI. They do not prove runtime behaviour: nothing was run on a device or emulator.
- The Play dates and AGP tables were read from the official pages on 2026-12-03; they can change.
- The exact AGP 8.13 patch and Gradle patch to pin are decided in the migration PR.
- AGP 8.x is a dead end after 8.13; Option B is not optional in the long run.
- Android Studio versions listed are the minimum for each AGP; use a current stable Studio.

## 10. Dates that bound the future toolchain migration (recorded 4 December 2026)

These come from the maintainer; the automation could not open the official pages (`netty.io`, `protobuf.dev`).

| Component | Date | Consequence |
|---|---|---|
| Protobuf Java 3.25.x maintenance support ends | **31 March 2027** | The toolchain migration (AGP 9, Kotlin, AGP's test tooling) must move to a supported protobuf line before this. |
| Netty 4.1 end of life | **1 July 2027** | Same: the build tooling pins Netty 4.1.141.Final (`SECURITY_CONSTRAINTS.md`); move to a supported Netty line before this. |

Until then the scoped security constraints keep the build-tooling dependencies on the latest patched 4.1.x / 3.25.x
releases. Kotlin >= 2.4.20 (alert #55) is also part of that migration.
