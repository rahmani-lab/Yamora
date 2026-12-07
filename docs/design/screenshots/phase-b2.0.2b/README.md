# B2.0.2b Recovery backups: actual screenshots

**Actual device screenshots**, not mockups. They show the real `RecoveryBackupsContent` screen and the real
`DataOperationDialogs`, captured by `RecoveryBackupScreenshots` (androidTest):
- data: fixed sample data;
- device: API 36 x86_64 emulator, Pixel 6 profile (1080 × 2400 px);
- capture: `UiAutomation.takeScreenshot`, so each dialog appears over its dimmed screen.

The instrumented workflow uploads the full-resolution files on every run as `ui-screenshots-api26` and
`ui-screenshots-api36`. These sheets downscale them to columns **Light | Dark | Persian (RTL)**.

| File | Scenes |
|---|---|
| `01-recovery-backups-screen.png` | the list (three backups: before recovery, before restore, before merge); the excessive-storage warning; the empty state |
| `02-confirmations.png` | restore a picked file (Merge / Replace) with the safety backup on and off (warning); Undo with "reviews recorded since"; restore from the list |
| `03-progress-and-delete.png` | progress while saving the recovery backup (Cancel offered) and while replacing (cannot be cancelled); delete confirmation |

Notes:
- Animations are switched off on the CI emulators, so the indeterminate progress bar appears as its track only. On a
  device it moves.
- The Persian translations are drafts awaiting native review (`../../LOCALIZATION_REVIEW_OUTSTANDING.md` §6).
- The final check is the physical-device review on the Galaxy A73 (`docs/engineering/RECOVERY_BACKUP_UI.md` §7).
