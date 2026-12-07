# Phase B1 Home (layout B): actual emulator screenshots

**These are real screenshots of the real app (Compose) on an Android 16 / API 36 x86_64 emulator** (Google APIs image): the real
`MainActivity`, navigation shell, bottom navigation, `HomeViewModel` and database, driven by an instrumented test that writes real
cards into the app's own database and takes the screenshot of the device screen. They are **not** HTML/CSS mockups. The only
exception is the loading state, which lasts milliseconds in the real app and is therefore the real Home composable in a replica
of the app shell (Scaffold plus the real bottom-navigation destinations); that is noted again under the sheets below. The capture
code ran from throwaway branches (`experiment/b1f-after`, `experiment/b1f-before`) and is not part of the app or this PR.

Screen sizes are emulated with `wm size` / `wm density` (default font and display scale unless stated): **411 × 914**, **393 × 851**,
**360 × 800** and **360 × 640 dp**, each with **gesture** and **3-button** system navigation. Wider design records:
[`../../HOME_LAYOUT_ALTERNATIVES.md`](../../HOME_LAYOUT_ALTERNATIVES.md), [`../../KNOWN_ISSUE_SYSTEM_INSETS.md`](../../KNOWN_ISSUE_SYSTEM_INSETS.md).

| File | Content |
|---|---|
| `01-…` to `06-before-after-*` | **Before and after, same real data, four sizes side by side.** Top row: the refined layout the maintainer rejected (PR #31 before this change). Bottom row: layout B. Due and new, caught up and empty workspace, in 3-button (01 to 03) and gesture (04 to 06) navigation. |
| `p?-…-A-default-light.png` | Per size: layout B, light, default font: empty, due and new, caught up, in gesture then 3-button navigation. |
| `p?-…-B-states.png` | Per size, 3-button: new only, due only, general-study workspace, long workspace name, loading (replica shell). |
| `p?-…-C-dark-rtl.png` | Per size, 3-button: Material Dark (empty, due and new, caught up), Persian RTL (empty, due and new, caught up), Arabic RTL (due and new). |
| `p?-…-D-font.png` | Per size, 3-button: font scale 130 % and 200 % (empty, due and new, caught up, long name). The 200 % screens scroll. |
| [`MEASURED_BOUNDS.md`](MEASURED_BOUNDS.md) and `measured/` | **Measured element bounds** read from the real accessibility tree and window insets (before and after), the Add a card visibility table for every state and size, and the system-bar overlap check. |

Palette: the default Indigo Slate (the app's default settings). Other palettes and surfaces are covered by the unit tests
(`HomeContrastTest`, 20 combinations) and the earlier controlled renders; they were not re-captured here.

Limits: one emulator image; physical devices, tablets, landscape with a cutout and TalkBack are not covered (maintainer validation).
