# Phase B1 Home: screenshots

All images are **real renders from an Android 16 (API 36) x86_64 emulator** (Google APIs image), produced by throwaway CI
workflows that are **not part of the app or this pull request**. They are not the conceptual HTML mockups in
`docs/design/previews/home/` (design sketches from before implementation).

Screen profiles are emulated by changing the emulator's display size and density (`wm size` / `wm density`) at the
default font and display scale: **411 × 914 dp** (1080 × 2400 @ 420), **393 × 851 dp** (1080 × 2340 @ 440),
**360 × 800 dp** (1080 × 2400 @ 480) and **360 × 640 dp** (1080 × 1920 @ 480, a small phone).

| File | What it is |
|---|---|
| `00-main-vs-first-version-real-app.png` | Earlier comparison: Home on `main` (before the redesign) and the first version of the redesign, 411 × 914 dp. |
| `01-…`, `02-…`, `03-…` | **Whole-app screenshots with the real bottom navigation**: the first version of the redesign (top row) against the refined layout (bottom row) on the four screen profiles, for due and new (18 / 6), caught up, and an empty workspace. The real cards were written into the app's own database. |
| `08-…` | The refined "due and new" real-app screenshot at full size (411 × 914 dp). |
| `04-…` | The real `HomeScreenContent` composable (controlled state values, no bottom bar) in every state: due and new, due only, new only, caught up, empty, general study, general study empty, loading. |
| `05-…` | Indigo Mist on Clean Light, Warm Paper, Material Dark and AMOLED; caught up on Material Dark; Teal and Terracotta on Warm Paper; Indigo. |
| `06-…` | Persian and Arabic RTL (due and new, caught up, empty, loading), and long workspace names at 100 %, 130 % and 200 % font scale (English and Persian). |
| `07-…` | Font scale 150 % and 200 % (due and new, caught up, Persian, empty). The screens scroll; frames are cut at the screen edge. |

Limits: one emulator image; physical devices, tablets and TalkBack are not covered (maintainer validation). Counts and workspace
names in the controlled renders are illustrative.
