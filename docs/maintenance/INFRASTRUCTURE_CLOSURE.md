# Infrastructure stabilization: closure record

Closed: 4 December 2026. This is a short record, not a release sign-off. It does **not** say that Yamora is release-ready
or free of vulnerabilities. Details live in the documents named in each row.

"Verified" means checked by CI logs, the dependency graph or the maintainer's reported run. "Assumed" and "Not verified"
are stated as such.

## 1. Baseline and protection

| Item | Status |
|---|---|
| Infrastructure baseline | `main` at `381383280eaba332af3681ac8e2ab8d9ed6d63f6` (merge of the security remediation, PR #28) |
| Android CI ("Unit tests, lint and debug build") | **Verified** green on the baseline. It is the one required check. |
| Dependency Submission (`dependency-submission.yml`) | **Verified** green on the baseline; runs on pushes to `main` and manual dispatch of `main` only, never on pull requests |
| `main` ruleset "Protect main" | **Verified** active (maintainer-imported): pull request required, 0 approvals, required CI check, up-to-date branches, no force pushes, no deletion |
| Toolchain | Gradle 8.13, AGP 8.13.2, Kotlin 2.0.21 (unchanged), JDK 17, compileSdk/targetSdk 36, minSdk 26 |
| Dependabot | Conservative policy in `.github/dependabot.yml` (`DEPENDENCY_POLICY.md`); toolchain minor/major bumps are ignored |

## 2. Security results (`SECURITY_ASSESSMENT.md`, `SECURITY_CONSTRAINTS.md`)

- **Verified, from the dependency graph and GitHub:** 63 alerts are fixed (7 by the SDK 36 migration, 56 by the scoped
  build-tooling constraints), **1 is open (#55)**, 0 are new, **none was dismissed**. GitHub closed the fixed alerts itself
  after the graph was resubmitted.
- **Verified in resolved trees (PR checks) and the submitted graph:** Netty 4.1.141.Final, Bouncy Castle 1.87, Guava
  33.8.0-jre, protobuf 3.25.9, commons-compress 1.28.0, jose4j 0.9.7, jdom2 2.0.6.1. The application runtime, compile and
  test classpaths were identical to `main` before and after.
- **Not verified:** that the build-tooling libraries were exploitable in the first place (assessed as not demonstrated);
  that no other advisory exists (the advisory re-check was partial); Dependabot's view of the 2 December 2026 Netty batch
  (covered by the 4.1.141 constraint, but not yet raised as alerts).

### Remaining Kotlin advisory (alert #55): fixed 2027-01-02

**Update (2027-01-02):** fixed by M3a, Kotlin 2.4.21 (PR #77, `456ed63`). GitHub marked alert #55 **fixed** after the
graph was resubmitted from `main`; it was not dismissed. Exception E-1 is closed, and the local build cache is on again.
**No Dependabot alert is open.** The record below is as it was.


GHSA-r937-wjx7-w2jp / CVE-2026-53914, medium, `kotlin-gradle-plugin` 2.0.21; fixed only by Kotlin >= 2.4.20, which is part
of the separately planned toolchain migration. **It is not fixed and must not be dismissed.** Temporary mitigations,
defence in depth only: the Gradle build cache is kept out of the GitHub Actions cache and CI runs with
`--no-build-cache`; pull requests build with a read-only token and read-only caches; no remote build cache exists. The
advisory does not say which cache it concerns, so even these measures are not a confirmed mitigation. Residual risk: local
and high-privilege only (assessment section 5.3).

## 3. SDK 36 and 16 KB evidence (`SDK36_VALIDATION.md`)

| Evidence | Source | Status |
|---|---|---|
| Debug build, unit tests, lint, release APK and AAB | CI | **Verified** |
| Disposable-key signing and `apksigner` / `jarsigner` verification | CI | **Verified** |
| `zipalign -c -P 16`, AAB `PAGE_ALIGNMENT_16K`, 64-bit libraries 16 KB aligned | CI | **Verified** |
| Instrumented smoke test, API 36 x86_64, 4096-byte pages, with and without the constraints | CI | **Verified** |
| Instrumented smoke test on `Yamora_API36_16KB` (16384-byte pages, Windows 11): 1 test, 0 failures | Maintainer, local | **Reported by the maintainer** |
| App launch, core features and ML Kit translation on a Samsung Galaxy A73 5G (API 36, 4096-byte pages) and on the 16 KB emulator | Maintainer, manual | **Reported by the maintainer** |
| 32-bit ML Kit libraries (`armeabi-v7a`, `x86`) are 4 KB aligned | CI | Verified; **accepted by decision** (the 16 KB requirement applies to 64-bit devices; ABIs and ML Kit unchanged) |
| Item-by-item device checklist (insets, keyboard, predictive back, notifications, backup, RTL, palettes) | | **Not itemised**: not verified |
| Play Console pre-launch report; production signing | | **Not verified / not done** |

## 4. Deferred dependency updates

Dependabot PRs **#20** (kotlinx-coroutines 1.11.0), **#21** (Room 2.8.5) and **#22** (DataStore 1.3.0) stay open and
unmerged. Earlier CI showed #20 and #22 failing; #21 passed CI, but Room is the storage layer and needs its own
migration review. Standalone Gradle 9, AGP 9 and the Kotlin/KSP bumps were closed or ignored (`DEPENDENCY_POLICY.md`).

## 5. Future toolchain migration and deadlines

One coordinated PR sequence, not started and not approved: Kotlin >= 2.4.20 (2.4.21 conservative; clears alert #55),
AGP 9 with Gradle 9.6 or later (drop `kotlin-android`), matching KSP, Compose compiler and BOM, then the newer AndroidX,
Room, DataStore and coroutines. **Update (owner, 2027-01-01), after `TOOLCHAIN_MIGRATION_ASSESSMENT.md`:** the sequence
is split in two stages. **M3a** (approved, before M2): Kotlin 2.4.21, KSP 2.3.16 and Room 2.7.2 only. **M3b** (a separate
assessment after M2, before M4): AGP 9 and Gradle 9, the Compose BOM, AndroidX, DataStore, coroutines,
kotlinx-serialization and Room 2.8 (roadmap §5, M3). Remove the lines of `gradle/security-constraints.txt` as the toolchain resolves patched
versions itself. Gradle's bundled Guava 32.1.2-jre is out of reach until Gradle itself moves.

| Date | Constraint | Basis |
|---|---|---|
| 31 March 2027 | Protobuf Java 3.25.x maintenance support ends | Maintainer-provided (official page not reachable by the automation) |
| 1 July 2027 | Netty 4.1 end of life | Maintainer-provided (same caveat) |
| About August 2027 | Google Play is expected to require targetSdk 37; the large-screen opt-out ends at API 37 (adaptive layouts needed) | Expectation from the API 36 pattern: **not verified**; re-read the Play requirements page |

## 6. Outstanding release validation

Not infrastructure blockers, but required before a public release: the item-by-item device checklist
(`SDK36_VALIDATION.md` section 7); Play Console pre-launch report; Play App Signing and the production key (never used in
this work); store listing and data-safety forms; a re-check of advisories at release time.

## 7. Freeze

Infrastructure is frozen. No Kotlin, AGP, Gradle or application dependency upgrade, and no change to the security
constraints or CI hardening, unless a material security or compatibility issue arises. Alert #55 stays open. PRs #20, #21
and #22 stay deferred. Phase B (product UI) proceeds.
