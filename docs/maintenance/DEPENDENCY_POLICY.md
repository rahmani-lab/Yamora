# Dependency and CI maintenance policy

Status: adopted December 2026. Scope: build tooling, CI and dependency management only. No application behaviour,
design foundation, storage contract or learning algorithm is affected by anything in this document.

Priority: a stable, secure and reproducible Android build that does not slow down the Modern Premium redesign.

## 1. Rules

1. **Nothing is merged automatically.** Every dependency or action update is a normal PR. It needs a green
   "Unit tests, lint and debug build" check and a manual merge by the maintainer.
2. **Prefer open-source tooling.** Do not enable proprietary services (for example the Gradle Actions
   "Enhanced Caching" provider) without explicit approval.
3. **The build toolchain moves as one unit.** Gradle, the Android Gradle Plugin (AGP), Kotlin, KSP, the Compose
   compiler plugin and the Android `compileSdk` depend on each other (see section 3). They are changed together, in a
   dedicated migration PR, never through routine Dependabot bumps. See `ANDROID_SDK_MIGRATION_PLAN.md`.
4. **Do not upgrade just because a newer version exists.** An upgrade needs a reason: a security fix, a Google Play
   requirement, a required feature or a bug fix we hit.
5. **Never disable tests or suppress errors to get an update through.**

## 2. Dependabot configuration (`.github/dependabot.yml`)

| Area | Setting | Why |
|---|---|---|
| Gradle schedule | weekly (Monday), limit **3** open PRs | Fewer, reviewable PRs. |
| GitHub Actions schedule | monthly, limit 5 | Actions change rarely. |
| Gradle grouping | one group, `androidx-patch` (`androidx.*`, patch only) | Patch releases of related libraries are low risk. AndroidX minor/major updates stay individual PRs because they can require a newer compileSdk/AGP. |
| Actions grouping | `actions-minor-and-patch` (all actions, minor + patch) | Compatible updates travel together. Major action bumps get their own PR. |
| Toolchain ignores | minor + major for `gradle-wrapper`, `com.android.*` plugins, `com.android.tools.build:gradle`, `org.jetbrains.kotlin.*` / `org.jetbrains.kotlin:*`, `com.google.devtools.ksp*`, `androidx.compose.compiler:*` | Coordinated migration work, not routine bumps. Remove these entries when the migration PR lands. |
| Gradle Actions | ignore `gradle/actions` major updates | Stay on v5 (open-source caching). v6 turns on the proprietary Enhanced Caching provider by default. |
| Auto-merge | not configured; repository "Allow auto-merge" is off | Rule 1. |

Details to keep in mind:

- **Groups do not have their own schedule.** Scheduling is per `package-ecosystem` entry, which is why Gradle and
  Actions have separate intervals instead of per-group intervals.
- **`ignore` also applies to security-update PRs** for the dependencies it matches (GitHub's Dependabot options
  reference). The toolchain ignores are therefore limited to *minor and major* updates, with no blanket
  "ignore all versions" entries. Security *alerts* are independent of `dependabot.yml` and still fire, so a
  vulnerable toolchain component is visible even if Dependabot does not open a PR for it. Handle those by hand,
  as part of (or ahead of) the migration.
- Security-update PRs use their own fixed limit (10 open) and are not affected by `schedule`,
  `open-pull-requests-limit` or `cooldown`.
- **Ignored toolchain security fixes are exceptions, not deferrals.** The toolchain ignores exist to stop routine
  version churn, never to postpone a security fix. When a Dependabot alert (or advisory) affects Gradle, AGP, Kotlin,
  KSP or the Compose compiler, the maintainer reviews it manually, the same week where practical: either apply the
  smallest patched version through a dedicated PR with green CI, or record in the PR why the advisory does not apply.
  Do not leave such an alert open while waiting for the coordinated migration, **unless the owner approves a recorded,
  time-bounded exception with mitigations** (section 2-bis). Such an exception is the only way an alert stays open
  pending a migration.
- Dependabot applies a default 3-day cooldown to version updates (not to security updates). We rely on that
  default and configure no custom `cooldown`.
- Dependabot reads this file from the default branch only, so changes take effect after merge.
- The file was validated against the SchemaStore `dependabot-2.0.json` JSON Schema (the schema GitHub editors use)
  and checked against the GitHub Dependabot options reference. A deliberately wrong value (`interval: weeklyy`)
  is rejected by the same check.

## 2-bis. Recorded security exceptions (time-bounded)

An exception records why a toolchain alert stays open, what mitigates it meanwhile, and when it ends. It needs the
owner's approval, must be reviewed at its expiry, and never covers more than the alert it names. It does not relax the
rule above for any other alert.

### Exception E-1: Dependabot alert #55 (Kotlin Gradle plugin, GHSA-r937-wjx7-w2jp, CVE-2026-53914) — **closed 2027-01-02**

**Closed (2027-01-02) by the remediation.**
* **The fix:** M3a (PR #77, merged as `456ed63`) moved the Kotlin Gradle plugin to 2.4.21. `main`'s CI on `456ed63`
  is green.
* **The alert:** after the dependency graph was resubmitted from `main`, GitHub marked alert #55 **fixed**
  (2027-01-02T15:26:30Z). It was **not dismissed**.
* **The cache:** the local build cache is re-enabled (`org.gradle.caching=true`), as the owner approved for this
  separate PR.
* **Unchanged:** CI keeps `--no-build-cache` and the Actions-cache exclusion (section 4-bis).

The record below is kept as it was while the exception was in force.

| | |
|---|---|
| **Approved** | Owner, 2027-01-01 |
| **Alert** | Open, medium. Unsafe deserialization of Kotlin build-cache metadata allows code execution. CVSS 3.1 6.7 (`AV:L/AC:H/PR:H/UI:N/S:C`). It affects `org.jetbrains.kotlin:kotlin-gradle-plugin` below 2.4.20; Yamora uses 2.0.21, declared directly. Build machines only: the plugin is not packaged in the app (`SECURITY_ASSESSMENT.md` section 5.3). |
| **Why it stays open** | The fix is Kotlin ≥ 2.4.20, a toolchain migration. Stable versions exist: 2.4.20, 2.4.21 and 2.5.0. The migration needs the approved isolated assessment (OD-3, milestone M3), then a separate approval. It was not done inside PR #76 (owner, 2027-01-01). **The assessment is done** (`TOOLCHAIN_MIGRATION_ASSESSMENT.md`), and the owner approved its recommendation on 2027-01-01 as milestone **M3a**: Kotlin 2.4.21, KSP 2.3.16, Room 2.7.2, before M2. |
| **Mitigations in force** | The local Gradle build cache is **off** (`gradle.properties`: `org.gradle.caching=false`, since 2027-01-01). CI never reuses build-cache outputs (`--no-build-cache`) and excludes `caches/build-cache-1` from the Actions cache (section 4-bis). Pull requests only read caches. There is no remote build cache. Annotation processing is **KSP only** (Room); there is no KAPT, so KAPT's stub and incremental caches do not exist here. |
| **Not mitigated by this** | Kotlin's and KSP's own incremental data under `app/build/`, which `org.gradle.caching` does not control. The advisory does not say whether they are involved (`SECURITY_ASSESSMENT.md` 5.3). Disabling Kotlin incremental compilation was considered and not applied: it slows every build, and no exploitation path was found. |
| **Maintainer's manual steps** | Delete any existing entries in `~/.gradle/caches/build-cache-1`. Check that the user-level `~/.gradle/gradle.properties` does not set `org.gradle.caching=true`, which overrides the project file. Run `gradlew clean` before building code that was not written or reviewed by the maintainer. |
| **Ends** | At the earliest of: <br>1. Kotlin ≥ 2.4.20 merged to `main` with green CI; the alert then closes on its own, and the build cache may be re-enabled. <br>2. The owner's decision on the M3 assessment, where the exception is decided again. <br>3. **2027-03-31**, when the owner reviews it if neither has happened. <br>**Decided on the assessment (owner, 2027-01-01):** the exception stays in force **throughout M3a**, and the local build cache stays off. Once M3a is on `main` and alert #55 is verified closed there, a **separate one-line PR** re-enables it (`org.gradle.caching=true`); the exception then ends. |
| **Alert state** | Stays **open** until the remediation is verified (owner, 2027-01-01). It is never dismissed. |

## 3. Findings from the December 2026 audit (Dependabot PRs #4-#10 and experiments #11-#14)

Compatibility baseline at the time: Gradle 8.9, AGP 8.6.1, Kotlin 2.0.21, KSP 2.0.21-1.0.28, Compose BOM
2024.09.03, Room 2.6.1, JDK 17, compileSdk/targetSdk 34.

| PR | Proposal | Result | Decision |
|---|---|---|---|
| #4 | `actions/checkout` 4 -> 7 | CI green | Merge (routine hardening). |
| #5 | `actions/setup-java` 4 -> 6 | CI green; removes the "setup-java v4 is deprecated" warning | Merge. |
| #7 | `actions/upload-artifact` 4 -> 7 | CI green | Merge. |
| #6 | `gradle/actions` 4 -> 6 | CI green, but v6 prints "Enhanced Caching ... proprietary `gradle-actions-caching` ... terms of use" | Closed. Replaced by a v5 pin (PR #15). |
| #8 | 16 "minor/patch" library and toolchain bumps (Kotlin 2.0.21 -> 2.4.21, KSP -> 2.3.14, Room 2.8.5, navigation 2.10.2, work 2.12.0, and others) | CI failed: `NoSuchMethodError ... addKspConfigurations(boolean)` (KSP 2.3.14 needs a newer AGP API than 8.6.1) | Closed. Dependabot mislabels Kotlin 2.0 -> 2.4 as "minor". |
| #9 | AGP 8.6.1 -> 9.5.3 | CI failed: "Minimum supported Gradle version is 9.6.0. Current version is 8.9." | Closed. Needs a coordinated migration. |
| #10 | Gradle wrapper 8.9 -> 9.9.3 | CI green with AGP 8.6.1, but adds Gradle 10 deprecation warnings (including `kotlinOptions`) and no benefit by itself | Deferred. Belongs to the migration. |

Throwaway investigation PRs (closed unmerged; **the branches are kept** so the evidence stays reproducible):

| PR / branch | Question | Result |
|---|---|---|
| #11 `experiment/agp9-on-gradle9` | Does AGP 9 work on Gradle 9.9.3 if nothing else changes? | No: `Cannot add extension with name 'kotlin'`. AGP 9 has built-in Kotlin and conflicts with `org.jetbrains.kotlin.android`. |
| #12 `experiment/androidx-only` | Can the newer AndroidX libraries be adopted alone? | No: `checkDebugAarMetadata` rejects them. They require compileSdk 35-37 and AGP 8.9.1 / 9.1.0 or newer. |
| #13 `experiment/actions-gradle-v5` | Do all four action bumps, with `gradle/actions` v5, pass cleanly? | Yes: green, no deprecation warnings, no licence notice. |
| #14 `experiment/actions-gradle-v6-nocache` | Is v6 usable with caching disabled? | Green with `cache-disabled: true`, but it gives up Gradle caching to avoid the proprietary provider. v6 `cache-provider: basic` (MIT) was not tested; evaluate it in a future update. |

**Security classification.** None of #4-#10 is a labelled security update. This is *not* evidence that the project has
no known vulnerabilities: Dependabot alerts were disabled when the audit ran, so advisories could not be listed.
Enable the features in section 4 and re-assess.

## 4. Repository security settings

State on 2026-12-04 (public repository `rahmani-lab/Yamora`). The maintainer enabled the features below in the GitHub UI
(the automation used for this maintenance work cannot change repository settings).

| Feature | State |
|---|---|
| Secret scanning + push protection | enabled |
| Dependency graph | **enabled** (maintainer). On its own it only detects the GitHub Actions; the Gradle dependencies arrive through the dependency submission workflow, section 4a |
| Dependabot alerts | **enabled** (maintainer) |
| Dependabot security updates | **enabled** (maintainer) |
| Grouped security updates | optional, not required |

Where to find them: **Settings -> Advanced Security** (labelled *Code security and analysis* on older UIs). Alerts are in
**Security -> Dependabot**; the dependency list is in **Insights -> Dependency graph**.

Operating rules:

- Triage every alert by hand. **Do not dismiss alerts** and **do not auto-merge security fixes**; a security-update PR
  is an ordinary PR that needs green CI and a manual merge.
- Security fixes for the toolchain (Gradle, AGP, Kotlin, KSP, Compose compiler) may not arrive as Dependabot PRs
  because of the ignores in section 2. Review and apply them manually (the "exception, not deferral" rule).

### 4-bis. CI build-cache hardening (defence in depth)

Android CI (`android-ci.yml`) does not reuse Gradle build-cache outputs (`--no-build-cache`) and keeps
`caches/build-cache-1` out of the GitHub Actions cache (`gradle-home-cache-excludes`). Dependency and wrapper caching
are unchanged, pull requests keep the read-only token and `cache-read-only` caching, and local developer builds still use
the local build cache only when `gradle.properties` enables it. It was **off** from 2027-01-01 to 2027-01-02 under
exception E-1 (section 2-bis), and is **on** again since E-1 closed.

The instrumented-test workflow (`android-instrumented.yml`) follows the same rules: `--no-build-cache` on every Gradle
invocation, `caches/build-cache-1` excluded, `contents: read` only, no secrets. Its dependency cache is written only by
runs on `main` (`cache-read-only: ${{ github.ref != 'refs/heads/main' }}`, as in Android CI); pull requests, forks and
other refs only read. This lets the test runner's own artifacts (resolved only by `connectedDebugAndroidTest`) come from
the cache instead of Maven Central, whose rate limits (HTTP 429) caused failed runs.

This is **defence in depth, not a confirmed fix** for the Kotlin Gradle plugin advisory GHSA-r937-wjx7-w2jp
(CVE-2026-53914). The advisory does not say which cache it concerns, so it may also involve Kotlin's own incremental
files under `build/`, which this setting does not control. The actual fix is Kotlin >= 2.4.20 in the later toolchain
migration (`SECURITY_ASSESSMENT.md`, section 5.3). The related Dependabot alert stays open.

## 4a. Gradle dependency submission (`.github/workflows/dependency-submission.yml`)

GitHub's dependency graph does not parse the Gradle version catalog, so before this workflow only four GitHub Actions
were visible to Dependabot alerts and security updates; none of the app's libraries were. The workflow submits the
resolved Gradle dependency graph through the GitHub Dependency Submission API
(`gradle/actions/dependency-submission@v5`, the approved v5 line).

| Aspect | Setting |
|---|---|
| Triggers | `push` to `main`, and `workflow_dispatch`. **Never `pull_request`**, so no untrusted pull-request code runs with a write token. The job runs **only from `main`**: a manual dispatch must select the `main` branch; if another branch is selected, the job is skipped (a no-op), not run. |
| Permissions | Workflow default `contents: read`. `contents: write` (needed by the Submission API) only on the one job. The job also refuses to run from any ref other than `main`. |
| What runs | Dependency resolution only (`:ForceDependencyResolutionPlugin_resolveAllDependencies`). No build, test or publish. |
| Wrapper | `validate-wrappers: true`, as in Android CI. |
| Caching | `cache-disabled: true`: no Gradle cache is read or written, so there is no caching provider (proprietary or otherwise) and no cache written by a write-enabled job. |
| Snapshot storage | `generate-and-submit`: submitted directly, no workflow artifact. |
| Versions | Gradle wrapper, AGP, Kotlin, KSP and all app dependencies are unchanged. |
| Android CI | Unchanged; its required status check "Unit tests, lint and debug build" is not affected. |

Pre-merge verification (throwaway branch `experiment/ds-dryrun`, read-only token, nothing submitted): the same action
and inputs produced a snapshot in about one minute with `BUILD SUCCESSFUL` and no warnings:

- Detector: GitHub Dependency Graph Gradle Plugin 1.4.1.
- **404 resolved dependencies**: 203 direct, 201 indirect (transitive).
- Includes the app libraries (for example Room 2.6.1, Material 3 1.3.0, Coil 2.7.0, ML Kit Translate 17.0.3,
  DataStore, WorkManager, Navigation Compose, kotlinx coroutines/serialization), the test libraries (JUnit 4.13.2),
  and the build classpath (Android Gradle Plugin, Kotlin Gradle plugin, KSP).
- No unresolved or failed dependency resolutions were reported.

Limitations:

- The snapshot reflects what Gradle *resolves* at the commit. It does not include dependencies of other ecosystems,
  and it is only refreshed on pushes to `main` or a manual run **of the `main` branch** (Actions -> Dependency Submission ->
  Run workflow -> branch `main`). Manual runs from other branches are skipped by design, so dependency changes on a
  feature branch only appear in the graph after they are merged.
- "Direct" in the snapshot means resolved at the top of a configuration, which includes build-classpath artifacts
  (Android Gradle Plugin, Kotlin Gradle plugin, KSP) as well as libraries declared in `libs.versions.toml`.
- Alerts only cover artifacts that GitHub's advisory database knows (Maven coordinates). A new alert for a toolchain
  component follows the "exception, not deferral" rule in section 2 and is reviewed manually.
- The workflow downloads the open-source GitHub Dependency Graph Gradle Plugin from the Gradle plugin portal at run
  time, through the action.
- Pull requests do not get a dependency-diff check; this is not configured.

After merging, verify: the "Dependency Submission" run on `main` is green; **Insights -> Dependency graph** lists
Gradle packages (not only GitHub Actions); then review **Security -> Dependabot** and triage any alerts by hand.
Do not dismiss alerts and do not auto-merge security PRs.

## 5. Branch protection for `main`

Status: the ruleset **"Protect main" is active** (imported by the maintainer from `rulesets/protect-main.json` and
manually verified on 2026-12-04). It enforces:

- Block deletion of `main`.
- Block force pushes (non-fast-forward updates).
- Require a pull request before merging, with **0 required approvals** (single active maintainer; no independent
  reviewer is required).
- Require the status check **"Unit tests, lint and debug build"** (the `android-ci.yml` job).
- Require branches to be up to date before merging (`strict_required_status_checks_policy`).
- No bypass actors. If the maintainer needs an emergency path, add the *Repository admin* role as a bypass actor
  deliberately rather than relaxing the rules.

Consequences for day-to-day work: every change, including Dependabot and maintenance PRs, goes through a PR; each PR is
updated against the latest `main` (merge the base branch into it), re-runs CI, and is merged with a normal merge commit
once green. The `dependency-submission.yml` workflow is not a required check (it runs only after merge).

To re-create the ruleset (for example in a new repository): **Settings -> Rules -> Rulesets -> New ruleset ->
Import a ruleset**, choose `docs/maintenance/rulesets/protect-main.json`, review the rules, set *Enforcement status*
to **Active** and save. GitHub only offers a status check in the picker after it has run once in the repository.
