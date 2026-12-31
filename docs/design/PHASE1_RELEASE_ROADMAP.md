# Yamora 1.0 — remaining Phase 1 roadmap (proposal for approval)

**Status:** **proposal**, revision 3 (2026-12-31), prepared after the merge of B2.5 (PR #74). It incorporates the
owner's corrections of 2026-12-31 (§2), and gives each milestone its dependencies and acceptance criteria (§5). It assigns nothing, starts nothing and changes no approved decision until the
owner approves it. **No implementation milestone has started.**

**Phase 1** = completing the existing product and roadmap, quality and release readiness, **plus onboarding**. This is
the owner's binding scope in the onboarding and phase-scope document (`Yamora_Onboarding_and_Phase_Scope_v0.1_FA.md`,
v0.1, 2026-12-19, §3). The document's ten Phase 2 features, P2-01 to P2-10, stay out of Phase 1 and must not block the
release (its §4). The wider product streams the roadmap keeps separate also stay outside: Learning Analytics, FSRS
personalization, Personalized Intelligence and iOS (`UI_UX_ROADMAP.md` §8).

**Working rules kept:**
* one integrated implementation PR and one consolidated physical-device acceptance cycle per milestone, wherever
  practical (§6 reviews where milestones can safely be combined);
* no Kotlin, AGP, Gradle, dependency or toolchain upgrade without the owner's explicit approval;
* no schema change without its own reviewed migration (v10 today);
* no learning-algorithm, branding or licence change without the owner's decision;
* every performance target, gate and assertion kept; the exceptions X-1 to X-5 and the decision D-9 stand as recorded;
* green CI on API 26 and API 36 on every final head;
* merges only with the owner's approval.

---

## 1. Where Phase 1 stands

| Area | Status |
|---|---|
| Data safety (B2.0–B2.0.3), tree engine (B2.1), repository operations (B2.2), v10 migration (B2.3) | **done**, device-accepted |
| Recursive Decks UI (B2.4a–e), hierarchy management (B2.5, B2.5-UX-01 closed) | **done**, device-accepted; merged (B2.4: PRs #62, #66, #69, #71, #73; B2.5: PR #74) |
| Home (Phase B1) | **done**, device-approved |
| Design foundations (Phase A) | approved in review and in use. The on-device validation that roadmap §5.2 asks for before its final acceptance (Indigo Mist on the four surfaces, RTL, large font, TalkBack) is not recorded separately; it is part of M9 |
| Register rows 1, 3, 4, 5 (deep navigation; nested creation; move and promotion; parent deletion) and the deck-search part of row 2 | **delivered** |
| Everything in §4 | open |

## 2. The owner's corrections of 2026-12-31 (binding for this proposal)

1. The **Standalone Offline Dictionary** is an approved, **mandatory Phase 1** requirement for Language Learning
   workspaces. Users look words up without creating cards, and may save them as cards.
2. **Comprehensive learning-language support** goes beyond today's 15 languages:
   * a comprehensive, searchable, offline language catalog with stable **BCP 47** identifiers;
   * **custom languages**;
   * target and reference languages configured **independently**;
   * learning languages **independent of the app's UI locale**;
   * Unicode, RTL and LTR;
   * **no** translation, dictionary, TTS or other language resource required before a language can be selected;
   * language **selection** clearly distinguished from the actual **availability** of offline language resources.

   The language-selection foundation is implemented **before onboarding**. The final localization and accessibility
   validation stays in **M9**.
3. The **ten existing UI locales** are kept, and their quality review is planned. Comprehensive learning-language
   support does **not** mean translating the whole UI into every language.
4. The **toolchain migration** keeps a dedicated milestone. It is subject to approval after verified compatibility,
   security impact and migration risks have been presented.
5. **Every previously approved Phase 1 requirement is kept**, Merge and Group Decks included. Nothing is dropped or
   deferred silently (§4 lists each one).
6. The **Modern Premium redesign** of the remaining screens is completed, preserving existing functionality.
7. Redesign and stabilization of the **existing** Reader, Smart Practice and Writing features are distinguished from new
   Phase 2 functionality. No P2-01 to P2-10 feature enters the release-critical scope (§3).
8. All twelve owner decisions are presented with recommendations, dependencies and concrete deliverables (§8).
9. Related milestones are reviewed for safe consolidation, to reduce repeated builds and device acceptance cycles (§6).

## 3. The Phase 2 boundary for existing features

Several existing features sit next to a Phase 2 item. Phase 1 redesigns and stabilizes what exists. It adds no
exercise type, content source, AI capability or integration from the Phase 2 list.

| Existing feature (Phase 1: redesign and stabilize) | What stays out (Phase 2 or not approved) |
|---|---|
| **Smart Practice**: adaptive fill-in-the-blank drills built from the user's own troublesome and mastered words; the AI coach's progress note | **P2-05** Fill-in-the-Blank Practice from other suitable content; any new exercise type |
| **Writing Practice**: the Writing Coach's feedback on the user's own text, with a topic | **P2-09** AI Conversation/Tutor; **P2-10** Roleplay |
| **Reader**: the user's own books and chapters, word lookup and saving to a deck | **P2-06** Personalized Stories; a public content library or a built-in YouTube player (suggestions only, document §4) |
| **Quick Lookup** from system text selection (the existing `PROCESS_TEXT` entry) | **P2-01** System Share Integration (capture through the share sheet); **P2-02** Browser Extension; **P2-03** External Media Player Integration |
| **Pronunciation**: on-device text-to-speech playback | **P2-04** Continuous Flashcard Audio; **P2-08** Pronunciation Assessment |
| **AI fill** of a card's fields | **P2-07** AI Flashcard Generation from files, images and text |
| **Onboarding** (Phase 1): self-reported level, saved preferences, contextual guidance for features that exist | AI level assessment, time-to-level prediction, AI study plans, gamification (suggestions only, document §4); no AI or CEFR promise (its AC-12) |

The **Standalone Offline Dictionary** is a Phase 1 requirement (§2, item 1), not a Phase 2 item.

## 4. Inventory: every open Phase 1 item and its milestone

Nothing below is dropped or deferred. "Kept" means the requirement stands as recorded in its source.

| Item | Source | Milestone |
|---|---|---|
| Hierarchical full-backup merge (HD-18): the hierarchy recreated; workspace matching or an explicit target | `HIERARCHICAL_DECKS_CONSULTATION.md` §11.7; roadmap §8.3 item 2 | M1 |
| Hierarchy-aware import/export (deck paths), import previews, resource safeguards, compatibility tests | B2.6 | M1 |
| Restore-completion summary; localized, plural-aware operation results (no hardcoded English) | register row 7; roadmap §8.4 item 2 | M1 |
| Migration repair summary, recorded persistently after a migration | register row 7; roadmap §8.5 | M1 |
| Backup & Restore screens (backup, export, import, recovery backups) in the Modern Premium design | roadmap §5 wave D | M1 |
| **Merge and Group Decks** (mandatory) | register row 13 | M2 |
| Study this deck only | register row 10 | M2 |
| Deck management actions from search results | register row 11 | M2 |
| FU-4: direct versus subtree card counts | `PHASE1_FOLLOW_UPS.md` | M2 |
| The hierarchy's integration, migration and performance validation | B2.7 | M2 (hierarchy) and M9 (whole app) |
| Toolchain migration (Kotlin ≥ 2.4.20 clears alert #55; AGP 9, Gradle 9.6+, KSP, Compose; AndroidX, Room, DataStore, coroutines) | `INFRASTRUCTURE_CLOSURE.md` §2, §4, §5 | M3 (owner approval) |
| The intermittent `DecksStaleDatasetTest` assertion | B2.4 report §6 | M3 |
| Double system-bar insets in the app shell | `KNOWN_ISSUE_SYSTEM_INSETS.md` | M4 |
| Navigation shell, bottom navigation, top bars, About; FU-1 (bottom navigation at 200 %) | roadmap §4, §5.1; `PHASE1_FOLLOW_UPS.md` | M4 |
| Review, flashcards and rating controls; the approved rating-colour contrast corrections | roadmap §5 wave A; §5.2 | M4 |
| Add/Edit Card; the card viewer | roadmap §5 wave B | M4 |
| Browse; **subtree-aware Browse filtering**; FU-3 (Browse at 200 %) | roadmap §5 wave B; register row 12; `PHASE1_FOLLOW_UPS.md` | M4 |
| Home counts versus study-deck exclusions (product decision) | roadmap §8.3 item 1 | M4 |
| **Learning-language foundation** (BCP 47 catalog, custom languages, independence, Unicode/RTL/LTR, selection versus availability) | register row 15; owner, 2026-12-31 (§2, item 2) | M5 |
| Workspaces screen (create and edit, both modes; "New workspace" kept for either mode) | roadmap §5 wave D; register clarification of 2026-12-19 | M5 |
| **Offline translation management** (searchable language list; the owner's rules of 2026-12-10) | register row 6; roadmap §8.4 item 4 | M5 |
| Quick Lookup sheet (and its translucent lookup window) | roadmap §5 wave B | M5 |
| **Standalone Offline Dictionary** (mandatory) | register row 14; roadmap §8.2; owner, 2026-12-31 | M5 |
| Reader and the reading library (books, chapters, chapter editor) | roadmap §5 wave C | M6 |
| Smart Practice; Writing Practice (redesign and stabilization only, §3) | roadmap §5 wave C | M6 |
| Statistics; FU-2 (clipped axis label) | roadmap §5 wave D; `PHASE1_FOLLOW_UPS.md` | M7 |
| Settings, with **global Settings search** (study decks and the other sections included) | register row 2; roadmap §8.4 item 3 | M7 |
| Help | roadmap §5 wave D | M7 |
| **Onboarding** and contextual guidance (document §5–§10, AC-01 to AC-15) | register row 9 | M8 |
| **The ten UI locales**: native quality review of every draft string, Persian included; RTL completeness; locale formatting; no hardcoded text | `LOCALIZATION_REVIEW_OUTSTANDING.md` §2–§11; roadmap §7; register row 15; §2 item 3 | M9 |
| Final validation of learning-language support (catalog, custom languages, scripts, directions, availability states) | register row 15; §2 item 2 | M9 |
| Accessibility and responsive layout (register row 8): TalkBack over every flow, touch targets, contrast, 200 % font, reduced motion; Phase A's outstanding device validation | register row 8; roadmap stage 08, DS-04, DS-05, §5.2 | M9 (and each milestone's own checks) |
| Final polish: motion with reduced-motion alternatives, optional haptics, DS-06 to DS-09 | roadmap §4, Phase G | M9 |
| Performance baselines of every redesigned screen; PL-1 re-measured on the final toolchain (target unchanged) | roadmap §7; B2.4 report (X-1) | M9 |
| Release readiness: production signing, release AAB, the SDK 36 item-by-item device checklist, Play pre-launch report, store listing, privacy policy, data-safety form, open-source licence notices, the advisory re-check, release notes | roadmap §7; `INFRASTRUCTURE_CLOSURE.md` §3, §6 | M10 |

## 5. Proposed milestones

**Nine integrated implementation milestones (M1–M9) and the release step M10**, which builds no feature. Each
milestone: one implementation PR; one consolidated device acceptance with a single checklist, synthetic data and
an in-place installation, as for B2.4e and B2.5; findings fixed within the PR; then the owner's merge approval. Each
redesign milestone opens with a design proposal and a feature-parity inventory, approved inside the milestone before
its implementation (OD-4).

### M1 — B2.6: hierarchical backup, import/export, merge and Backup & Restore

**Why first:** HD-18 is a correctness gap in an existing data path: merging a full backup today flattens its hierarchy
into the active workspace.

* Hierarchical full-backup merge, with the semantics of OD-9: previewed, confirmed, transactional, recovery-backed,
  stale-protected.
* Hierarchy-aware CSV and JSON import/export, import previews, resource safeguards, compatibility tests for every
  historical format.
* The Backup & Restore screens redesigned, with the **restore-completion summary**, localized plural-aware results
  built from structured results, and the **migration repair summary**.
* Schema: none expected. A persistent repair record is stored as a small file, as roadmap §8.5 suggests. If a table
  proves necessary instead, it gets its own reviewed migration.

**Depends on:** OD-9 (merge semantics). Nothing else; it can start once OD-1 is approved.

**Acceptance criteria:**
* **Merge (HD-18):**
  * merging a full backup with several workspaces and nested decks recreates every deck at its path, in the matched
    or chosen workspace;
  * no existing card, schedule or review record changes (counts and checksums compared before and after);
  * the preview's figures equal the committed result;
  * tested with every historical backup format (v1a to v10 fixtures).
* **Import/export:**
  * CSV and JSON round trips keep deck paths, at depth ≥ 10 and with identical names in different branches;
  * malformed, oversized or hostile files are refused before any write, with a clear localized message;
  * nothing is ever partly written (transaction plus recovery backup).
* **Restore-completion summary:**
  * the committed counts (cards, decks, workspaces, review records) and the recovery backup's status, plus whether
    Undo is available;
  * plural-aware, in all ten UI locales;
  * a test finds no hardcoded English operation result.
* **Migration repair summary:**
  * shown once after a migration that repaired something, never otherwise;
  * kept under Settings → Data until dismissed;
  * no deck names in logs.
* **Stale datasets:** every new operation refuses a stale preview after Restore, Undo or a reused id.
* **Redesigned Backup & Restore screens:** their feature-parity inventory is complete.
* **CI:** green on API 26 and API 36, gates unchanged.
* **Device acceptance:** passes as an in-place update; the owner's data is restored at the end.

### M2 — B2.7: advanced deck operations, completing the hierarchy

* **Merge and Group Decks** (register row 13), with every requirement recorded there:
  * a searchable multi-selection hierarchy;
  * a direct-cards or whole-subtree choice for each deck;
  * merging into a newly named deck, or grouping under a new parent;
  * a top-level or nested target;
  * identities, schedules and history preserved;
  * no duplicate processing;
  * an explicit disposition for the source decks;
  * a preview, transactional execution and stale-dataset protection.
* **Study this deck only** (row 10).
* **Deck actions from search results** (row 11).
* **FU-4**, with its design proposed within the PR.
* The hierarchy's integration, migration and performance validation (the approved B2.7 scope) in its acceptance. The
  whole app is validated in M9.

**Depends on:** M1 merged (the hierarchy's data paths are final); OD-11.

**Acceptance criteria:**
* **Merge and Group Decks:** each requirement of register row 13 is verified by a test:
  * an ancestor selected with its descendants processes each card exactly once;
  * card ids, schedules and review logs are unchanged (counts and checksums compared);
  * the source decks' disposition is explicit, and nothing is deleted implicitly;
  * the preview equals the result, and a stale preview is refused;
  * execution is atomic, and an interruption leaves the data unchanged;
  * the top-level or nested target and the new deck's name are respected.
* **Study this deck only:** the session holds exactly the deck's own cards (`DeckScope.DIRECT`), and its counts match.
* **Actions from search results:** edit, add sub-deck, move and delete have the same previews, guards and stale
  protection as on the list, and the results refresh afterwards.
* **FU-4:** resolved as the approved design says.
* **Hierarchy validation:**
  * the existing performance targets and gates are met on the large datasets;
  * migration from v10 is unchanged;
  * the device acceptance covers the B2.5 synthetic data plus a merge-and-group dataset.

### M3 — Toolchain migration (dedicated; approval after the assessment)

1. **Assessment, first and on its own** (OD-3). An unmerged spike branch shows, on CI (API 26 and API 36):
   * the build, unit and instrumented tests;
   * the benchmark gates and the release APK/AAB with 16 KB alignment;
   * a compatibility matrix (Kotlin, AGP, Gradle, KSP, Compose BOM, Room, DataStore, coroutines, ML Kit, minSdk 26);
   * the security impact (which alerts close, #55 first);
   * the migration risks and a rollback plan.
2. **Then, only with the owner's approval:**
   * the migration PR, with the intermittent `DecksStaleDatasetTest` assertion fixed;
   * no functional change;
   * acceptance: a regression pass on the phone and the gates on CI, all unchanged.

**Why before the redesigns:** they are then built and accepted once, on the final toolchain. A Compose upgrade changes
component behaviour (B2.5-UX-01 came from Compose 1.7's dialog sizing). M5's possible migration is then written for the
final Room. Google Play is expected to require target API 37 in about August 2027 (`INFRASTRUCTURE_CLOSURE.md` §5; not
verified).

**Depends on:** OD-3 (authorising the assessment, then the migration). It runs after M2 and before M4.

**Acceptance criteria:**
* **The assessment report**, before any approval, shows on the spike branch's CI (API 26 and API 36):
  * build, unit tests, lint and instrumented tests green;
  * every benchmark within its gate;
  * the release APK and AAB built, signed with a disposable key, 16 KB aligned;
  * the alerts it closes (#55 first);
  * the schema JSON `10.json` byte-identical, or any difference explained;
  * the risks and the rollback plan.
* **The migration PR**, only after approval:
  * the same results on its final head;
  * identical test outcomes (no functional change);
  * the intermittent `DecksStaleDatasetTest` assertion fixed at its cause;
  * a device regression pass as an in-place update: certificates match, the owner's data is intact.

### M4 — App shell, core learning and card management

* **The app shell:**
  * the double-inset fix (`KNOWN_ISSUE_SYSTEM_INSETS.md`), reviewed on every screen it moves;
  * bottom navigation and top bars;
  * **FU-1**;
  * About.
* **Review** and rating controls:
  * the approved contrast corrections (`srs.hard` `#CD6A00`, `srs.good` `#2D9641`);
  * pressed-state labels at ≥ 4.5:1;
  * scheduling and history unchanged.
* **Add/Edit Card** and the **card viewer**.
* **Browse**, with **subtree-aware filtering** (row 12) and **FU-3**.
* The Home-counts decision (OD-10).

The card's whole life (capture, management, review) is accepted in one cycle. The shell's inset fix, which moves every
screen, is verified once.

**Depends on:** M3 (the final toolchain); OD-4 and OD-10.

**Acceptance criteria:**
* **Shell:**
  * on every screen, content starts right below the status bar and ends right above the navigation bar, with no
    duplicated inset (measured on screen, as in B2.5-UX-01);
  * FU-1: bottom-navigation labels are legible at 200 %.
* **Review:**
  * rating fills reach ≥ 3:1 against every light surface, and labels ≥ 4.5:1 (`ThemeContrastTest`,
    `SemanticContrastTest`);
  * grading outcomes are identical to before (a golden test of schedules), and history is unchanged.
* **Add/Edit Card, the card viewer, Browse:** each feature-parity inventory is complete; every existing action is still
  reachable.
* **Subtree filtering:** returns exactly the subtree's cards, each once, and its counts equal the deck's subtree count.
* **FU-3:** Browse is usable at 200 %.
* **OD-10:** implemented as decided, with tests.
* **Visual matrix:** the 20 theme combinations, RTL and 200 % checked on screenshots; the device acceptance covers the
  card's whole life.

### M5 — Learning languages, workspaces and the Standalone Offline Dictionary

**The learning-language foundation** (§2 item 2), before onboarding:
* **The catalog:**
  * a bundled, searchable, offline language catalog with stable BCP 47 identifiers, script and region variants
    included (for example `zh-Hans`/`zh-Hant`, `pt-BR`/`pt-PT`, `sr-Cyrl`/`sr-Latn`);
  * language names in the UI language and in the language itself.
* **Custom languages:** a name, an optional BCP 47 tag (private-use where no code exists) and the writing direction.
  Stored locally, and carried by backup and restore.
* **Target and reference languages:** configured independently of each other and of the UI locale, as the data model
  already stores them (`targetCode`, `sourceCode`).
* **Unicode and direction:** card and lookup fields follow each language's direction, RTL or LTR.
* **Selection versus availability:**
  * any language can be selected; no resource is a precondition;
  * availability is shown separately, per resource, with truthful states: offline translation model, text-to-speech
    voice, offline dictionary pack;
  * features without a resource say so; none fails silently.
* **Data:** existing workspaces keep their stored codes, which are valid BCP 47 tags, so they need no conversion. Custom
  languages may need a schema and backup-format extension (v11). If so, it is a reviewed migration within M5, with
  backup compatibility tests.

**On the same foundation:**
* **Offline translation management** (row 6): search, the All / Downloaded / Available filters, Download / Retry /
  Remove. It follows the owner's rules of 2026-12-10: ML Kit only, no new dependency, never a fabricated percentage,
  approximate sizes labelled.
* The **Workspaces** screen redesigned, with the searchable language pickers.
* The **Quick Lookup** sheet redesigned.
* **The Standalone Offline Dictionary** (mandatory):
  * for Language Learning workspaces only;
  * lookups without creating cards, and an explicit, optional "save as card";
  * fully offline once a pack is installed;
  * built on the Quick Lookup infrastructure, with its data source as decided in OD-2.

**Depends on:** M4; OD-2 (the Dictionary's data source).

**Acceptance criteria:**
* **Catalog:**
  * searchable by name, in the UI language and in the language itself, and by BCP 47 tag;
  * the identifiers are stable (round-trip tests);
  * script and region variants are present.
* **Custom languages:**
  * created, edited and deleted (refused or guarded while in use);
  * kept across backup and restore;
  * if a migration (v11) is needed: tested from v10 and every historical version, with the schema exported.
* **Independence:**
  * target and reference languages are set independently;
  * changing the UI locale changes no learning language (a test);
  * fields follow each language's direction, RTL or LTR.
* **No precondition:**
  * a language with no resource at all can be selected and used;
  * every feature shows its resource's real state, and none crashes or fails silently.
* **Existing workspaces** are unchanged after the update (stored codes preserved).
* **Offline translation management:**
  * the available, downloading, downloaded and failed states, with Retry;
  * no fabricated percentage, and sizes marked as approximate;
  * removal with a confirmation.
* **Dictionary:**
  * Language Learning workspaces only;
  * a lookup works with a pack installed and the network off;
  * saving as a card is explicit, and a lookup never creates one;
  * never offered in General Learning workspaces.
* **Workspaces and Quick Lookup:** their feature-parity inventories are complete.

### M6 — Applied learning tools (redesign and stabilization)

* **Reader** and the reading library.
* **Smart Practice** and **Writing Practice**.
* Clear tasks and feedback, offline and AI-failure recovery, no lost edits.
* Strictly the existing features (§3): no Phase 2 functionality.

**Depends on:** M5 (the language and lookup layer).

**Acceptance criteria:**
* **Feature parity:** the inventories of the Reader, the library, the chapter editor, Smart Practice and Writing
  Practice are complete.
* **The Phase 2 boundary:** checked against §3; no Phase 2 feature or new exercise type.
* **Failures:**
  * offline and AI-failure paths show a clear message and offer a retry;
  * unsaved chapter edits and the writing text survive an interruption (tests).
* **Learning behaviour:** Smart Practice and Writing results reach the review schedule exactly as before (the existing
  tests).

### M7 — Progress and preferences

* **Statistics** with **FU-2**: valid, explained metrics only.
* **Settings**, with the **global Settings search**:
  * offline, from the app's own resources;
  * per-locale keywords;
  * workspace-aware;
  * accessible, with focus moved to the result.

  It indexes the final settings, those added by M5 included.
* **Help**.

**Depends on:** M5, whose settings the search must index; M6, if it adds settings.

**Acceptance criteria:**
* **Statistics:**
  * every metric is defined in the UI;
  * the numbers equal today's calculations;
  * FU-2 is fixed.
* **Settings search:**
  * offline, it finds titles, descriptions, sections and keywords in every UI locale;
  * it opens the section, scrolls to the setting and highlights it;
  * Language-Learning-only settings are absent from General Learning workspaces;
  * TalkBack focus moves to the result;
  * RTL works.
* **Settings and Help:** their feature-parity inventories are complete.

### M8 — Onboarding and contextual guidance

* **First, the gap analysis** (document §11, steps 1–2), reviewed by the owner. Then the approved flow:
  * Welcome / Restore;
  * Interface language: only the UI locales that really exist;
  * Learning purpose;
  * Target and reference languages: the M5 catalog, availability shown separately;
  * Daily plan: the real "new cards per day" setting and the existing, optional reminder;
  * Workspace setup: optional sample decks;
  * Ready.
* Optional profile steps and contextual guidance follow OD-12.
* AC-01 to AC-15 of the document, including:
  * idempotent completion;
  * resume after interruption;
  * the restore path;
  * existing users never forced into onboarding;
  * no Phase 2 promise.
* The binding clarification (register): the onboarding choice decides only the **initial** workspace.

**Depends on:**
* the M5 catalog, availability model and Workspaces screen;
* M7, so that Settings is final;
* M1's Restore path;
* OD-12 and the approved gap analysis.

**Acceptance criteria:** the onboarding document's AC-01 to AC-15, as approved after the gap analysis, including:
* fresh install to the main app with no account and no network (AC-01);
* Back, Skip and resume never lose valid answers (AC-05, AC-06);
* the real "new cards per day" setting is written (AC-07);
* creating the workspace and sample decks is idempotent (AC-08);
* restore never deletes data or creates unwanted workspaces (AC-09);
* existing users are never forced into it (AC-10);
* no Phase 2 or AI/CEFR promise (AC-12);
* unit and UI tests for every path, interruption and accessibility (AC-14).

### M9 — Final localization, language-support and accessibility validation; polish

The last milestone that changes code: a string freeze follows it.
* **The ten UI locales:**
  * native review of every draft (OD-5), Persian included;
  * no hardcoded user-facing text (a lint or test check);
  * plurals;
  * a full RTL pass for Persian and Arabic;
  * locale-aware numbers and dates.
* **Learning-language support:**
  * validation of the catalog, custom languages, scripts, directions and the availability states;
  * sample languages that have no resources.
* **Accessibility (register row 8):**
  * TalkBack over every flow;
  * touch targets, contrast, 200 % font;
  * reduced motion;
  * Phase A's outstanding device validation.
* **Polish:**
  * motion with reduced-motion alternatives;
  * optional haptics;
  * DS-06 to DS-09.
* **Performance:** baselines of every redesigned screen against their targets; PL-1 re-measured.
* **Its acceptance is the full release matrix** of roadmap §7:
  * functionality, the 20 theme combinations, the ten locales, accessibility, reliability, performance;
  * upgrades from every historical version and from the installed app;
  * backup and restore;
  * the whole-app part of B2.7.

**Depends on:** M8 (every string exists); OD-5 (reviewers).

**Acceptance criteria:**
* **UI locales:**
  * every string of the ten UI locales is reviewed, and the result recorded in `LOCALIZATION_REVIEW_OUTSTANDING.md`;
  * a lint or test check finds no hardcoded user-facing text;
  * plurals are correct;
  * every screen passes in Persian and Arabic RTL.
* **Learning languages:** the catalog, custom languages, scripts, directions and resource-free languages are validated.
* **Accessibility:**
  * TalkBack passes every flow, with touch targets, contrast and 200 %;
  * reduced motion is respected;
  * Phase A's device validation passes.
* **Performance:** every redesigned screen meets its target (gates unchanged), and PL-1 is re-measured and recorded.
* **The full release matrix of roadmap §7** passes on the phone, including upgrades from every historical version and
  from the installed app.

### M10 — Release readiness and Yamora 1.0

Nothing new is built here.
* **Release engineering:**
  * production signing (Play App Signing; an upload key held by the owner);
  * the release AAB;
  * 16 KB alignment;
  * the advisory re-check.
* **The SDK 36 item-by-item device checklist.**
* **Distribution (OD-7):**
  * the Play pre-launch report;
  * the store listing and assets;
  * the privacy policy and data-safety form;
  * open-source licence notices in About;
  * release notes.
* **The optional closed beta** (OD-8).
* **A short verification of the signed release build:** installation, upgrade from the M9 build, a smoke pass. M9 has
  already run the full matrix.
* **1.0.0** is tagged after the owner's approval.

**Depends on:** M9; OD-6, OD-7 and OD-8.

**Acceptance criteria:**
* **The signed release AAB:** verified (`apksigner`, 16 KB alignment).
* **Play pre-launch report:** no blocking issue.
* **Store and legal:** the listing, data-safety form and privacy policy are complete and accurate; the licence notices
  are present; the advisories have been re-checked.
* **The signed build:** installs, and upgrades from the M9 build without data loss.
* **The beta:** if held, its blocking findings are fixed.
* **Release:** the owner's approval, then the tag 1.0.0.

## 6. Consolidation review

The goal: fewer builds and device cycles, without coupling unrelated failure modes or making a milestone too large to
accept in one pass.

| Candidate | Recommendation | Reason |
|---|---|---|
| The shell, core learning and card management (previously two milestones) | **Consolidated into M4** | The shell's inset fix moves every screen. Browse, Add/Edit and Review share card components and are verified as one lifecycle. **Saves one cycle.** |
| The language foundation, offline translation management, Workspaces, Quick Lookup and the Dictionary | **Consolidated into M5** | One availability model serves all of them. The Workspaces screen hosts the language pickers. Quick Lookup and the Dictionary share lookup and "save as card". **Saves one or two cycles.** |
| Offline translation management with Settings (previously planned there) | **Moved to M5** | It is a language-resource manager. Settings search then indexes it from M7. |
| M6 + M7 (applied tools; progress and preferences) | **Possible, not proposed by default** | No shared data path, so the risk is the size, not the coupling. Recommendation: decide after M6's design proposal (OD-1). Combining them saves one cycle, and Settings search would then index every final setting at once. |
| M1 + M2 (backup/merge; deck operations) | **Not recommended** | Both mutate data transactionally, with different failure modes and synthetic datasets. One blocking finding would also delay the HD-18 fix. B2.5 combined two halves of *one* feature; this would be two features. |
| M3 with any feature milestone | **No** | The owner requires a dedicated milestone, approved after its assessment. |
| M5 + M8 (languages; onboarding) | **No** | Onboarding must be designed on the accepted language foundation, which may include a migration. |
| M9 + M10 | **Acceptance consolidated, PRs kept apart** | M9's acceptance is the full release matrix. M10 changes no feature code and only verifies the signed release build briefly, so the full matrix is not run twice. |

**Result:** nine integrated implementation milestones (M1–M9), each with one full acceptance cycle, and the release step
M10 with a short verification of the signed build. With M6 and M7
combined, eight full cycles. The same scope without these consolidations would need about twelve full cycles: Browse
apart from core learning, the language foundation, Workspaces and Quick Lookup apart from the Dictionary and the
translation manager, and the full matrix repeated at the release.

## 7. Execution order and dependencies

```
M1 B2.6 ─▶ M2 B2.7 ─▶ M3 toolchain (assessment ▶ approval ▶ migration) ─▶ M4 shell, learning, cards
   ─▶ M5 languages, workspaces, dictionary ─▶ M6 applied tools ─▶ M7 progress, settings ─▶ M8 onboarding
   ─▶ M9 final validation and polish ─▶ M10 release ─▶ Yamora 1.0
```

* **M1 before M2:** data correctness first. They are independent, and can be swapped if the owner prefers.
* **M3's assessment** can run while M1 and M2 are reviewed. Its migration lands before M4.
* **M4 first among the screens:** the inset fix moves every screen.
* **M5 before M6, M7 and M8:**
  * Reader and Smart Practice use the language and lookup layer;
  * Settings search indexes M5's settings;
  * onboarding uses the catalog, the availability model and the Workspaces screen.
* **M6 and M7:** can swap, or be combined (§6).
* **M8 after every screen it leads into**, the Dictionary included (contextual guidance covers only features that
  exist).
* **M9:** after M8, when every string exists. Native reviews can start earlier for milestones already merged.
* **M10 last.**

**Parallel work for the owner, early on:**
* the Dictionary data-source decision (OD-2);
* reviewers for the UI locales (OD-5);
* the licence and channels (OD-6, OD-7);
* the onboarding gap-analysis review (OD-12).

## 8. The owner's decisions

| # | Decision | Status | Recommendation | Depends on | Concrete deliverable | Needed before |
|---|---|---|---|---|---|---|
| **OD-1** | The milestone plan: the set, the order, the naming (B2.7 redefined as M2) and the consolidation of §6 | open | Approve §5–§7; decide on M6 + M7 after M6's design proposal | — | This document approved; the register's "where planned" column and the B2 table updated; M1's plan document | M1 |
| **OD-2** | The **Standalone Offline Dictionary** | **decided** 2026-12-31: Phase 1, mandatory, Language Learning workspaces. **Open:** the data source and offline packs, licences, sizes, the languages covered, where it sits in the UI, the save flow | Openly licensed data with attribution. Downloadable per-language packs, managed beside the translation models with truthful availability. Lookups work fully offline once a pack is installed. Reuse Quick Lookup's result view and "save as card". No network dependency | M5's availability model | A short architecture note comparing candidate sources (licence, coverage, size, format, update path), approved before M5's implementation | M5 |
| **OD-3** | The **toolchain migration** | **decided** 2026-12-31: a dedicated milestone, approved after its assessment. **Open:** authorising the assessment, then the migration | Authorise the assessment now (unmerged, no production change). Decide the migration on its report, before M4 | — | `TOOLCHAIN_MIGRATION_ASSESSMENT.md` with verified CI results, the compatibility matrix, the alerts it closes, the risks and a rollback plan (§5, M3). Then, if approved, the migration PR and its regression acceptance | M4 |
| **OD-4** | The **redesign** | **decided** 2026-12-31: complete the Modern Premium redesign of the remaining screens, preserving functionality. **Open:** the working method, motion and haptics | Each redesign milestone opens with a design proposal: purpose, feature-parity inventory, states, RTL, 200 %, theme examples and screenshots. It is approved inside the milestone before implementation, as for B2.4. Motion stays subtle and respects reduced motion. Haptics are optional and **off by default** | OD-1 | One design proposal per redesign milestone (M1, M4, M5, M6, M7, M8); parity checklists in each acceptance | M4 |
| **OD-5** | The **ten UI locales** | **decided** 2026-12-31: kept; quality review planned; the UI is not translated into every learning language. **Open:** reviewers and the quality bar | The owner approves Persian. Native reviewers for `de`, `es`, `fr`, `tr`, `ja`, `ko`, `zh` and `ar` work from a glossary and screenshots in context. A string freeze follows M8. The review of merged milestones may start earlier | M8 (all strings exist) | A terminology glossary; one review package per locale (strings plus screenshots); the results recorded in `LOCALIZATION_REVIEW_OUTSTANDING.md` | M9 |
| **OD-6** | The **licence**: MIT stays, or the GPLv3 move under consideration (§8.1) | open | **Keep MIT for 1.0.** A GPLv3 move would first need a compatibility review: ML Kit, which Yamora depends on, is not open source | — | A decision record in the roadmap; `LICENSE` and `NOTICE` confirmed; licence notices in About | M10 |
| **OD-7** | The **distribution channels** | open | **Google Play** (Play App Signing; closed testing, then production). Optionally, signed APKs on GitHub Releases. **Not F-Droid for 1.0:** its policy excludes non-free libraries such as ML Kit, so it would need a separate build | — | The Play Console setup (owner); the upload key; the store listing and assets; the privacy policy; the data-safety form | M10 |
| **OD-8** | A **closed beta** before 1.0 | open | **Yes**: a short Play closed-testing round on the M9 build. It also measures onboarding time and friction with real users (the document's AC-15) | OD-7 | A beta plan; a feedback log; triage into the release-candidate fixes | M10 |
| **OD-9** | **Hierarchical merge semantics** (HD-18; roadmap §8.3 item 2) | open | Match a backup's workspace by mode and target and reference languages (and name for General Learning). Ask for a target when there is no single match. Recreate the hierarchy by path. Add only cards not already present (today's duplicate rule). Never change an existing card. Carry each added card's schedule and review history with it. Show a preview before the commit | — | The semantics in M1's plan; tests over every historical backup format | M1 |
| **OD-10** | **Home counts** versus study-deck exclusions (roadmap §8.3 item 1) | open | Home counts what *Start review* would queue (exclusions applied), with a short note when decks are excluded | — | The decision recorded; the change and its tests in M4 | M4 |
| **OD-11** | **Undo for deck operations** (none today) | open | **Not required for 1.0.** Every deck operation already has a precise preview and a confirmation, and recovery backups protect restore and merge. Re-evaluate after the beta | M2 | The decision recorded; if yes, its scope in M2 | M2 |
| **OD-12** | **Onboarding** | **open**: the document v0.1 has now been shared with the development session (the copy of 2026-12-31, SHA-256 `fe704d5d…25a5bd1`). Its open points (§12): the screens, a mascot, the profile options, the mapping to the data model (reference language, level, the global or per-workspace new-card limit, workspace structure), the General and Both paths, sample decks, existing and restored users, reminders, the milestone number | M8. Keep the main flow to the required steps (§5, M8). Ask the optional profile questions after entry, and store them only where Phase 1 uses them (document §7). No mascot for 1.0. Keep the new-card limit global unless a reviewed migration is approved. Offer the existing reminder as opt-in. Existing users are never forced through onboarding | M5, M7 | The document added to the repository (by the owner, or by the development session with approval); M8's gap analysis; the approved flow specification | M8 |

## 9. Out of Phase 1

* P2-01 to P2-10 (§3), and the document's unapproved suggestions (§4 of the document).
* Learning Analytics, FSRS personalization, Personalized Intelligence and iOS: separate streams, unchanged here. The
  onboarding document asks for them to be reconciled with this plan later, a decision for the owner.
* A configurable daily learning goal: only as a separately approved learning feature, roadmap §5.1. Onboarding's daily
  plan sets the existing "new cards per day" setting.
* Any learning-algorithm change.
* Translating the UI into further languages (§2 item 3).
