# Phase B1 Home, adaptive vertical spacing: actual emulator screenshots

**Real screenshots of the real app (Compose) on an Android 16 / API 36 x86_64 emulator**, the same method as `../phase-b1/` (real `MainActivity`, navigation shell, bottom bar, `HomeViewModel`, database; an instrumented test writes real cards and screenshots the device screen). Not mockups. The loading state is the real Home composable inside a replica of the app shell (the real loading state lasts milliseconds). The capture code ran from throwaway branches (`experiment/b1f-after`, `experiment/b1f-adaptive`) and is not part of the app or this PR.

Sizes 411 × 914, 393 × 851, 360 × 800, 360 × 640 dp (emulated with `wm size` / `wm density`), default font scale unless stated, gesture and 3-button navigation.

| File | Content |
|---|---|
| `01-…` to `06-existing-vs-adaptive-*` | **Existing layout B (fixed compact spacing, top row) against the adaptive layout (bottom row)** on the four sizes: due and new, caught up, empty workspace; 3-button (01 to 03) and gesture (04 to 06). |
| `p?-…-fonts-existing-vs-adaptive.png` | Per size, 3-button: existing against adaptive at **100 %, 130 % and 200 %** font (due and new, caught up, empty, long workspace name). |
| `p?-…-adaptive-variants.png` | Per size, adaptive, 3-button: dark, Persian RTL, Arabic RTL, general study, long workspace name, new only, loading. |
| [`MEASURED_BOUNDS.md`](MEASURED_BOUNDS.md) and `measured/` | Measured element bounds and the Add a card gap against the bottom navigation, existing against adaptive, plus the overlap check. |

Limits: one emulator image; no physical device (the maintainer's Galaxy A73 5G is the reference for the manual check), no TalkBack, no landscape cutout.
