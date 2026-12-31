# Yamora 1.0 — remaining Phase 1 roadmap (proposal for approval)

**Status:** **proposal**, prepared on 2026-12-31 after the merge of B2.5 (PR #74). It assigns nothing, starts nothing
and changes no approved decision until the owner approves it. No implementation milestone has started.

**Scope rule.** Phase 1 = completing the existing roadmap and product (quality, release readiness) **plus onboarding**
(`UI_UX_ROADMAP.md` §8.7, row 9). The ten Phase 2 features of the onboarding and phase-scope document (P2-01 to P2-10)
stay out of Phase 1 and must not block the release. The same holds for the wider product streams that the roadmap keeps
separate (`UI_UX_ROADMAP.md` §8): Learning Analytics, Personalized Intelligence and iOS.

**Working rules kept:**
* one integrated implementation PR and one consolidated physical-device acceptance cycle per milestone, wherever
  practical;
* no Kotlin, AGP, Gradle, dependency or toolchain upgrade without the owner's explicit approval;
* no schema change without its own reviewed migration (v10 today);
* no learning-algorithm, branding or licence change;
* every performance target, gate and assertion kept; X-1 to X-5 and D-9 stand as recorded;
* green CI on API 26 and API 36 on every final head;
* merges only with the owner's approval.

---

## 1. Where Phase 1 stands

| Area | Status |
|---|---|
| Data safety (B2.0–B2.0.3), tree engine (B2.1), repository operations (B2.2), v10 migration (B2.3) | **done**, device-accepted |
| Recursive Decks UI (B2.4a–e), hierarchy management (B2.5, B2.5-UX-01 closed) | **done**, device-accepted; merged (B2.4: PRs #62, #66, #69, #71, #73; B2.5: PR #74) |
| Home (Phase B1) | **done**, device-approved |
| Design foundations (Phase A) | approved in review and in use. The on-device validation that roadmap §5.2 asks for before its final acceptance (Indigo Mist on the four surfaces, RTL, large font, TalkBack) is not recorded separately: it is part of M9's checks |
| Register rows 1, 3, 4, 5 (deep navigation; nested creation; move and promotion; parent deletion) and the deck-search part of row 2 | **delivered** |
| Everything below | open |

## 2. Inventory of the remaining release-relevant work

Every open item from the roadmap, the requirements register, the follow-ups and the release records, with the milestone
proposed for it in §3.

| Item | Source | Proposed milestone |
|---|---|---|
| Hierarchical full-backup merge (HD-18; workspace matching or target; the hierarchy recreated) | `HIERARCHICAL_DECKS_CONSULTATION.md` §11.7; roadmap §8.3 item 2 | M1 |
| Hierarchy-aware import/export, import previews, resource safeguards, compatibility tests | B2.6 (approved sequence) | M1 |
| Restore-completion summary; localized operation results (no hardcoded English) | register row 7; roadmap §8.4 item 2 | M1 |
| Migration repair summary, recorded persistently after a migration | register row 7; roadmap §8.5 | M1 |
| **Merge and Group Decks** (mandatory) | register row 13 | M2 |
| Study this deck only | register row 10 | M2 |
| Deck management actions from search results | register row 11 | M2 |
| FU-4: direct versus subtree card counts | `PHASE1_FOLLOW_UPS.md` | M2 |
| Integration, migration, performance and device validation of the hierarchy | B2.7 (approved sequence) | M2 (hierarchy) and M10 (whole app) |
| Kotlin advisory #55 (fixed only by Kotlin ≥ 2.4.20); deferred AndroidX, Room, DataStore, coroutines updates; the intermittent `DecksStaleDatasetTest` assertion | `INFRASTRUCTURE_CLOSURE.md` §2, §4, §5; B2.4 report §6 | M3 (owner approval required) |
| Double system-bar insets in the app shell | `KNOWN_ISSUE_SYSTEM_INSETS.md` | M4 |
| FU-1: bottom navigation labels at 200 % | `PHASE1_FOLLOW_UPS.md` | M4 |
| Navigation shell, top bars, About (Phase B remainder) | roadmap §4, §5.1 | M4 |
| Review, flashcards and rating controls; the rating-colour contrast corrections | roadmap §5 wave A, §5.2 (Phase C) | M4 |
| Add/Edit Card | roadmap §5 wave B (Phase C) | M4 |
| Home counts versus study-deck exclusions (product decision) | roadmap §8.3 item 1 | M4 |
| Browse redesign; **subtree-aware Browse filtering** | roadmap §5 wave B; register row 12 | M5 |
| FU-3: Browse at 200 % | `PHASE1_FOLLOW_UPS.md` | M5 |
| Card viewer, Quick Lookup sheet, Workspaces screen | roadmap §5 waves B and D (Phase D) | M5 |
| Reader, reading library, Smart Practice, Writing Practice | roadmap §5 wave C (Phase E) | M6 |
| Standalone Dictionary / Word Lookup (mandatory future requirement) | roadmap §8.2 | M6, **if** the owner classifies it as Phase 1 (decision OD-2) |
| Statistics redesign; FU-2 (clipped axis label) | roadmap §5 wave D; `PHASE1_FOLLOW_UPS.md` | M7 |
| Settings redesign with **global Settings search** | register row 2; roadmap §8.4 item 3 | M7 |
| **Offline translation management** (searchable language list) | register row 6; roadmap §8.4 item 4 | M7 |
| Help | roadmap §5 wave D | M7 |
| **Onboarding** | register row 9; the onboarding document v0.1 | M8 |
| **Comprehensive language support**: native review of every draft string, RTL completeness, locale formatting, learning-language coverage | `LOCALIZATION_REVIEW_OUTSTANDING.md` §2–§11; roadmap §7 | M9 |
| Accessibility and responsive layout (register row 8): a TalkBack pass over every flow, touch targets, contrast, large text, reduced motion | register row 8; roadmap stage 08, DS-04, DS-05 | M9 (and each milestone's own checks) |
| Final polish: motion and optional haptics, pattern consolidation, splash consistency (DS-06 to DS-09) | roadmap §4, Phase G | M9 |
| Release readiness: production signing, release AAB, the SDK 36 item-by-item device checklist, Play pre-launch report, store listing, privacy policy, data-safety form, open-source licence notices, the advisory re-check, full regression, release notes | roadmap §7; `INFRASTRUCTURE_CLOSURE.md` §3, §6 | M10 |

## 3. Proposed milestones

Each milestone: one implementation PR, one consolidated device acceptance (with a single checklist, synthetic data and
in-place installation, as for B2.4e and B2.5), its findings fixed within the PR, then the owner's merge approval.

### M1 — B2.6: hierarchical backup, import/export and merge

**Why first:** HD-18 is a correctness gap in an existing data path: merging a full backup today flattens its hierarchy
into the active workspace. Data integrity has come first throughout the programme.

* Hierarchical full-backup merge (HD-18): the backup's hierarchy recreated; workspace matching or an explicit target
  (decision OD-9); previewed, confirmed, transactional, recovery-backed and stale-protected.
* Hierarchy-aware CSV and JSON import/export (deck paths), import previews and resource safeguards; compatibility tests
  for every historical format.
* The Backup & Restore screen in the Modern Premium design, with the **restore-completion summary**, localized
  plural-aware operation results built from structured results, and the **migration repair summary**, recorded
  persistently after a migration (row 7; §8.4 item 2; §8.5).
* Schema: none expected; if a persistent repair record needs a table, it gets its own reviewed migration, or a small
  file as §8.5 suggests.

### M2 — B2.7: advanced deck operations, completing the hierarchy

* **Merge and Group Decks** (row 13), in full:
  * a searchable multi-selection hierarchy;
  * an explicit direct-cards or whole-subtree choice for each deck;
  * merging into a newly named deck, or grouping under a new parent;
  * a top-level or nested target;
  * card identities, schedules and history preserved;
  * no duplicate processing;
  * an explicit disposition for the source decks;
  * a preview, transactional execution and stale-dataset protection.
* **Study this deck only** (row 10; `DeckScope.DIRECT` exists since B2.2b).
* **Deck management actions from search results** (row 11).
* **FU-4**: direct versus subtree counts (a design decision, proposed within the PR).
* The hierarchy's integration, migration and performance validation (the approved B2.7 scope) as part of this
  milestone's acceptance. The whole app is validated again in M10.

This changes the approved sequence: B2.7's validation scope joins this milestone instead of standing alone (decision
OD-1).

### M3 — Toolchain and stabilization (requires the owner's approval)

* The coordinated toolchain migration already planned (`INFRASTRUCTURE_CLOSURE.md` §5):
  * Kotlin ≥ 2.4.20, which clears alert #55;
  * AGP 9 with Gradle 9.6+, and the matching KSP, Compose compiler and BOM;
  * then AndroidX, Room (with its own review), DataStore and coroutines;
  * the security constraints file trimmed as the toolchain resolves patched versions.
* The intermittent `DecksStaleDatasetTest` assertion investigated and fixed.
* The release APK and AAB, disposable-key signing and 16 KB alignment re-verified in CI on the new toolchain (verified
  today on the current one, `INFRASTRUCTURE_CLOSURE.md` §3).
* No functional change. The acceptance is a regression pass on the phone: the B2.5 synthetic data, the core flows,
  migration from v10, and the benchmark gates on CI unchanged.

**Why here:** after the hierarchy milestones, so their design work builds on the toolchain it was planned on; before the
screen redesigns, so they are built and accepted once, on the final toolchain. A Compose upgrade changes component
behaviour (B2.5-UX-01 came from Compose 1.7's dialog sizing), and Google Play is expected to require target API 37 in
about August 2027 (`INFRASTRUCTURE_CLOSURE.md` §5; not verified). If the owner prefers to keep the freeze until after 1.0,
M3 shrinks to the flaky test and the AAB dry run, and #55 stays open, documented, at release.

### M4 — App shell and core learning (Phases B and C)

* The app shell:
  * the double-inset fix in the navigation shell (`KNOWN_ISSUE_SYSTEM_INSETS.md`), reviewed on every screen it moves;
  * bottom navigation and top bars;
  * **FU-1**;
  * About (§5.1 of the roadmap).
* **Review**, flashcards and rating controls:
  * the approved rating-colour contrast corrections (`srs.hard` `#CD6A00`, `srs.good` `#2D9641`);
  * pressed-state labels at ≥ 4.5:1;
  * scheduling and history behaviour unchanged.
* **Add/Edit Card**.
* The Home-counts product decision (OD-10), implemented here if a change is decided.

**Why the shell first among the screens:** its inset fix moves every screen; doing it once, before the redesigns, avoids
re-verifying each screen twice.

### M5 — Knowledge management (Phase D)

* **Browse**, with **subtree-aware filtering** (row 12) and **FU-3**.
* The card viewer and the Quick Lookup sheet.
* The Workspaces screen, keeping "New workspace" with its mode choice; onboarding depends on it (§8.7 clarification).

### M6 — Applied learning tools (Phase E)

* Reader and the reading library; Smart Practice; Writing Practice.
* Clear tasks and feedback, offline and AI-failure recovery, no lost edits.
* **Standalone Dictionary** (§8.2), only if the owner places it in Phase 1 (OD-2): it reuses the Quick Lookup and
  Reader infrastructure, which is why it belongs here. Its open architectural questions (providers, offline packs,
  placement) are answered first, in a short consultation inside the milestone.

### M7 — Progress and preferences (Phase F)

* **Statistics**, with **FU-2**.
* **Settings**, with the **global Settings search** (row 2; offline, resource-based, workspace-aware, accessible) and
  **offline translation management** (row 6; the owner's rules of 2026-12-10: ML Kit only, no new dependency, never a
  fabricated percentage, approximate sizes labelled).
* Help.

### M8 — Onboarding

* The first-run flow of the onboarding document. Its details (screens, profile questions, data scope) are proposals
  that still need a code gap analysis and the owner's approval (its §11). The milestone number is the owner's to set
  (its §12).
* The binding clarification (roadmap §8.7): the onboarding choice decides only the **initial** workspace; Settings →
  Workspaces → New workspace remains, for either mode.
* **Why here:** it leads into Home, Decks, Review, Workspaces and Settings, so it is designed and accepted once they are
  final.
* **Before it starts:** the document is added to the repository, and the gap analysis is reviewed.

### M9 — Comprehensive language support, accessibility and polish (Phase G)

* **Languages:**
  * native review of every draft string in every UI locale (`LOCALIZATION_REVIEW_OUTSTANDING.md` §2–§11; Persian
    included);
  * no hardcoded user-facing text left (a lint or test check);
  * plurals;
  * a full RTL pass for Persian and Arabic on every screen;
  * locale-aware numbers and dates;
  * script and font coverage;
  * a coverage audit of the 15 learning languages (pronunciation, offline translation, lookup) with the gaps shown
    truthfully in the UI.
* **Accessibility:**
  * Phase A's outstanding on-device validation (roadmap §5.2): Indigo Mist on the four surfaces, RTL, large font,
    TalkBack;
  * a TalkBack pass over every flow;
  * touch targets, contrast, 200 % font;
  * reduced motion;
  * register row 8 closed.
* **Polish:**
  * motion with reduced-motion alternatives;
  * optional haptics;
  * DS-06 to DS-09;
  * performance baselines of every redesigned screen against their targets.
* The UI locale set for 1.0 (OD-5) is decided before M9 starts, because new locales multiply the review work.

### M10 — Release readiness and the 1.0 release candidate

* **Release engineering:**
  * production signing (Play App Signing and an upload key, held by the owner);
  * the release AAB;
  * 16 KB alignment re-checked;
  * the advisory re-check at release time.
* **The SDK 36 item-by-item device checklist** (insets, keyboard, predictive back, notifications, backup, RTL, palettes;
  `SDK36_VALIDATION.md` §7).
* **Distribution, per the channels the owner chooses (OD-7):**
  * the Play pre-launch report;
  * the store listing and assets;
  * the privacy policy and the data-safety form;
  * open-source licence notices in About;
  * release notes.
* **The release-candidate acceptance:**
  * the QA gate of roadmap §7 on the phone: functionality, the 20 themes, the UI locales, accessibility,
    reliability, upgrades from every historical version and from the installed app, backup and restore, and
    performance;
  * the whole-app part of B2.7's validation;
  * an optional closed beta (OD-8).
* Nothing new is built here; findings are fixed in the RC PR. **1.0.0** is tagged after the owner's approval.

## 4. Proposed execution order and dependencies

```
M1 B2.6 backup/merge ─▶ M2 B2.7 deck operations ─▶ M3 toolchain ─▶ M4 shell + core learning ─▶ M5 knowledge
   management ─▶ M6 applied tools ─▶ M7 progress + settings ─▶ M8 onboarding ─▶ M9 languages, accessibility,
   polish ─▶ M10 release candidate ─▶ Yamora 1.0
```

* **M1 before M2:** M1 fixes a data-correctness gap first. They are largely independent, so the owner may swap them if
  Merge and Group Decks is wanted earlier.
* **M3 before M4–M9:** the redesigns are accepted once, on the final toolchain.
* **M4 first among the screens:** its shell inset fix moves every screen.
* **M5, M6, M7:** can swap among themselves. M5 stays before M8 because onboarding uses the Workspaces screen.
* **M8 after the screens it leads into.**
* **M9 after every string and screen exists.** Native reviews can start earlier, milestone by milestone, if reviewers
  are available.
* **M10 last:** stabilization only.

## 5. Decisions needed from the owner

| # | Decision | Needed before |
|---|---|---|
| OD-1 | Approve the milestone set, the order and the naming, including B2.7 redefined as M2 (its validation scope split between M2 and M10) | M1 |
| OD-2 | The Standalone Dictionary (§8.2): Phase 1 (in M6) or Phase 2. Please also confirm that none of M1–M10's items is among P2-01 to P2-10; the onboarding document is not in the repository, so this could not be cross-checked | M6 (classification as early as possible) |
| OD-3 | The toolchain migration (M3): approve it, and its place before the redesigns; or keep the freeze until after 1.0 | M3 |
| OD-4 | Release scope of the redesign: every remaining screen in Modern Premium (M4–M7), or parity-first with a frozen subset; motion and haptics optional | M4 |
| OD-5 | UI locales for 1.0: the current ten, or also Italian, Portuguese, Dutch, Russian and Hindi (learning languages without a UI locale); availability of native reviewers | M9 |
| OD-6 | Licence: MIT stays, or the GPLv3 move under consideration (§8.1), decided before publication | M10 |
| OD-7 | Distribution channels: Google Play, and/or F-Droid or GitHub releases | M10 |
| OD-8 | A closed beta before 1.0 (roadmap §7, "Beta") or not | M10 |
| OD-9 | Hierarchical merge semantics (§8.3 item 2): match workspaces by languages and name, or ask for a target; whether review history is merged | M1 |
| OD-10 | Home counts versus study-deck exclusions (§8.3 item 1) | M4 |
| OD-11 | Undo for deck operations (none today): required for 1.0 or not | M2 |
| OD-12 | The onboarding document added to the repository; its §11 details and §12 milestone number | M8 |

## 6. Out of Phase 1

* The ten Phase 2 features P2-01 to P2-10 of the onboarding document.
* Learning Analytics, Personalized Intelligence and iOS (roadmap §8).
* A configurable daily learning goal (roadmap §5.1: only as a separately approved learning feature).
* Any learning-algorithm change.
* The Standalone Dictionary, unless OD-2 places it in Phase 1.
