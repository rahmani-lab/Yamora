# Phase B1 Home: screenshots

These are **real renders from an Android emulator** (Pixel 6 profile, API 36, x86_64, 1080 × 2400, system image
"Google APIs"), produced by a throwaway CI workflow that is **not part of the app or this pull request**. They are not the
conceptual HTML mockups in `docs/design/previews/home/` (those are design sketches from before implementation).

| File | What it is |
|---|---|
| `01-before-after-real-app.png` | **Real app screenshots**, whole `MainActivity` with the real bottom navigation. Top row: Home on `main` (before). Bottom row: Home in this PR (after). Same emulator, same build flow, same real cards written into the app's own database: empty workspace, new only (0 due / 6 new), due and new (18 / 6), due only (18 / 0), caught up. |
| `05-real-app-due-and-new-full-size.png` | The "due and new" real-app screenshot at full size. |
| `02-states-real-composable.png` | The real `HomeScreenContent` composable rendered in the real activity with **controlled state values** (so no database): due and new, due only, new only, caught up, empty workspace, general study, general study empty, loading. No bottom navigation (that part of the app is unchanged). |
| `03-surfaces-palettes-real-composable.png` | The same composable on Indigo Mist: Clean Light, Warm Paper, Material Dark, AMOLED; caught up on Material Dark; Teal and Terracotta on Warm Paper (the `accentText` cases); Indigo on Clean Light. |
| `04-rtl-and-font-scale-real-composable.png` | Persian (due and new, caught up, loading), Arabic (empty workspace), and 200 % font scale (due and new, caught up, Persian, empty). The 200 % frames are cut off by the screen edge because the screen scrolls. |

Limits: one emulator, one screen size, one device language per frame as stated. Counts and workspace names in the
controlled renders are illustrative values; the real-app row uses the cards described above. Not covered here: TalkBack,
other phones and tablets, physical devices. Those stay with the maintainer's manual validation.
