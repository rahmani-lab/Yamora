# Yamora — UI/UX Roadmap

**Version:** 0.1 · **Status:** Proposed execution plan for approved Modern Premium direction

## 1. Objective and scope

Deliver a polished, accessible and reliable consumer learning experience for Android, with a design foundation suitable for future iOS. Preserve current learning functionality, user data, theme choices, localization and offline-first behavior. This workstream complements Software Stabilization, Learning Analytics and Personalized Intelligence; it does not depend on completing all three before an Android release.

No release dates are assumed. Stage gates below define readiness rather than deadlines. Prioritize user value and reliability over the number of redesigned screens.

## 2. Stages and acceptance gates

| Stage | Status | Deliverables | Exit criteria |
|---|---|---|---|
| 01 — UI/UX Audit | Initial report available | Existing UI inventory, theme and component audit, issues and iOS coupling | Confirm report against target branch; capture actual screen baselines, including dark and RTL. |
| 02 — Visual Identity & Art Direction | Modern Premium approved; concepts pending | Moodboard, visual alternatives, representative screen concepts | Project maintainers approve coherent visual direction and representative layouts; accessibility and multilingual constraints considered. |
| 03 — Design Documentation | Drafts prepared | Vision, system specification, roadmap | Review and approve scope, preservation rules and candidate decisions; record unresolved items explicitly. |
| 04 — Design Tokens & Foundations | Phase A implemented (pull request open; CI and on-device checks pending) | Approved token schema and values, Android mappings, theme previews | No unapproved visual changes; token mappings validated; palette/surface options preserved; semantic roles independently tested. |
| 05 — Component Library | Not started | Shared components, previews and state contracts | Components handle normal, disabled, selected, loading, error and applicable RTL/large-text states; regressions checked. |
| 06 — Screen Redesign | Not started | Screen specifications and incremental implementation | Key learning flows pass acceptance tests; all existing features accounted for; no unintended data or scheduling changes. |
| 07 — Motion & Micro-interactions | Not started | Motion/haptic policy and implementation | Responsive, interruptible interactions; reduced-motion alternatives; haptics optional; no study interruption. |
| 08 — Accessibility & Quality Assurance | Not started | Test matrix, visual checks, beta findings | Release-blocking defects resolved; theme, language, accessibility, offline, backup and upgrade checks pass. |
| 09 — Final Polish | Not started | Refined assets, copy, release visuals and handoff | Cohesive UI reviewed on real devices; release candidate meets the release gate; remaining issues documented. |

Stages 02 and 03 may iterate together. Accessibility, stabilization and testing begin immediately, not at Stage 08. Screen work can be incremental after foundations are approved.

## 3. Immediate work: before modifying UI source

- [ ] Verify target branch and record the commit SHA for the baseline audit.
- [ ] Capture current Home, Review, Decks/Browse, Add/Edit Card, Smart Practice, Writing Practice, Reader, Statistics, Settings and backup/import screens.
- [ ] Capture representative states: empty, populated, loading, error, offline, no AI key, light/dark, RTL and larger text.
- [ ] Map primary navigation, screen routes and user tasks; identify high-friction interactions.
- [ ] Produce two or three Modern Premium concept variations for Home, Review and Vocabulary Library; compare visual hierarchy, typography, action clarity and theme behavior.
- [ ] Extend the chosen concept to Reader, Smart Practice and Statistics; review real multilingual strings and content.
- [ ] Approve final palette strategy, typography, spacing, shapes, icon direction and component treatments.
- [ ] Update the design system and create `tokens/tokens.json` only after approval.

**Current next step:** gather screenshots of the existing app and compare representative visual concepts. Do not start a screen rewrite from the audit alone.

## 4. Prioritized engineering backlog

| ID | Priority | Work item | Acceptance / verification |
|---|---|---|---|
| DS-01 | P0 | Independent semantic feedback colors | Correct, warning and error states do not change meaning with brand selection; label/icon redundancy; contrast tested. |
| DS-02 | P0 | Spacing, shape, icon and sizing tokens | Approved shared scale; repeated arbitrary literals removed from redesigned components; justified exceptions retained. |
| DS-03 | P0 | Card hierarchy and surface rules | Ordinary cards, interactive cards and overlays use coherent hierarchy in all themes. |
| DS-04 | P0 | Typography and bidirectional content | Shared content style policy; mixed-script text, reader scaling and long translated strings verified. |
| DS-05 | P0 | Touch targets and semantics | Verify 40dp tree controls and all frequent actions; accessible names, states and focus order. |
| DS-06 | P1 | Consolidate duplicated patterns | Extract compatible disclosure, tree, notice, labeled-row, dropdown and switch patterns; preserve feature behavior. |
| DS-07 | P1 | Icon and disclosure standard | One coherent icon family/usage policy; RTL and selected state verified. |
| DS-08 | P1 | Motion and optional haptic feedback | Approved timing and reduced-motion behavior; no delay to actions; haptics respect user settings. |
| DS-09 | P1 | Splash and launcher consistency | One documented brand source; platform startup behavior validated; no avoidable color flashes. |
| DS-10 | P1 | Portable foundations | Platform-neutral values and derivation rules documented; Android APIs remain platform adapters. |
| DS-11 | P1 | Visual regression and component catalog | Representative previews and repeatable screenshot checks integrated with existing test/build workflow. |

**Phase A status (design foundations, no screens redesigned):** DS-01 semantic status/grade colours defined and contrast-tested; DS-02 spacing, radius, icon and size tokens in `tokens.json` and Kotlin (screens not yet migrated); DS-03 `YamoraCard` surface rules; DS-04 type scale codified, system-font policy and Inter evaluation documented; DS-05 48 dp targets in the new components (the 40 dp tree controls are left for the Decks phase); DS-10 `tokens.json` plus a parity test; DS-11 previews and Compose `@Preview`s. DS-06 to DS-09 are untouched. Implementation phases: A foundations, B global UI and pilot screens (navigation, top bars, Home, About), C core learning (Review, Add/Edit), D knowledge management (Browse, Decks, workspaces), E intelligent tools (Reader, Smart Practice, Writing), F progress and preferences (Statistics, Settings), G final polish (motion, haptics, accessibility, RTL, performance). Each phase is a separate pull request awaiting approval.

P0 = foundation or release-critical issue; P1 = important improvement scheduled by risk and value. Verify every audit finding before implementation. Priority does not imply a confirmed bug.

## 5. Screen redesign sequence (proposed)

| Wave | Screens / flows | Key acceptance checks |
|---|---|---|
| A — Daily learning | **Home (Phase B1: complete, device-approved, see `HOME_SCREEN_PROPOSAL.md` §12.4)**; Review/flashcards; rating controls | Clear next action; reveal and ratings work; scheduling and history behavior unchanged; fast, accessible input. |
| B — Vocabulary management | **Decks (Phase B2: hierarchical deck system — approved 2026-12-07, Option C, phases B2.0–B2.7, see `HIERARCHICAL_DECKS_CONSULTATION.md` §11; B2.0 to B2.5 done and device-accepted (data safety, tree engine, repository operations, v10 migration, recursive Decks UI, hierarchy management); B2.6, B2.7 and Merge and Group Decks remain, see [`PHASE1_RELEASE_ROADMAP.md`](PHASE1_RELEASE_ROADMAP.md))**; Browse; Add/Edit Card; lookup and card viewer | Capture, search, hierarchy, editing, pronunciation and destructive confirmations remain usable. |
| C — Applied learning | Smart Practice; Writing Practice; Reader; reading library/books | Clear tasks and feedback; correct/incorrect states; comfortable long reading; offline/AI failure recovery; no lost edits. |
| D — Progress and trust | Statistics; Settings (with the mandatory **Settings search** and **offline translation management**, §8.4); workspace; backup/export/import (with the **restore-completion summary**, §8.4, and the **migration repair summary**, §8.5); Help | Clear metric definitions; settings persist; selective backup/restore verified; full localization and clear confirmations. |

This is not a complete route inventory; reconcile with the actual application before finalizing scope. For each screen specification, record purpose, primary/secondary actions, current feature parity, navigation, component use, states, accessibility, theme examples and acceptance tests. Changes to feature behavior or navigation require explicit product review.

### 5.2 Phase B2 — Hierarchical deck system (decided 2026-12-07)

The recursive deck hierarchy is a **mandatory core requirement** (any depth; a deck may hold cards, sub-decks or
both). Strategy: **Option C** — data integrity and domain correctness first, then the Modern Premium recursive Decks
UI; no temporary two-level UI. Phases, each a separate reviewed PR with a verification report before the next:

| Phase | Scope | Status |
|---|---|---|
| B2.0 | Room v9 schema baseline; permanent integrity diagnostics and regression tests | **done** (PR #33; `docs/engineering/HIERARCHY_BASELINE.md`) |
| B2.0.1 | Atomic restore safety hotfix (HD-10; data safety before features) | **done** (PR #34; `docs/engineering/RESTORE_SAFETY.md`) |
| B2.0.2a | Recovery backup engine (pre-restore / pre-merge safety backup) | **done** (PR #38; `docs/engineering/RECOVERY_BACKUP_ENGINE.md`) |
| B2.0.2 | Concurrent-write safety (PR #39), atomic merge (PR #40), compact recovery files (PR #41), CI reliability (PR #43) | **done** |
| B2.0.2b | Recovery backup UI and integration | **done** (PR #42; approved after physical-device validation on a Galaxy A73 5G, 2026-12-08; `docs/engineering/RECOVERY_BACKUP_UI.md`) |
| B2.0.3 | Legacy `persianMeaning` import compatibility (full backup, JSON and CSV card exports) | **done** (PR #44; `docs/engineering/LEGACY_BACKUP_COMPATIBILITY.md`) |
| B2.1 | Iterative, cycle-safe tree domain engine | **done** (PR #45; `docs/engineering/TREE_DOMAIN_ENGINE.md`; pure Kotlin, wired in by B2.2) |
| B2.2 | Subtree-aware repository operations (study, delete, move, validation; recursive CTEs) | **done** — physical-device acceptance **passed** on a Samsung Galaxy A73 5G against `a044aa1` (owner, 2026-12-11). The two-level Decks UI is accepted as a temporary limitation; R1–R5 remain mandatory for B2.4/B2.5. Subphases: B2.2a (PR #46: one hierarchy semantics in SQL and the engine, helper replacement) **done**; B2.2b (PR #47: subtree study scope and counts) **done**; HD-16 duplicate-deck-id fix (PR #48: full-backup readers refuse repeated deck ids) **done**; B2.2c (PR #50: previewed, revalidated, atomic deck deletions and moves; truthful Decks dialogs) **done**; full-backup identity validation (PR #51, HD-17: every table's repeated identities refused before any write; `docs/engineering/BACKUP_IDENTITY_VALIDATION.md`) **done**; restore/merge cancellation reporting fix (PR #52: a committed operation is never reported as cancelled; `docs/engineering/RESTORE_SAFETY.md` §7) **done** (`docs/engineering/HIERARCHY_REPOSITORY_OPERATIONS.md`) |
| B2.3 prep | Historical schema reconstruction (v1a, v1b, v2–v8, with provenance), historical backup-format fixtures, `persianMeaning` adapter; FK/transaction rebuild experiments | **done** (historical migration compatibility completed; the manual-only export workflow is kept for reproduction, `docs/engineering/HISTORICAL_SCHEMA_EXPORT.md`). `persianMeaning` adapter and v1a fixtures **done** (B2.0.3); FK/transaction experiments **done** in B2.3 (`MigrationSafetyExperimentsTest`); build-based export of v1a, v1b and v2–v8 **done** (v5 and v6 are disclosed patched builds; `app/src/test/resources/legacy/historical-schemas/PROVENANCE.md`) (`docs/engineering/V10_MIGRATION.md` §7, `HISTORICAL_DATABASE_VERSIONS.md`) |
| B2.3 | v9 → v10 repair + self-FK migration (`NO ACTION`; never `CASCADE` or `SET NULL`, confirmed by R3); minimum import/restore validation | **done**: PR #58, merged 2026-12-12 (`57c346a`). Physical-device migration acceptance **passed** (Galaxy A73 5G, 2026-12-12), and combined acceptance with NAV-01 **passed, 26 / 26** (`docs/engineering/V10_MIGRATION.md` §11) |
| B2.4 | Recursive Modern Premium Decks UI (Calm List): every level visible; unified **Deck / Sub-deck** terminology (R4); workspace overview (decks, cards, progress) and deck search across every level with full paths (R5, `HIERARCHICAL_DECKS_CONSULTATION.md` §11.6) | **done**: B2.4e final physical-device acceptance **passed** (owner, 2026-12-27, commit `aacd6ba`), merged with PR #73. Design approved 2026-12-12 (`B2.4_RECURSIVE_DECKS_PROPOSAL.md`, version 2). Progress: **B2.4a done** (PR #62, `4adcbdc`; `docs/engineering/B2.4A_PRESENTATION_ENGINE.md`). **Home statistics correction done**: PR #63, `93c90d0`, physical-device acceptance passed 2026-12-18 (`docs/engineering/HOME_DAILY_REVIEW_ELIGIBILITY.md`). **B2.4b authorised** 2026-12-18; implemented in PR #66; **physical-device acceptance passed with non-blocking follow-ups** (owner, 2026-12-19, commit `31501cf`; `docs/engineering/B2.4B_RECURSIVE_DECKS_SCREEN.md` §8); **merged** with PR #66 (`ed4434f`, 2026-12-19). Follow-ups FU-1 to FU-4: `PHASE1_FOLLOW_UPS.md`. **B2.4c approved** 2026-12-19 (P-1 to P-4; `docs/engineering/B2.4C_PLAN.md`); implemented in PR #69; **physical-device acceptance passed** (owner, 2026-12-20, verification commit `3b5a557`, after the drill-in correction B2.4c-UX-01; `docs/engineering/B2.4C_FOCUSED_DECK_VIEW.md` §7); **merged** with PR #69. Deep deck navigation (requirement 1 of the Phase 1 requirements register, §8.7) is delivered for the Decks screen; the management flows' deep navigation remains B2.5. The owner accepted the corrected stack bound (5 entries on Home › Decks › focus › card list › card editor; hierarchy depth unrestricted). **B2.4d approved** 2026-12-20 (S-1 to S-6; `docs/engineering/B2.4D_PLAN.md`); implemented in PR #71 (`docs/engineering/B2.4D_DECK_SEARCH.md`); **physical-device acceptance passed** (owner,
2026-12-21, acceptance commit `57c47bc`, including the Restore/Undo stale-dataset protection added before acceptance;
the report's §6); **merged** with PR #71. Recursive deck search (requirement 2 of the Phase 1 requirements register,
§8.7) is delivered; Settings search remains wave D. The 50,000-sibling search-index finding is **closed**: 37 ms on the API 36 emulator and 15 ms on API 26 after an optimization with identical answers; the 120 ms target is unchanged. **B2.4e approved** 2026-12-21 (`docs/engineering/B2.4E_PLAN.md`; E-4 revised: in-scope blocking findings are resolved within the PR); implemented in PR #73: the §10 traceability gaps closed with end-to-end tests, the unmeasured first-presentation target measured (met), and the consolidated physical-device package; then, from the phone's findings, a release-like benchmark build, a production Baseline Profile (AndroidX ProfileInstaller, owner-approved) and a faster start of the Decks screen's data; the completion record is `docs/engineering/B2.4_COMPLETION_REPORT.md`. **Performance verification passed on the phone** (2026-12-27, Galaxy A73 5G, Android 16, commit `aacd6ba`; evidence `34908592…` verified): the primary 300 ms targets are met in every compilation state; the in-app Home → Decks first opening (320.8 ms) is proposed as a non-blocking limitation, with the target unchanged. The owner approved PL-1 as non-blocking (X-1) and a narrow CI exception for the emulator-only in-app benchmark (X-2), and acknowledged the documented limitations (X-3), on 2026-12-27. **Final acceptance passed** (owner, 2026-12-27): the mockup and accessibility, Home and Decks regression and TalkBack checks all pass, 9 of 9 UI regression checks, 27 of 27 benchmark runs, user data restored; the isolated API 36 emulator primary-run outlier (644.9 ms) accepted as PR-specific (X-4), with the primary gate unchanged. FU-1 to FU-4 remain open. B2.5 retains R1–R4 in full (nested creation at every level, Move to… including promotion, parent-deletion safeguards). |
| B2.5 | Management actions, deep navigation, breadcrumbs, path pickers, deck search. **B2.5a** (repository, no schema change): an explicit destination for preserved descendants, previewed and stale-protected moves, a valid-destination listing, a sibling-name check. **B2.5b** (UI): Add sub-deck at every level in both workspace modes (R1), Move to… (top level included) with picker and preview (R2), a delete dialog requiring an explicit destination choice among four, with no silent or destructive preselection, plus a separate direct-card decision (R3) | **done**: **final physical-device acceptance passed** (owner, 2026-12-31, Galaxy A73 5G, Android 16, commit `8898f7c`), B2.5-UX-01 included and **closed**; merge approved by the owner on 2026-12-31 and **merged with PR #74**. B2.5a and B2.5b as one integrated milestone in PR #74 (`docs/engineering/B2.5_HIERARCHY_MANAGEMENT.md`; evidence register §11). R1: Add sub-deck on every deck at any depth; R2: Move to… with a searchable, path-labelled picker of valid destinations only, a precise revalidated preview and promotion to the top level; R3 in full: four explicit choices for the sub-decks, nothing preselected, a separate choice for the deck's own cards, Delete only with the precise preview; decision 1.7: a sibling-name warning only. No schema change (v10), no backup-format change. The excluded-parent question (owner, 2026-12-12) is decided: **not inherited** (D-9, approved by the owner 2026-12-29). The API 26 emulator outlier of 623.9 ms on the acceptance commit is accepted as PR-specific, conditional on physical-device acceptance (X-5; the gates unchanged). Three Phase 1 requirements are tracked from it (§8.7, rows 10–12). **Physical-device acceptance passed** (owner, 2026-12-30, Galaxy A73 5G, Android 16, commit `8b5f5db`), with one UI finding: B2.5-UX-01, the destination picker's last row hidden by the navigation bar. It was fixed in PR #74: the shared picker's window is sized and placed between the system bars (a full-width Compose 1.7 dialog was as tall as the whole screen on Android 15+). The owner verified it on the device on 2026-12-31 in both navigation modes, with the keyboard, right to left and a large font (report §9.2, §10). Merge and Group Decks was registered from it (§8.7, row 13). X-5, D-9 and every performance target and gate are kept as recorded. Previously: sequence approved 2026-12-09 (`docs/engineering/HIERARCHY_REPOSITORY_OPERATIONS.md` §7.4) |
| B2.6 | Hierarchy-aware import/export, previews, resource safeguards; **hierarchical full-backup merge** (mandatory, `HIERARCHICAL_DECKS_CONSULTATION.md` §11.7, HD-18) | **implemented in PR #76**, **device-accepted 2027-01-01** (awaiting the owner's decisions and merge approval; `docs/engineering/B2.6_HIERARCHICAL_BACKUP.md`); **approved as milestone M1** (owner, 2026-12-31) of [`PHASE1_RELEASE_ROADMAP.md`](PHASE1_RELEASE_ROADMAP.md), together with the Backup & Restore information of §8.7 row 7 and the merge semantics of OD-9; **authorised to start** |
| B2.7 | Integration, migration, performance and device validation | planned: **approved** (owner, 2026-12-31): its hierarchy validation joins milestone M2 (advanced deck operations), its whole-app part the final validation M9 ([`PHASE1_RELEASE_ROADMAP.md`](PHASE1_RELEASE_ROADMAP.md), OD-1) |
| — | **Merge and Group Decks** (mandatory Phase 1 requirement, §8.7 row 13): merge selected decks' cards into a new deck, or group selected decks under a new parent, from a multi-selection hierarchy, with preview, confirmation, transactional execution and stale-dataset protection | **registered** 2026-12-30 for a separate integrated milestone; not started. **Approved as milestone M2** (B2.7, advanced deck operations; owner, 2026-12-31) of [`PHASE1_RELEASE_ROADMAP.md`](PHASE1_RELEASE_ROADMAP.md) |

**Mandatory hierarchy requirements R1–R4** (owner, 2026-12-09, from B2.2 device testing) are recorded in
[`HIERARCHICAL_DECKS_CONSULTATION.md`](HIERARCHICAL_DECKS_CONSULTATION.md) §11.5:
* R1 arbitrary depth, with cards and sub-decks in any deck, in both workspace modes;
* R2 move and re-parent any deck with its subtree;
* R3 deleting while keeping descendants, with an explicit destination;
* R4 one Deck / Sub-deck concept.

They are assessed against the code in
[`HIERARCHY_REPOSITORY_OPERATIONS.md`](../engineering/HIERARCHY_REPOSITORY_OPERATIONS.md) §7. The requirements, the
assessment and the B2.3 → B2.4 → B2.5a → B2.5b → B2.6 → B2.7 sequence were approved on 2026-12-09.

B2.2 is not reopened for them. Its automatic promotion of kept lessons is acceptable in the interim. B2.2's
physical-device acceptance against `a044aa1` passed on 2026-12-11.

Every hierarchy and migration PR needs a green instrumented run on API 26 and API 36 on its final head (review rule).
Decisions, semantics, dependent-entity impact and testing requirements: [`HIERARCHICAL_DECKS_CONSULTATION.md`](HIERARCHICAL_DECKS_CONSULTATION.md) §11.
Decks design decisions D1–D15: [`DECKS_SCREEN_PROPOSAL.md`](DECKS_SCREEN_PROPOSAL.md) §8. Persian Home descriptions: shortened texts kept
([`LOCALIZATION_REVIEW_OUTSTANDING.md`](LOCALIZATION_REVIEW_OUTSTANDING.md) §1).

## 5.1 Phase B design direction (recorded from the Phase A design review)

**Approved in the Phase A review** (visually, subject to technical verification and the contrast sign-off in `DESIGN_SYSTEM.md` §11.3): Indigo Mist across all four concrete surface modes; the four existing palettes preserved with Indigo Slate still the default; the primitive / semantic / component token architecture; the typography and spacing foundations with system fonts for now; card shapes, subtle borders and restrained elevation; primary and secondary buttons; semantic status chips; progress indicators; feedback banners.

**Not approved as implementation references:** the conceptual Home and About mockups (`docs/design/previews/05-conceptual-home-superseded.png`, `06-conceptual-about-superseded.png`). They are marked **superseded**; Phase B follows the direction below. Nothing here is implemented in Phase A, and Phase B starts only with explicit approval.

### Home screen

> **Superseded for Home (maintainer decision, Phase B1 review):** Home focuses on learning actions and has **no** "Today's progress" section, circular ring, progress percentage, reviews-today count or day streak. Those belong to Stats and to the Statistics and Learning Analytics phases. The progress requirements below (hierarchy item 6, the "Today's progress" bullet and the related empty cases) no longer apply to Home; see [`HOME_SCREEN_PROPOSAL.md`](HOME_SCREEN_PROPOSAL.md) for the revised hierarchy.


The Phase A concept was clean but too generic; aim for a more distinctive, refined Modern Premium learning experience. Hierarchy, top to bottom:

1. Approved Yamora wordmark and workspace access.
2. Compact active workspace selector.
3. Context-aware learning heading.
4. Prominent primary learning card.
5. Reading and Smart Practice action cards.
6. Daily progress and current streak.
7. "Add a card" action, wherever currently supported.
8. Bottom navigation.

Requirements:
- Keep the navigation order **Home, Decks, Browse, Stats, Settings**.
- Real icons, not placeholder squares.
- Keep the existing daily-progress and streak information, all existing actions and all workspace-specific behaviour (for example Smart Practice stays language-workspace only).
- Show the **due** and **new** card counts separately.
- The primary learning button is full-width inside its card.
- Reading and Smart Practice each get a distinct icon and a short supporting description.
- **Today's progress** (approved wording; never "Daily goal"). Keep the existing calculation: reviews completed today ÷ (reviews completed today + cards still due), as the Home screen computes it today. Show the completed reviews, the remaining due reviews and the current streak from real application data. A compact **circular** progress indicator is an approved visual direction.
- Handle the empty cases gracefully, with no division by zero and nothing invented: no reviews and nothing due → an empty ring with a neutral "nothing due" message; reviews done and nothing left → a full ring; nothing done yet with cards due → an empty ring with the due count. Strings localised in all 10 locales.
- **No daily-goal setting and no invented targets or progress data.** The old mockup's "Today's goal 8 / 20" was invented and must not be reproduced; a configurable daily learning goal may be considered later only as a separately approved learning feature.
- Avoid heavy shadows, gradients and decoration.
- Remove the permanent "Everything works offline" banner. Show an informational banner only when it is useful in context, and distinguish core offline functionality from optional online services.
- No invented metrics, functionality or learning recommendations.

### About screen

Calm, refined and spacious, in the Indigo Mist direction:
- Centred approved Yamora brand lockup.
- "Open Source · Free Forever".
- An accurate product description.
- The application version, resolved dynamically.
- MIT project license; maintainer: Rahmani Lab.
- A clearly identifiable GitHub button linking to the official repository.
- Accurate open-source dependency licence information, where available.
- Privacy information only when valid content is available.
- Optional footer: "Premium quality is not a premium feature."

New or changed strings must be localised in all 10 locales, and the live About description stays as is until Phase B.

### 5.2 Phase A sign-off and tracked follow-ups

- **Indigo Mist approved** with its derived colours (primary `#3B5BDB`, secondary `#4F6190`, primary container `#E0E8FA`, soft surface `#EBF0F6`, canvas `#F8F9FC`, surface `#FFFFFF`, border `#D5DAE4`, text `#0F172A` / `#475569`, dark primary `#748FFC`) and its Clean Light / Warm Paper / Material Dark / AMOLED adaptations, subject to on-device validation. Indigo Slate stays the default; the four original palettes are preserved.
- **Contrast corrections to implement** (approved as candidates, recalculated in `DESIGN_SYSTEM.md` §11.3; localized semantic roles, no palette changes, no scheduling or rating-meaning changes):

| Item | Candidate | Implement in |
|---|---|---|
| Teal small text on Warm Paper soft cards (`accentText`) | `#0F746C` | **Implemented in Phase B1** (role `accentText`, used on Home); About and the other shared components adopt it in their own phases |
| Terracotta small text on Warm Paper soft cards (`accentText`) | `#BA3E0C` | **Implemented in Phase B1** (same role) |
| Light `hard` rating fill (`srs.hard`) | `#CD6A00` | **Phase C** (Review rating buttons) — Phase B if a rating colour appears earlier |
| Light `good` rating fill (`srs.good`) | `#2D9641` | **Phase C** (same) |

  Acceptance: extend `TokensParityTest` / `ThemeContrastTest` / `SemanticContrastTest` (accent text ≥ 4.5:1 on all tiers, rating fills ≥ 3:1 against every light surface, labels ≥ 4.5:1), and rebuild the rating buttons' pressed state so labels stay ≥ 4.5:1.
- **Daily progress:** see §5.1 (Today's progress, existing calculation, no daily goal).
- On-device validation (Indigo Mist on all four surfaces, RTL, large font scale, TalkBack) is required before final acceptance of Phase A.

## 6. Working method and repository structure

```text
docs/design/
  DESIGN_VISION.md
  DESIGN_SYSTEM.md
  UI_UX_ROADMAP.md
  tokens/tokens.json       # after approval
  components/             # component contracts
  screens/                # screen specifications
  references/             # screenshots and concepts, no private user data
```

Use small reviewable branches/PRs. Prefer a baseline snapshot, then foundations, then reusable components and screen-by-screen adoption. Keep unrelated refactors separate. Suggested sequence: specification -> concept approval -> implementation -> previews/tests -> review -> merge. Document changed decisions in the relevant specification and PR. Do not overwrite or migrate user data for a cosmetic change. If a database change becomes necessary, treat it as a separate reviewed migration with backup/upgrade tests.

## 7. QA and release gate

| Area | Required verification |
|---|---|
| Functionality | Add/edit/search, deck operations, review and ratings, reader lookup, practice, settings and backup/import flows. |
| Themes | All 20 resolved palette/surface combinations (5 palettes × 4 surface modes); SYSTEM light/dark switching; persisted choices. |
| Languages | All 10 supported UI locales; representative mixed-script content; full RTL checks for Persian and Arabic. |
| Accessibility | Screen reader, labels/roles/states, focus, larger text, touch targets, contrast and reduced motion. |
| Reliability | Offline/no key, network errors, retry, interruption/restart, large vocabulary datasets, upgrades, backup/restore. |
| Performance | Compare startup, review responsiveness, scrolling and memory use with baseline on representative devices; investigate meaningful regressions. |
| Visual quality | Real-device screenshots and concept comparison; consistency of typography, spacing, status and navigation. |
| Beta | Observe representative learners performing common tasks; resolve high-severity issues and review feedback. |

Release readiness: no known blocking crash, data-loss issue, security/privacy issue or unusable core learning flow; regression tests pass; high-severity accessibility blockers fixed; other defects documented and reviewed. Prepare store listing, privacy disclosures, assets and distribution checks separately using current platform requirements when approaching release. No claim of store approval is made here.

## 8. Relationship to the wider product roadmap

- Software Stabilization: continuous prerequisite for safe incremental redesign and release.
- Learning Analytics: define local data and metric contracts separately; UI displays only valid, interpretable metrics. Avoid adding telemetry or collecting personal data without review.
- Personalized Intelligence: introduce new recommendations and practice experiences only when useful; keep existing learning flows usable without external AI.
- Android Release: release a polished, stable product without waiting for speculative advanced intelligence.
- iOS Expansion: reuse design principles and approved tokens; defer platform implementation decisions to a separate architecture review.

### 8.1 Product decisions recorded (maintainer, 2026-12-09)

- **The brand name Yamora is final.** The previously considered rebrand has been abandoned. The repository
  (`rahmani-lab/Yamora`), applicationId, namespace (`com.rahmanilab.yamora`) and brand identity stay as they are.
- **Licence:** a possible move from MIT to GPLv3 is **under consideration only**. No licence change is authorised; the
  project remains MIT-licensed until a decision is recorded here.
  **Decided (owner, 2026-12-31, OD-6): MIT is retained for Yamora 1.0; no relicensing.**

### 8.2 Mandatory future requirement: Standalone Dictionary / Word Lookup

Recorded 2026-12-09 as a **mandatory future product requirement**. It is not part of the hierarchical deck work (B2)
and is not to be implemented until it has been scheduled.

**Phase 1 (owner, 2026-12-31):** the **Standalone Offline Dictionary** is an approved, mandatory Phase 1 requirement for
Language Learning workspaces (register row 14). It is approved for milestone M5 of
[`PHASE1_RELEASE_ROADMAP.md`](PHASE1_RELEASE_ROADMAP.md). Before M5, openly licensed offline data sources are assessed (OD-2).

- **Availability:** only in **Language Learning** workspaces.
- **Purpose:** users can look up words **without creating flashcards**.
- **Saving:** saving a lookup result as a flashcard is **optional and explicit**, never automatic.
- **Reuse:** prefer reusing the existing lookup infrastructure (Quick Lookup and the dictionary/AI lookup services)
  over building a parallel one.
- **Design constraints:** offline-first and lightweight.
- **Still open, for a future architectural consultation:**
  - providers;
  - offline language packs;
  - UI placement;
  - the implementation phase.

### 8.3 Future product-review items (recorded 2026-12-09; no change now)

Two existing behaviours came up during B2.2 acceptance. They are recorded for a future product review and are **not**
to be changed until a decision is recorded here. Both predate B2.2, and B2.2 left them unchanged.

1. **Home counts versus study-deck exclusions.**
   * **Today:** Home's *Due* and *New* count every deck of the active workspace, at every depth. They ignore the
     Settings → *Study decks* exclusions. *Start review* (the global session) leaves excluded decks out.
   * **Effect:** with exclusions, Home can show more cards than the session it starts holds.
   * **Example:** Home shows *Due 19 / New 20*, and the session holds 13 + 16 cards.
   * **Already documented in:** `HIERARCHICAL_DECKS_CONSULTATION.md`.
   * **To decide:** whether Home should count what *Start review* would queue, or label its numbers as workspace
     totals.
   * **Decided (owner, 2026-12-31, OD-10):** Home's review counts represent the actual review queue and respect the
     exclusions; raw deck and subtree counts stay, clearly labelled, distinct from daily eligibility and limits. In M4.
2. **A merge always adds into the active workspace.**
   * **Today:** merging a full backup puts every card into the deck of the same name in the **active** workspace,
     whichever workspace it came from. Missing decks are created there at the top level, so the backup's hierarchy is
     not recreated.
   * Cards whose word and part of speech are already in that deck are skipped. Review history is not merged.
   * **Effect:** merging a backup with several workspaces gathers them all into one.
   * **To decide:**
     * whether a merge should match workspaces (by languages and name) or ask for a target;
     * whether it should recreate the deck hierarchy.
   * **Decided (owner, 2026-12-31, OD-9):** the hierarchical merge is approved, with explicit destination selection
     whenever a workspace or deck match is ambiguous; hierarchies are never silently flattened, existing cards never
     overwritten, scheduling and review history never discarded; the preview and the committed result agree. In M1
     (B2.6).

### 8.4 Mandatory future UX requirements from B2.2 device testing (owner, 2026-12-10)

These are recorded for their redesign phases and are **not implemented in B2.2**. They don't change the database
migration plan, the learning algorithms, the branding or the licence.

1. **Deck overview and search.** This is B2.4, coordinated with B2.5: a workspace overview, search across every level,
   full paths, identical names told apart, no double counting, and RTL. See `HIERARCHICAL_DECKS_CONSULTATION.md`
   §11.6 (R5).
2. **Restore-completion summary** (Backup & Restore redesign, wave D). It reports the **committed** result: cards,
   decks, workspaces and review records restored or added; the recovery backup's status; and whether Undo is
   available. Today there is only a temporary English-only message and no persistent summary. Details are in
   `docs/engineering/RECOVERY_BACKUP_UI.md` §9.

   **Localized success messages** (owner, 2026-12-10; same redesign). The restore and merge success messages, and the
   other operation results, must not stay hardcoded in English. Today the repository returns them as finished English
   sentences. In the final multilingual product they come from string resources in every supported locale, with
   plural-aware wording, built from the structured result.
3. **Global Settings search** (Settings redesign, wave D; mandatory). It:
   * searches setting titles, descriptions, section names and keywords. The keywords are kept as translatable string
     resources so that every locale has its own search terms;
   * works in the app's current language;
   * opens the matching section and scrolls to and highlights the setting;
   * works entirely **offline**, from an index built from the app's own resources, with no new dependency;
   * respects what each workspace offers: Language-Learning-only settings, such as pronunciation and "Show phonetic
     on cards", are neither found nor offered in General Learning workspaces;
   * keeps accessibility (names, focus moved to the result) and RTL.

   Today, settings sit in collapsed sections that open one at a time. For example, *New cards per day* is under
   **Study** ("Daily goal & review options"), which is why it is easy to miss.
4. **Offline translation management** (Settings redesign, wave D). It replaces the long language list with a compact,
   searchable manager:
   * search by language name, in the app language and in the language itself, and by language code;
   * **All / Downloaded / Available** filters;
   * the states **available, downloading, downloaded and failed**, with **retry** after a failure;
   * size and storage information where available;
   * **Download**, **Retry** and **Remove** actions, removal with confirmation;
   * language names in the user's language.

   Rules approved by the owner on 2026-12-10:
   * Reuse the existing ML Kit infrastructure: `OfflineTranslator` on ML Kit Translate 17.0.3, which already lists
     downloaded models and downloads and deletes them. Language names come from `java.util.Locale`.
   * Add **no dependency** solely to show download progress or model size.
   * When exact progress is unavailable, which is always the case with ML Kit today, show an **indeterminate** progress
     indicator. **Never display a fabricated download percentage.**
   * **Label estimated model sizes clearly as approximate**, for example "about 30 MB". ML Kit reports no model
     size.
   * Support every state: a download that fails shows the failure and offers **Retry**; a downloaded model can be
     removed; an interrupted download is not shown as downloaded.

### 8.5 Mandatory future UX requirement from the B2.3 review (owner, 2026-12-12)

**Migration repair summary.** When the v9 → v10 migration (`docs/engineering/V10_MIGRATION.md`), or a later one,
repairs invalid deck relationships, the user is told once, after the update, in the app's language. The summary
states:
* **what was repaired**: for example "a deck pointed to a deck that no longer exists", "a deck was its own parent",
  "decks pointed at each other in a loop", "a deck was linked to a deck in another workspace";
* **whether any deck changed position**, and which ones. Repaired decks move to the top level of their own workspace;
  decks the old screen could not show become visible;
* that **learning data was preserved** (cards, schedules, review history, tags, links), stated only when it was
  verified, as the migration verifies it before committing;
* **the number of repaired relationships**.

Rules:
* It is shown only when something was repaired.
* It never shows names or contents in logs. On screen it may name the user's own decks.
* It is dismissible, and it stays available later (for example under Settings → Data) until dismissed.
* It follows the localization rules of item 2 (string resources, plurals, RTL).
* It is accessible.

Not implemented in B2.3. Today the migration logs a non-sensitive summary (counts and deck ids) and stores nothing,
and a restore's result message states the count. The UI belongs to the Backup & Restore / Settings redesign (wave D),
together with the restore-completion summary (item 2 of §8.4). The migration would then also need to record its
summary persistently, for example in a small file written after the migration committed; that is part of the same
future work.

### 8.6 Defects and observations from the B2.3 device session (owner, 2026-12-12)

**NAV-01: bottom navigation cannot return to a tab. High priority; fixed and physically accepted.**
* PR #60 was merged on 2026-12-12 (`c0687c5`).
* Combined device acceptance with the v10 database passed **26 / 26** (`docs/engineering/V10_MIGRATION.md` §11.2).
* The record below is from the investigation.

* **Reported:** Home → Settings, after which Home did not respond; Decks → Home, after which Decks did not respond.
  System Back still worked.
* **Introduction point:** it predates B2.3. No file under `ui/` differs between `a044aa1`, PR #58's `f09cfbf` and main
  `a70d545`. The Home part arrived with B2.0.2 (`fb315b0`, 2026-12-07), which made a full restore or its undo call
  `clearBackStack` for Decks, Browse and Stats. The highlight part dates from the first commit.
* **Causes (reproduced on CI, API 26 and 36):**
  1. `clearBackStack` was called for every one of those tabs, saved or not. For a tab with no saved stack (never
     visited, on screen, or left with Back), the call corrupts Navigation 2.8.3's saved-state bookkeeping. A later Home
     tap then restores an older tab instead of showing Home, while Back still returns to Home. Without a restore or
     undo the bar works, which is why the first reproduction tests passed.
  2. The highlighted item followed the shown route's prefix. A deck opened from Decks (`browse?deckId=N`) therefore
     highlighted **Browse**, and tapping Decks after Home brought back that screen, still under the Browse highlight.
* **Fix:** the app records which tab stacks are saved, kept across process death, and clears only those. The
  dataset-generation invalidation is unchanged for every saved stack. The highlight follows the tab that owns the back
  stack. Per-tab state is still kept: a deck opened from Decks is still there on return, unless a restore replaced the
  data.
* **Tests:**
  * `TopLevelNavigationTest`: the real Navigation library, the app's routes, empty screens, no app data. It covers the
    reported and shortest failing sequences, plus 250 seeded random walks over tabs, nested screens, Back and dataset
    replacements, checking the owning tab and the highlight after every tap.
  * `TopLevelNavigationRulesTest` (JVM).
  * `BottomNavigationTest`, on the real app: all 20 directed transitions, repetition, reselection, Back, a nested
    Settings screen, a dataset replacement and recreation. Like `MainActivitySmokeTest`, it runs on an emulator.

**Deck counts after leaving a deck out of the global session (observation; no defect found).** The owner saw a deck
go from 5 / 2 due / 2 new / 3 of 5 learned to 5 / 0 due / 0 new / 5 of 5 learned after excluding it under *Study
decks*.
* The exclusion writes only the settings preference. No card, schedule or review log changes.
* The Decks counts do not consider exclusion at all. `StudyExclusionInvarianceTest` pins both.
* The second set of counts reflects the cards' stored schedules at that moment: all reviewed, none due.
* The owner confirmed on 2026-12-12 that the deck had been studied in between. This is consistent with normal review
  activity, and the immediate data-integrity concern is resolved.
* The exact causal link was not independently proven by comparing schedules and review logs.
* No further work is needed unless new evidence of unintended learning-state changes appears. The invariance test
  stays.
* **B2.4 requirement (deck overview):** keep five things visually and semantically distinct:
  * actual learning progress;
  * current study eligibility;
  * due counts;
  * new counts;
  * excluded status.

  Excluding a deck must never imply that its unlearned cards have been learned.

The hierarchy requirements R1–R5 (`HIERARCHICAL_DECKS_CONSULTATION.md` §11.6) remain mandatory for B2.4 and B2.5. The
hierarchy is not complete until they are accepted on a device.

### 8.7 Closure of B2.3 and NAV-01 (2026-12-12)

| Item | Result |
|---|---|
| B2.3, database migration v9 → v10 | **completed**: PR #58, merge `57c346a` |
| Historical migration compatibility | **completed**: build-exported v1a, v1b, v2–v8 with provenance. The manual-only export workflow is in PR #59 (merge `e1f262c`). Its reproduction on main is recorded below. |
| Physical database migration acceptance | **completed**, 2026-12-12 (`V10_MIGRATION.md` §11.1) |
| NAV-01 | **fixed and physically accepted**: PR #60, merge `c0687c5` |
| Combined functional acceptance (B2.3 + NAV-01, build `4550247`) | **26 / 26 passed** (`V10_MIGRATION.md` §11.2) |
| Final integrated main | ``e1f262c238dcb29c75f0b50c6798294af7b483e0` (after PR #59). Its code equals the accepted build `4550247`.` |
| Final integrated CI | on `e1f262c`: **309 / 309** JVM tests; **202 / 202** instrumented tests on API 26 and **202 / 202** on API 36; lint and debug APK build passed; `10.json` regenerated from nothing was byte-identical (SHA-256 `a81bac5465ff…`). Android CI run 48984922312, instrumented run 48984922423. |
| Historical workflow reproduction on main | `workflow_dispatch` on main, run 48984934790: **15 / 15 exports** match their committed provenance records. The check covered the schema SHA-256, commit, toolchain, wrapper checksum, the PATCHED or unmodified label and the resource patches. The v9 control equals `9.json`. The v9 job's first attempt failed because the Gradle Plugin Portal did not serve the KSP plugin, a download failure; it passed when re-run once. |

**Production-code equivalence.** `git diff 4550247 e1f262c` lists only two files, both from PR #59:
`.github/workflows/historical-schemas.yml` and `docs/engineering/HISTORICAL_SCHEMA_EXPORT.md`. Nothing differs under
`app/`, in the Gradle files or in the Android CI workflows. After PR #58 merged, PR #60's tree was byte-identical to
`4550247`. No file was deleted between `a70d545` and `e1f262c`. No new device build is needed.

**Remaining limitations** (from §11.1 and §11.2 of `V10_MIGRATION.md`; distinct from the passed tests):
* No field-by-field comparison of the before/after JSON backups.
* No separate signing-certificate output was supplied.
* The screen restored in check D4 was not recorded.
* `before-nav01.json` was not found, so restoring the exact pre-NAV-01 dataset was not shown.
* The logcat check covers only the buffer available at the time.

**Carried forward:**
* the hierarchical merge (B2.6, mandatory; HD-18);
* B2.4/B2.5 with R1–R5;
* the future requirements already recorded:
  * restore-completion summary;
  * migration repair summary (§8.5);
  * global Settings search;
  * offline translation management;
  * standalone Dictionary.

### 8.7 Phase 1 requirements register (owner, 2026-12-19)

The owner confirmed the requirements below for Phase 1. This register **maps each one to where it is already
planned**: it changes no milestone assignment, no phase scope and no approval. A phase still starts only with the
owner's authorisation. **The Phase 1 release roadmap** (approved by the owner on 2026-12-31, after B2.5) groups every open row into integrated
milestones toward Yamora 1.0, with the execution order and the owner's decisions OD-1 to OD-12:
[`PHASE1_RELEASE_ROADMAP.md`](PHASE1_RELEASE_ROADMAP.md). Each row below names its approved milestone. The non-blocking device findings are tracked separately in
[`PHASE1_FOLLOW_UPS.md`](PHASE1_FOLLOW_UPS.md) (FU-1 to FU-4).

| # | Requirement | Where it is planned (unchanged) |
|---|---|---|
| 1 | **Deep deck navigation** | B2.4c: focus routes, breadcrumbs, one-level-up Back, complete deep reachability (HD-01, HD-11; `B2.4_RECURSIVE_DECKS_PROPOSAL.md` §5, §9). B2.5: deep navigation in the management flows and path pickers (§5.2 above) — **delivered** in PR #74 (path-labelled, searchable pickers; full paths in the card editor and Quick Lookup), **device-accepted** 2026-12-31. |
| 2 | **Recursive deck search** and **Settings search** | Deck search: B2.4d (R5, §8.4 item 1; proposal §7). Settings search: §8.4 item 3, Settings redesign, wave D. **Approved milestone (2026-12-31): M7 (Settings search; deck search delivered).** |
| 3 | **Creating nested decks at any depth** | R1 (`HIERARCHICAL_DECKS_CONSULTATION.md` §11.5): B2.5b, *Add sub-deck* at every level in both workspace modes — **delivered** in PR #74, **device-accepted** 2026-12-31 (`B2.5_HIERARCHY_MANAGEMENT.md` §1, §9.2). |
| 4 | **Moving and promoting sub-decks**, with their cards and descendants | R2: B2.5a (previewed, stale-protected moves; valid-destination listing) and B2.5b (*Move to…*, top level included, with picker and preview). Promotion is a move to the top level. **Delivered** in PR #74, **device-accepted** 2026-12-31. |
| 5 | **Deleting a parent deck while preserving its descendants**, with an explicit destination | R3: B2.5a (an explicit destination for preserved descendants) and B2.5b (the delete dialog with an explicit destination choice, no silent or destructive preselection, and a separate direct-card decision). **Delivered** in PR #74 (all four destinations), **device-accepted** 2026-12-31. |
| 6 | **Searchable offline-translation language list** | §8.4 item 4: offline translation management, Settings redesign, wave D. **Approved milestone (2026-12-31): M5.** |
| 7 | **Improved Backup / Restore information** | §8.4 item 2: the restore-completion summary and localized result messages; §8.5: the migration repair summary. Backup & Restore redesign, wave D. **Approved milestone (2026-12-31): M1.** |
| 8 | **Accessibility and responsive layout improvements** | Stage 08 (Accessibility & QA); backlog DS-04 and DS-05; every redesign wave's acceptance checks (§5). The 200 % findings from the B2.4b device acceptance are FU-1 to FU-3. **Approved milestone (2026-12-31): M9, and each milestone's own checks.** |
| 9 | **Onboarding**, as described in `Yamora_Onboarding_and_Phase_Scope_v0.1_FA.md` | The owner's onboarding and phase-scope document (Persian, v0.1, 2026-12-19). It is in the repository as a product reference: [`docs/product/Yamora_Onboarding_and_Phase_Scope_v0.1_FA.md`](../product/Yamora_Onboarding_and_Phase_Scope_v0.1_FA.md) (added 2026-12-31, OD-12). **Phase 1** = completing the existing roadmap and product (quality, release readiness) **plus** onboarding. Its ten Phase 2 features (P2-01 to P2-10) are out of Phase 1, and must not block its release. The document moves no existing milestone (its §3). The onboarding milestone and its number are an open decision (its §12): **this register assigns none**. Its details (screens, profile questions, data scope) are proposals awaiting a code gap analysis and the owner's approval (its §11). **Approved milestone (2026-12-31): M8.** |
| 10 | **Study this deck only**: study a deck's own cards, without its sub-decks | Owner, 2026-12-29 (from the B2.5 close-out). Approved design (`HIERARCHY_REPOSITORY_OPERATIONS.md` §7.2); the repository supports it since B2.2b (`DeckScope.DIRECT`). **Not part of B2.5; no milestone assigned yet.** **Approved milestone (2026-12-31): M2.** **Implemented in M2** (2027-01-02, `docs/engineering/M2_HIERARCHY_OPERATIONS.md` §1): "Study this deck only" on mixed decks; awaiting device acceptance. |
| 11 | **Deck management actions directly from search results** (edit, add sub-deck, move, delete) | Owner, 2026-12-29 (from the B2.5 close-out). B2.5 offers them on the list and in focused views. **No milestone assigned yet.** **Approved milestone (2026-12-31): M2.** **Implemented in M2** (2027-01-02): a More menu on every search result, with the list's actions and guards; awaiting device acceptance. |
| 12 | **Subtree-aware Browse filtering**: filtering the card list by a deck and everything below it | Owner, 2026-12-29 (from the B2.5 close-out). **No milestone assigned yet.** **Approved milestone (2026-12-31): M4.** |
| 13 | **Merge and Group Decks** (mandatory) | Owner, 2026-12-30 (from the B2.5 device acceptance). **A separate integrated milestone, not part of PR #74; its number and place in the sequence are the owner's to set (B2.6 and B2.7 are already defined); not started.** Requirements:<br>• a searchable, expandable hierarchy with multi-selection checkboxes;<br>• decks selectable from different branches, within the active workspace;<br>• an explicit choice, per selected deck, between its direct cards and its entire subtree;<br>• merging the selected cards into a newly named deck;<br>• grouping the selected decks under a new parent, each keeping its hierarchy;<br>• a choice of whether the new deck is top-level or nested;<br>• card identities, schedules, learning history and progress preserved;<br>• no duplicate processing when an ancestor and its descendants are selected together;<br>• an explicit decision on what happens to the source decks, with no implicit deletion;<br>• a preview, a confirmation, transactional execution and stale-dataset protection. **Approved milestone (2026-12-31): M2.** **Implemented in M2** (2027-01-02, with R-1 to R-7): `docs/engineering/M2_HIERARCHY_OPERATIONS.md`; awaiting device acceptance. |
| 14 | **Standalone Offline Dictionary** (mandatory), Language Learning workspaces | Owner, 2026-12-31: an approved Phase 1 requirement (§8.2). Words are looked up without creating cards, and may be saved as cards explicitly. **Proposed:** milestone M5 of [`PHASE1_RELEASE_ROADMAP.md`](PHASE1_RELEASE_ROADMAP.md); not started. **Approved milestone (2026-12-31): M5.** |
| 15 | **Comprehensive learning-language support** | Owner, 2026-12-31: a comprehensive, searchable, offline language catalog with stable BCP 47 identifiers; custom languages; target and reference languages configured independently; learning languages independent of the UI locale; Unicode, RTL and LTR; no translation, dictionary, TTS or other resource required before a language can be selected; selection clearly distinguished from the availability of offline resources. The language-selection foundation comes **before onboarding**; the final validation is in M9. The **ten UI locales** are kept and reviewed; the UI is not translated into every learning language. **Proposed:** milestones M5 and M9 of [`PHASE1_RELEASE_ROADMAP.md`](PHASE1_RELEASE_ROADMAP.md); not started. **Approved milestone (2026-12-31): M5 (foundation) and M9 (final validation).** |
| 16 | **Inline tree expansion without a fixed depth limit** | Owner, 2027-01-01, from the M1 device acceptance (`B2.6_HIERARCHICAL_BACKUP.md` §10.1). Unlimited depth works in storage, import and merge. On the Decks screen, the tree switches to focused views after the fixed inline limit (B2.4 design: 4 levels, 1 at ≥ 130 % font). Required: inline expansion without a fixed depth limit; **cap the visual indentation rather than the navigation depth**; focused views still available by explicit deck selection; performance (the B2.4 targets and gates), RTL, accessibility and the existing deck operations preserved. This changes the approved B2.4 inline-limit decision, so M2's design proposal (OD-4) states the new rule. **Approved milestone (owner, 2027-01-01): M2.** Not in M1's scope. **Implemented in M2** (2027-01-02, R-8): the indentation is capped and every level expands inline, in the list and focused views; awaiting device acceptance. |

**Onboarding clarification** (owner, 2026-12-19; binding for the onboarding design):
* Choosing **Language Learning** or **General Learning** during onboarding only decides the **initial** workspace.
* It does not limit the app. People can always create more workspaces of **either** type later, without repeating
  onboarding.
* The app already offers this today, in **Settings → Workspaces → New workspace** (with the mode choice).
  Onboarding must keep that path, and must not make a workspace's mode depend on the onboarding choice.

## 9. Risks and open decisions

| Risk | Mitigation |
|---|---|
| Visual polish becomes an endless redesign | Approve representative concepts and freeze release scope. |
| Feature regression | Feature-parity inventory and tests before replacing screens. |
| Theme/RTL regressions | Use shared components and a targeted device/theme/locale matrix. |
| Token abstractions become unnecessary complexity | Extract only useful shared rules; validate mappings. |
| UI work changes learning behavior | Separate presentation changes from scheduler/data changes; test grading and history. |
| Designing for iOS delays Android | Keep neutral specifications, not a mandatory cross-platform rewrite. |

Open decisions: brand refinements, exact colors/fonts, icon family, token values, motion and haptics, screen layouts, navigation changes, beta cohort and release dates. No changes are approved merely by appearing in this roadmap.

## 10. References and status

Source: supplied read-only UI audit of `feat/selective-export-import`; findings and grep counts are not independently validated. Companion documents: [Design Vision](DESIGN_VISION.md), [Design System](DESIGN_SYSTEM.md). This package prepares design work only; no application code, repository settings, commits or release assets have been modified.
