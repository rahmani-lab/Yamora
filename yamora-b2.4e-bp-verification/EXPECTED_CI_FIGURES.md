# The CI figures to compare with (emulators, not the phone)

The same benchmarks as the phone's run, on CI's emulators: each benchmark alone in a fresh process, 3 times per
compilation state, medians. Target 300 ms; a run fails beyond 600 ms. CI machines differ from run to run by up to about
30 % (on API 36, more), so compare the **states with each other** rather than one run with another.

## Commit `3b3d7fc` (the Baseline Profile; run 52025876800)

| First run, collapsed | API 26 uncompiled | API 26 **baseline-profile** | API 26 full-aot (ref.) | API 36 uncompiled | API 36 **baseline-profile** | API 36 full-aot (ref.) |
|---|---|---|---|---|---|---|
| list alone (screen ready) | 277.5 ms | **145.6 ms** | 121.9 ms | 271.4 ms | **265.0 ms** | 237.9 ms |
| focused view alone (screen ready) | 224.0 ms | **102.3 ms** | 105.7 ms | 257.0 ms | **239.7 ms** | 281.8 ms |
| in-app Home → list, first opening | 414.4 ms | **194.4 ms** | 201.3 ms | 482.6 ms | **562.3 ms** | 582.8 ms |
| in-app list → focused view, first opening | 292.9 ms | **228.8 ms** | 232.2 ms | 479.8 ms | **475.7 ms** | 477.1 ms |
| in-app, 5 later openings (median) | 172.8 / 149.7 ms | 156.3 / 126.7 ms | 151.6 / 125.3 ms | 247.1 / 240.4 ms | 274.2 / 227.6 ms | 269.6 / 230.0 ms |

## Commit `6afca6e` (the final code; run 52034448564)

| First run, collapsed | API 26 uncompiled | API 26 **baseline-profile** | API 26 full-aot (ref.) | API 36 uncompiled | API 36 **baseline-profile** | API 36 full-aot (ref.) |
|---|---|---|---|---|---|---|
| list alone (screen ready) | 397.9 ms | **171.0 ms** | 177.6 ms | 282.5 ms | **293.5 ms** | 299.7 ms |
| focused view alone (screen ready) | 342.3 ms | **137.3 ms** | 139.2 ms | 312.3 ms | **253.7 ms** | 282.3 ms |
| in-app Home → list, first opening | 567.8 ms | **267.2 ms** | 265.5 ms | 630.8 ms | **642.0 ms** | 580.5 ms |
| in-app list → focused view, first opening | 350.5 ms | **238.0 ms** | 272.5 ms | 482.2 ms | **513.6 ms** | 556.5 ms |

## Before this work (`066ea53`, two states only; run 52011762795)

| First run, collapsed | API 26 uncompiled (`verify`) | API 26 full-aot (`speed`) | API 36 uncompiled | API 36 full-aot |
|---|---|---|---|---|
| list alone | 463.2 ms | 205.9 ms | 160.2 ms | 168.6 ms |
| focused view alone | 416.9 ms | 159.6 ms | 188.4 ms | 180.2 ms |
| in-app Home → list, first opening | 775.3 ms | 330.4 ms | 395.0 ms | 402.1 ms |
| in-app list → focused view, first opening | 459.6 ms | 319.5 ms | 329.0 ms | 311.0 ms |

**What to expect on the phone** (Android 14, like API 36 a modern ART, but with a GPU):
* **baseline-profile** is the decisive column: the state an install from Google Play has from the start, and a
  sideloaded install after Android's background optimization.
* On API 36's emulator the compilation state barely matters, because its first frames are drawn in software
  (RenderThread 93–237 ms of CPU per first frame, against 8–21 ms on API 26). The phone draws on its GPU, so its
  in-app first openings show what the app itself costs.
* Each in-app run also logs its first openings' threads (`… first opening, threads: main thread … ms CPU, … ms waiting
  for a CPU; RenderThread …`), so the phone's figures can be attributed.
