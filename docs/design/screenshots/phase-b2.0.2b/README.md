# B2.0.2b Recovery backups: actual screenshots

**Approved design (2026-12-08):** the owner validated this UI on a physical Samsung Galaxy A73 5G (isolated Yamora Debug
build); no further visual refinements are required for B2.0.2.

**Actual device screenshots**, not mockups. They show the real `RecoveryBackupsContent` screen and the real
`DataOperationDialogs`, captured by `RecoveryBackupScreenshots` (androidTest):
- data: fixed sample data;
- device: API 36 x86_64 emulator, Pixel 6 profile (1080 × 2400 px);
- capture: `UiAutomation.takeScreenshot`, so each dialog and menu appears over its dimmed screen.

The instrumented workflow uploads the full-resolution files on every run as `ui-screenshots-api26` and
`ui-screenshots-api36`. These sheets downscale them to columns **Light | Dark | Persian (RTL) | Font 200 %**.

| File | Scenes |
|---|---|
| `01-recovery-backups-screen.png` | the list (storage summary, device-only note, coverage line, one card per backup); the card's ⋮ menu with Delete; coverage details expanded; the excessive-storage warning; the empty state |
| `02-confirmations.png` | restore a picked file (Merge / Replace) with the safety backup on and off (warning); Undo, with the warning that all learning data changed since is replaced and the review count as extra information; restore from the list |
| `03-progress-and-delete.png` | progress while saving the recovery backup (Cancel offered) and while replacing (cannot be cancelled); delete confirmation |

Notes:
- Animations are switched off on the CI emulators, so the indeterminate progress bar appears as its track only. On a
  device it moves.
- The Persian translations are drafts awaiting native review (`../../LOCALIZATION_REVIEW_OUTSTANDING.md` §6).
- Physical-device review on the Galaxy A73: passed (`docs/engineering/RECOVERY_BACKUP_UI.md` §7).
