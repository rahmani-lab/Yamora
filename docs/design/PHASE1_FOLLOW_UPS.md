# Phase 1 follow-ups

Non-blocking items found during physical-device acceptances. Each one is tracked here **separately from the phase in
which it was found**, and none of them widens that phase's scope. An item is scheduled only with the owner's approval.

| Id | Found in | Area | Item | Status |
|---|---|---|---|---|
| FU-1 | B2.4b acceptance, scenario 15 (2026-12-19) | Bottom navigation | At 200 % font scale the bottom navigation labels are truncated. | open |
| FU-2 | B2.4b acceptance (2026-12-19) | Statistics | A chart axis label is clipped. | open |
| FU-3 | B2.4b acceptance, scenario 15 (2026-12-19) | Browse | At 200 % font scale the card and progress-indicator layout is abnormal. | open |
| FU-4 | B2.4b acceptance (2026-12-19) | Decks | The difference between a deck's **direct** card count (the M1 cards marker) and its **subtree** card count (the meta line) should be clearer to users. | **addressed in M2** (option A, approved 2027-01-02; `docs/engineering/M2_HIERARCHY_OPERATIONS.md` §1); closed at M2's device acceptance |

Notes:
* FU-1 to FU-3 concern screens that B2.4b did not change (the navigation shell, Statistics, Browse). They are
  accessibility and large-font layout issues, to be designed and verified at 200 % font scale on the device.
* FU-4 concerns B2.4b's M1 markers (`B2.4_RECURSIVE_DECKS_PROPOSAL.md` §2.1). Any change to how they are worded or shown
  is a design decision for the owner, outside B2.4b.
* Source: the owner's B2.4b acceptance report for commit `31501cf1c2d1d4b785a0c0d9e295006f5fce7b5e`
  (`docs/engineering/B2.4B_RECURSIVE_DECKS_SCREEN.md` §8).
* **B2.4c acceptance (2026-12-20, commit `74b9bf2`):**
  * The previous follow-ups stay open.
  * The owner's large-font RTL observations from that session are associated with FU-1 to FU-4 where they apply; no
    new follow-up was opened for them.
  * The one required correction, B2.4c-UX-01 (the drill-in chevron was not interactive), was fixed within B2.4c and is
    not a follow-up. It is **closed**: verified on the device on 2026-12-20 (commit `3b5a557`;
    `docs/engineering/B2.4C_FOCUSED_DECK_VIEW.md` §7).
  * After B2.4c's final acceptance, FU-1 to FU-4 remain **open** as separate Phase 1 follow-ups.
* **B2.4d acceptance (2026-12-21, commit `57c47bc`):** all 11 scenarios passed; no new follow-up was opened. FU-1 to
  FU-4 remain **open** (`docs/engineering/B2.4D_DECK_SEARCH.md` §6).
* **B2.4e final acceptance (2026-12-27, commit `aacd6ba`):** passed on the phone, the performance verification included.
  FU-1 to FU-4 remain **open**.
  Recorded, not opened as follow-ups (`docs/engineering/B2.4_COMPLETION_REPORT.md` §6–§7):
  * PL-1, the in-app Home → Decks first opening (320.8 ms against 300 ms), accepted by the owner as non-blocking (X-1);
  * the intermittent `DecksStaleDatasetTest` assertion, which predates B2.4e. **Fixed at its cause in M3a**
    (2027-01-02): a race in `DecksViewModel`'s search. The search's debounced query and index could belong to an
    earlier search session for a moment (`docs/engineering/M3A_TOOLCHAIN_MIGRATION.md` §3). **Closed:** merged with M3a
    (`456ed63`, 2027-01-02).
* **B2.5 final acceptance (2026-12-31, commit `8898f7c`):** passed on the phone, the targeted B2.5-UX-01 checks
  included. B2.5-UX-01 was fixed within PR #74 and is **closed**; it is not a follow-up. No new follow-up was opened.
  FU-1 to FU-4 remain **open** (`docs/engineering/B2.5_HIERARCHY_MANAGEMENT.md` §9.2, §10.6).
* **M2 (B2.7, implementation 2027-01-02):** FU-4 is addressed with option A, approved with the M2 design:
  * rows with sub-decks read "170 cards in all";
  * the markers read "12 here" and "3 sub-decks".

  It is closed at M2's device acceptance. FU-1 to FU-3 remain **open**.
