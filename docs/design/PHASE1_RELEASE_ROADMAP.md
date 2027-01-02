# Yamora 1.0 — remaining Phase 1 roadmap

**Status:** **approved** by the owner on 2026-12-31 (revision 4), with the decisions OD-1 to OD-12 and the final
corrections recorded in §8 and §10. Prepared after the merge of B2.5 (PR #74), it incorporates the owner's corrections
of 2026-12-31 (§2) and gives each milestone its dependencies and acceptance criteria (§5). **M1 (B2.6) is authorised to
start**; each later milestone starts in the approved order (§7). **Update (owner, 2027-01-01):** M1 is complete
(merged as `b8fdb5f`). After the toolchain assessment, M3 is split into **M3a**, the minimal security migration, which
comes **before M2**, and **M3b**, the broader modernization, assessed after M2 and before M4 (§5 M3, §7). M2 stays
pending until M3a is complete.

**Phase 1** = completing the existing product and roadmap, quality and release readiness, **plus onboarding**. This is
the owner's binding scope in the onboarding and phase-scope document
([`docs/product/Yamora_Onboarding_and_Phase_Scope_v0.1_FA.md`](../product/Yamora_Onboarding_and_Phase_Scope_v0.1_FA.md), v0.1,
2026-12-19, §3). The document's ten Phase 2 features, P2-01 to P2-10, stay out of Phase 1 and must not block the
release (its §4). The wider product streams the roadmap keeps separate also stay outside: Learning Analytics, FSRS
personalization, Personalized Intelligence and iOS (`UI_UX_ROADMAP.md` §8).

**Working rules kept:**
* one integrated implementation PR and one consolidated physical-device acceptance cycle per milestone, wherever
  practical (§6 reviews where milestones can safely be combined);
* no Kotlin, AGP, Gradle, dependency or toolchain upgrade without the owner's explicit approval;
* no schema change without its own reviewed migration (v10 today);
* no learning-algorithm change, no rebranding, no relicensing (MIT for 1.0, OD-6), and no Phase 2 functionality or
  other expansion of the release-critical scope;
* **every existing benchmark target and gate is kept, with exactly its approved exception scope**: X-1 to X-3 as
  recorded; X-4 for PR #73 only; X-5 for PR #74 only. This roadmap introduces no stricter or weaker gate; a new gate
  needs the owner's approval. D-9 stands;
* green CI on API 26 and API 36 on every final head;
* **historical migrations and upgrades are tested only with isolated test installations and fixtures.** The owner's
  personal Yamora Debug installation is never downgraded, uninstalled or cleared; device packages use `adb install -r`
  only;
* a schema migration is reviewed by the owner before it is implemented;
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

## 2. The owner's corrections of 2026-12-31 (binding)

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
| Toolchain migration, stage 1: Kotlin 2.4.21, KSP 2.3.16, Room 2.7.2 (clears alert #55) | `TOOLCHAIN_MIGRATION_ASSESSMENT.md` | **M3a** (approved 2027-01-01; before M2) |
| Toolchain migration, stage 2: AGP 9, Gradle 9, Compose BOM; AndroidX, DataStore, coroutines, kotlinx-serialization, Room 2.8 | `INFRASTRUCTURE_CLOSURE.md` §4, §5; `TOOLCHAIN_MIGRATION_ASSESSMENT.md` §13 | **M3b** (a separate assessment after M2, then approval) |
| The intermittent `DecksStaleDatasetTest` assertion | B2.4 report §6 | M3a |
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

**Status (2027-01-01):** implemented in PR #76. **Device acceptance passed** (owner, 2027-01-01, acceptance commit
`491ecc8`). The owner resolved the open decisions (report §12) and approved the merge, subject to a green final head
and confirmed production-code equivalence; report: `docs/engineering/B2.6_HIERARCHICAL_BACKUP.md`.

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

**Status (2027-01-02):** the design was approved (D-1 to D-7, FU-4 option A, R-1 to R-8;
`docs/design/M2_DESIGN_PROPOSAL.md`). It is **implemented in one integrated PR, under review and not merged**
(`docs/engineering/M2_HIERARCHY_OPERATIONS.md`). It awaits its one consolidated device-acceptance cycle and the owner's
explicit merge approval.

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
* **Inline tree expansion without a fixed depth limit** (register row 16; owner, 2027-01-01, from the M1 device
  acceptance):
  * inline expansion without a fixed depth limit;
  * the **visual indentation capped**, not the navigation depth;
  * focused views still available by explicit deck selection;
  * performance (the B2.4 targets and gates), RTL, accessibility and the existing deck operations preserved.

  It replaces the B2.4 inline-limit decision; M2's design proposal states the new rule.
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
* **Inline expansion without a fixed depth limit (row 16):**
  * a chain deeper than the former inline limit expands inline, at every level;
  * the indentation stops growing at its cap, at every font size and in RTL;
  * the focused view still opens by explicit deck selection;
  * the B2.4 list targets and gates are met with the deep chains expanded;
  * TalkBack reads each row's level;
  * every deck operation works on rows below the former limit.
* **Hierarchy validation:**
  * the existing performance targets and gates are met on the large datasets;
  * migration from v10 is unchanged;
  * the device acceptance covers the B2.5 synthetic data plus a merge-and-group dataset.

### M3 — Toolchain migration, in two stages: M3a and M3b

**Security driver (owner, 2027-01-01):** Dependabot alert #55 (GHSA-r937-wjx7-w2jp, CVE-2026-53914) is fixed only by
Kotlin ≥ 2.4.20. Until then, exception E-1 (`docs/maintenance/DEPENDENCY_POLICY.md` §2-bis) keeps the local build
cache off; it expires on 2027-03-31 at the latest.

**The assessment (done; OD-3).** `docs/maintenance/TOOLCHAIN_MIGRATION_ASSESSMENT.md`, from the unmerged spike
branches `spike/m3-*`, which are kept with their results. It compared Kotlin 2.4.20, 2.4.21 and 2.5.0 on CI (API 26
and API 36). **The owner approved its recommendation on 2027-01-01 and split M3 into two documented stages.**

#### M3a — the minimal security and toolchain migration (before M2)

**Status (2027-01-02): complete.**
* device-accepted (acceptance commit `caf6e51`);
* merged as `456ed63` (PR #77), with `main`'s CI green;
* alert #55 fixed by the remediation;
* exception E-1 closed and the build cache re-enabled (PR #78);
* report: `docs/engineering/M3A_TOOLCHAIN_MIGRATION.md` §12.

* **Scope, strictly:**
  * Kotlin 2.4.21, KSP 2.3.16 and Room 2.7.2; `kotlinOptions` becomes `compilerOptions`;
  * `10.json` in Room 2.7's format (approved: no schema change, the same identity hash; the strict check that the
    committed file equals the regenerated one is kept);
  * a test helper's explicit type (Kotlin 2.4);
  * the Baseline Profile regenerated;
  * the intermittent `DecksStaleDatasetTest` assertion fixed at its cause.

  **Nothing else:** no unrelated dependency upgrade, no relaxed assertion, no changed performance threshold.
* **The local build cache stays off throughout M3a** (E-1). A separate one-line PR re-enables it, only after alert #55
  is verified closed on `main`. The alert stays open until then.
* **Acceptance criteria (owner, 2027-01-01):**
  1. the Baseline Profile regenerated, and performance verified with the regenerated profile;
  2. database identity, SQL schema and historical migration compatibility confirmed;
  3. database rollback compatibility rehearsed on an isolated emulator, never by downgrading the owner's phone;
  4. every existing unit and instrumented test, the release artifact checks, signing and 16 KB alignment verified;
  5. every existing performance threshold unchanged;
  6. the UI screenshots verified, the ones not inspected in the assessment included;
  7. one consolidated, targeted device-acceptance package, with an in-place installation and data-preservation
     safeguards;
  8. Dependabot alert #55 kept open until the remediation on `main` is verified.
* **Depends on:** the approved assessment. It merges only after the owner's final device acceptance and explicit
  approval. **M2 stays pending until M3a is complete.**

#### M3b — the broader modernization (after M2, before M4)

* **A separate assessment, then its own approval:**
  * AGP 9 with Gradle 9 (built-in Kotlin, the `kotlin-android` plugin removed);
  * the Compose BOM;
  * AndroidX (Lifecycle, Navigation, Activity);
  * DataStore, kotlinx-coroutines, kotlinx-serialization and Room 2.8 (Dependabot PRs #20–#22);
  * the lines of `gradle/security-constraints.txt` that the toolchain then makes unnecessary.

  targetSdk 37 is a later, separate step (Google Play is expected to require it in about August 2027; not verified).
* **Why before M4:**
  * the redesigns are then built and accepted once, on the final toolchain;
  * a Compose upgrade changes component behaviour (B2.5-UX-01 came from Compose 1.7's dialog sizing);
  * M5's possible migration is then written for the final Room.
* **Depends on:** M2 complete; its own approval (OD-3).

**Acceptance criteria:**
* **The assessment report (met, 2027-01-01):** on the spike branches' CI, API 26 and API 36:
  * build, unit tests, lint and instrumented tests green;
  * every benchmark within its gate;
  * the release APK and AAB built, signed with a disposable key, 16 KB aligned;
  * alert #55 remediated by every candidate;
  * `10.json`'s difference explained;
  * the risks and the rollback plan.
* **M3a:** the eight criteria above, on its final head, plus:
  * identical test outcomes (no functional change);
  * a device regression pass as an in-place update: certificates match, the owner's data is intact.
* **M3b:** defined by its own assessment.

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

**Depends on:** M3b (the final toolchain); OD-4 and OD-10.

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
* **Duplicates:** a custom language that duplicates a catalog entry or another custom language (the same tag, or the same
  name and direction) is detected and handled explicitly; nothing is created twice.
* **Writing direction:** each language's direction is persisted and applied in every field that shows it.
* **Historical backups:** backups of every earlier version restore unchanged, and backups made with custom languages
  restore them faithfully.
* **Schema:** if custom languages need a migration, it is presented to the owner for review **before** it is
  implemented (working rules).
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

The last feature milestone. A feature and string freeze follows it, which **does not prevent release-blocking fixes**:
those found in M9 or in the beta are fixed with a targeted regression, and the affected acceptance is renewed where
needed.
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
* **Performance:** the existing targets and gates, unchanged, with their approved exception scopes; each redesigned
  screen's performance measured and reported against the baseline (roadmap §7); PL-1 re-measured. No new gate without
  the owner's approval.
* **Its acceptance is the full release matrix** of roadmap §7:
  * functionality, the 20 theme combinations, the ten locales, accessibility, reliability, performance;
  * upgrades from every historical version, on **isolated test installations and fixtures** (never the owner's
    personal installation);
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
* **Performance:** the existing gates pass with their approved exception scopes, no gate changed; each redesigned
  screen's measurement is reported against the baseline; PL-1 is re-measured and recorded.
* **The full release matrix of roadmap §7** passes on the phone. Historical upgrades are tested on isolated test
  installations and fixtures; the owner's personal Yamora Debug installation is only ever updated in place.
* **Release-blocking fixes** found here or in the beta pass a targeted regression, and their acceptance is renewed
  where the fix requires it.

### M10 — Release readiness and Yamora 1.0

Nothing new is built here, apart from release-blocking fixes (M9).
* **Release engineering:**
  * **production signing**, distinct from debug signing:
    * the production app (`com.rahmanilab.yamora`) is signed with the release identity;
    * Yamora Debug (`com.rahmanilab.yamora.debug`) keeps its debug key;
  * **one signing identity for both channels (OD-7):** Play App Signing with the app signing key that the GitHub
    Releases APKs are also signed with, so that either channel's build updates the other's (verified before
    publication);
  * the release AAB validated with `bundletool`, and the APKs it generates checked with `apksigner verify` and
    `zipalign -c -P 16`;
  * 16 KB page-size compatibility verified: ELF segment alignment of the 64-bit native libraries, and a 16 KB
    emulator run;
  * the advisory re-check.
* **The SDK 36 item-by-item device checklist.**
* **Distribution (OD-7):**
  * the Play pre-launch report;
  * the store listing and assets;
  * the privacy policy and data-safety form;
  * open-source licence notices in About;
  * release notes.
* **The closed beta** (OD-8, approved), on the Play closed-testing track, with the testers recruited early (§7).
* **A short verification of the signed release build:**
  * installation;
  * a **production-to-production upgrade**: an earlier build with the same identity and signing, updated to the
    release, in both channels and across them;
  * a smoke pass (M9 has already run the full matrix).
* **No in-place update from Yamora Debug to the production app is attempted:** they have different application ids
  and signing. Moving data from Debug to the production app is verified separately, by **backup and restore**.
* **1.0.0** is tagged after the owner's approval.

**Depends on:** M9; OD-6, OD-7 and OD-8.

**Acceptance criteria:**
* **The release AAB:** validated with `bundletool`; the generated APKs pass `apksigner verify` (the production
  certificate, not the debug one) and `zipalign -c -P 16`; 16 KB compatibility is verified.
* **Channels:** the Play and GitHub Releases builds carry the same signing certificate, and each updates the other.
* **Play pre-launch report:** no blocking issue.
* **Store and legal:** the listing, data-safety form and privacy policy are complete and accurate; the licence notices
  are present; the advisories have been re-checked.
* **The signed build:** installs; production-to-production upgrades keep every piece of data; Debug-to-production
  data transfer works by backup and restore; the owner's personal Yamora Debug installation is untouched.
* **The beta:** completed before the production release, with its blocking findings fixed and regression-tested.
* **Play account:** the account-specific requirements verified in the Play Console (§7) are met, production access
  included.
* **Release:** the owner's approval, then the tag 1.0.0.

## 6. Consolidation review

The goal: fewer builds and device cycles, without coupling unrelated failure modes or making a milestone too large to
accept in one pass.

| Candidate | Recommendation | Reason |
|---|---|---|
| The shell, core learning and card management (previously two milestones) | **Consolidated into M4** | The shell's inset fix moves every screen. Browse, Add/Edit and Review share card components and are verified as one lifecycle. **Saves one cycle.** |
| The language foundation, offline translation management, Workspaces, Quick Lookup and the Dictionary | **Consolidated into M5** | One availability model serves all of them. The Workspaces screen hosts the language pickers. Quick Lookup and the Dictionary share lookup and "save as card". **Saves one or two cycles.** |
| Offline translation management with Settings (previously planned there) | **Moved to M5** | It is a language-resource manager. Settings search then indexes it from M7. |
| M6 + M7 (applied tools; progress and preferences) | **Kept separate; reconsidered when appropriate** (OD-1) | No shared data path, so the risk is the size, not the coupling. Reconsidered after M6's design proposal. Combining them saves one cycle, and Settings search would then index every final setting at once. |
| M1 + M2 (backup/merge; deck operations) | **Not recommended** | Both mutate data transactionally, with different failure modes and synthetic datasets. One blocking finding would also delay the HD-18 fix. B2.5 combined two halves of *one* feature; this would be two features. |
| M3a or M3b with any feature milestone | **No** | The owner requires dedicated toolchain stages, each approved after its assessment. |
| M5 + M8 (languages; onboarding) | **No** | Onboarding must be designed on the accepted language foundation, which may include a migration. |
| M9 + M10 | **Acceptance consolidated, PRs kept apart** | M9's acceptance is the full release matrix. M10 changes no feature code and only verifies the signed release build briefly, so the full matrix is not run twice. |

**Result:** nine integrated implementation milestones (M1–M9), each with one full acceptance cycle, and the release step
M10 with a short verification of the signed build. With M6 and M7
combined, eight full cycles. The same scope without these consolidations would need about twelve full cycles: Browse
apart from core learning, the language foundation, Workspaces and Quick Lookup apart from the Dictionary and the
translation manager, and the full matrix repeated at the release.

## 7. Execution order and dependencies

```
M1 B2.6 ─▶ M3a toolchain, security stage ─▶ M2 B2.7 ─▶ M3b toolchain (assessment ▶ approval ▶ migration)
   ─▶ M4 shell, learning, cards
   ─▶ M5 languages, workspaces, dictionary ─▶ M6 applied tools ─▶ M7 progress, settings ─▶ M8 onboarding
   ─▶ M9 final validation and polish ─▶ M10 release ─▶ Yamora 1.0
```

* **M1 before M2:** data correctness first. They are independent, and can be swapped if the owner prefers.
* **M3a before M2 (owner, 2027-01-01):**
  * M2 is built, measured and accepted once, on the final Kotlin and Room;
  * Merge and Group Decks is written on the Room it ships with;
  * alert #55 closes before exception E-1 expires.
* **M3b after M2:** its assessment is separate. Its migration lands before M4, so the redesigns are built and accepted
  on the final Compose.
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

**Parallel work, started early rather than in M10:**
* **Release-account preparation (owner, from now):**
  * check, in the Play Console, the requirements that apply to this developer account: its type, identity
    verification, whether a closed test is required, its tester count and duration, and how production access is
    applied for and approved;
  * set up the closed-testing track and recruit testers early, so that a required testing period is complete before
    M10;
  * decide the signing-key strategy for Play and GitHub Releases (OD-7).

  The public Play Console Help pages could not be reached from the development session on 2026-12-31, so the general
  policy was not re-read there. The last version known to the development session, **not verified**: a new
  *personal* developer account must run a closed test with at least 12 opted-in testers for at least 14 consecutive
  days before it can apply for production access, and organization accounts are exempt. The account's own Play Console
  is authoritative.
* **Language reviews:** the reviewers for the ten UI locales (OD-5), reviewing each milestone once it is merged.
* **Dictionary sources:** the assessment of the offline data sources (OD-2), before M5.
* **Toolchain:** the isolated assessment (OD-3) was done after M1. It led to M3a (before M2) and M3b (after M2).

## 8. The owner's decisions (all decided, 2026-12-31)

| # | Decision (owner, 2026-12-31) | Depends on | Concrete deliverable | Needed before |
|---|---|---|---|---|
| **OD-1** | **Approved.** M1–M10 retained. Combining M6 and M7 is reconsidered when appropriate (after M6's design proposal). | — | This document approved; the register's "where planned" column and the B2 table updated; M1's plan in its implementation report | M1 |
| **OD-2** | The **Standalone Offline Dictionary** stays **mandatory**. Before M5: assess **openly licensed offline data sources**, their language coverage, attribution, pack sizes and update mechanisms. Language selection stays **independent of resource availability**. | M5's availability model | A dictionary-sources assessment (licence, coverage, attribution, size, format, update path), presented before M5's implementation | M5 |
| **OD-3** | **The isolated toolchain assessment is approved now; the production migration is not.** The migration is requested only after verified compatibility, security impact, CI and benchmark results, and rollback risks have been presented. | — | `TOOLCHAIN_MIGRATION_ASSESSMENT.md` from an unmerged spike branch (§5, M3); then, only if approved, the migration PR and its regression acceptance. **2027-01-01:** the assessment's recommendation approved as **M3a**, before M2: Kotlin 2.4.21, KSP 2.3.16, Room 2.7.2, with Room 2.7's `10.json` format accepted. The build cache stays off through M3a and is re-enabled by a separate PR once alert #55 is verified closed on `main`. **M3b** is a separate assessment after M2 | M2 (M3a); M4 (M3b) |
| **OD-4** | **Approved.** The Modern Premium redesign is completed with **all existing functionality preserved**. **One integrated design proposal per milestone.** Reduced motion is respected; **haptics are optional and off by default.** | OD-1 | One design proposal per redesign milestone; feature-parity checklists in each acceptance | M4 (M1 for the Backup & Restore screens) |
| **OD-5** | **All ten current UI locales are kept**, with a **documented translation-quality review**. Reviews of completed milestones **start early**. | — | A terminology glossary; one review package per locale; results recorded in `LOCALIZATION_REVIEW_OUTSTANDING.md`, milestone by milestone | M9 (final) |
| **OD-6** | **MIT is retained for Yamora 1.0. No relicensing.** | — | The decision recorded in the roadmap (§8.1); licence notices in About | M10 |
| **OD-7** | Distribution: **Google Play** and **signed GitHub Releases**. **Signing and cross-channel update compatibility are verified before publication.** F-Droid is **outside** the 1.0 release-critical scope. | — | The signing-key strategy (one app signing certificate for both channels); the Play Console setup; the store listing and assets; the privacy policy; the data-safety form; the GitHub release procedure | M10 (account preparation from now, §7) |
| **OD-8** | **Approved:** a **closed beta** before the production release. | OD-7 | A beta plan on the closed-testing track; testers recruited early; a feedback log; triage into release-blocking fixes | M10 (recruitment from now, §7) |
| **OD-9** | **Approved: the proposed hierarchical backup merge**, with **explicit destination selection** whenever a workspace or deck match is ambiguous. Hierarchies are **never silently flattened**; existing cards are **never overwritten**; scheduling and review history are **never discarded**. **The preview and the committed result agree.** | — | The merge semantics in M1's implementation report; tests over every historical backup format | M1 |
| **OD-10** | **Approved.** Home's review counts represent the **actual review queue** and respect the exclusions. The raw deck and subtree counts stay, **clearly labelled**, and are distinguished from daily eligibility and limits. | — | The change and its tests in M4 | M4 |
| **OD-11** | A **general-purpose Undo** for deck operations is **not required for 1.0**. Explicit destructive choices, previews, transactional integrity and recovery safeguards are preserved. | — | — (recorded) | — |
| **OD-12** | **Approved: the proposed onboarding direction.** The onboarding and phase-scope document is added to the repository as a product reference (`docs/product/`). **No mascot for 1.0.** Kept: existing users (never forced into onboarding), optional reminders, a restore-first entry, and the onboarding choice selecting only the initial workspace. **No unused profile data is collected.** | M5, M7 | The document in `docs/product/`; M8's gap analysis; the approved flow specification | M8 |

## 9. Out of Phase 1

* P2-01 to P2-10 (§3), and the document's unapproved suggestions (§4 of the document).
* Learning Analytics, FSRS personalization, Personalized Intelligence and iOS: separate streams, unchanged here. The
  onboarding document asks for them to be reconciled with this plan later, a decision for the owner.
* A configurable daily learning goal: only as a separately approved learning feature, roadmap §5.1. Onboarding's daily
  plan sets the existing "new cards per day" setting.
* Any learning-algorithm change.
* Translating the UI into further languages (§2 item 3).

## 10. Approval record (owner, 2026-12-31)

The owner approved this roadmap in PR #75 with the decisions in §8 and these final corrections, recorded in the
sections named:

1. **Google Play requirements and early preparation.** The account-specific release requirements are verified in the
   Play Console, closed testing and production access included. Release-account preparation and tester recruitment
   start early, not in M10 (§7, M10).
2. **Release engineering.**
   * The AAB and its generated APKs are validated with their proper tools; 16 KB compatibility is verified.
   * Production signing is distinguished from debug signing.
   * No incompatible in-place update from Yamora Debug to the production app is attempted. Production-to-production
     upgrades are tested with a compatible identity and signing; backup-based data transfer is verified separately
     (M10).
3. **Historical migrations and upgrades** are tested with isolated test installations and fixtures. The owner's
   personal Yamora Debug installation is never downgraded, uninstalled or cleared (working rules, M9).
4. **Release-blocking fixes** found in M9 or in the beta are allowed, with a targeted regression and renewed
   acceptance where required; the freeze does not prevent them (M9).
5. **Benchmark gates:** every existing gate is kept with its approved exception scope; the reconciliation introduces
   no stricter or weaker gate (working rules, M9).
6. **Languages:** comprehensive language support, custom-language persistence, duplicate handling, writing direction
   and historical backup compatibility are verified. Any required schema migration is reviewed before implementation
   (M5).
7. **Scope:** no Phase 2 functionality, no learning-algorithm change, no rebranding, no expansion of the
   release-critical scope (working rules, §3).

**Next:** M1 (B2.6) as one integrated milestone: one implementation PR, one consolidated implementation report, full CI
and one device-acceptance package; repository and UI work are not split into separate acceptance cycles. It stops only
for decisions involving material data-loss risk, schema changes, security, incompatible dependencies or significant
product-design ambiguity. It stays unmerged until the owner's final device acceptance and explicit merge approval.
