# B2.4e: the final performance verification on the phone (Baseline Profile)

**One automated run** of the release-like benchmark build on the Galaxy A73 5G, in three compilation states, then a
short manual check of the Decks screens in Yamora Debug. It replaces `yamora-b2.4e-performance-verification.zip`, which
need not be run.

| | |
|---|---|
| **Build** | `aacd6bacbd7ad3f42c5ab96b5d37a2d64fdfb7d7` (PR #73, branch `docs/b2.4e-plan`) |
| **Yamora Debug, installed now** | `1a0e4d195fd3743d72b9d9dc6ff5594f1a6348dc` (your B2.4e acceptance build) |
| **Time** | about 75 minutes, unattended: about 5 to build, then 27 benchmark runs with a minute's rest before each |

**The three compilation states** (each benchmark alone in a fresh process, 3 times each):

| State | What it is | Who gets it |
|---|---|---|
| `uncompiled` | the freshly installed APK, before Android has compiled anything | a sideloaded install's first launches, until Android's background optimization |
| `baseline-profile` | Yamora's Baseline Profile, installed by ProfileInstaller and compiled | an install from Google Play, and a sideloaded install after the background optimization: **the state Yamora ships for** |
| `full-aot` | everything compiled ahead of time | **reference only**: no user gets this state |

> **Your data is safe throughout**
> * **Yamora Debug** (`com.rahmanilab.yamora.debug`) gets only an in-place update (`adb install -r`), and only after
>   the script has checked that the new APK is signed with the installed app's key. It is never uninstalled, cleared or
>   downgraded. The script checks its install times before and after.
> * The benchmark app is a **different app**, `com.rahmanilab.yamora.benchmark` ("Yamora Benchmark"), with its own
>   data. It is installed beside Yamora Debug and removed at the end.
> * The only packages the script ever clears or uninstalls are `com.rahmanilab.yamora.benchmark` and
>   `com.rahmanilab.yamora.benchmark.test`: every such command goes through one function that refuses any other name.
> * It never runs a Gradle device task and never touches your own Yamora (`com.rahmanilab.yamora`).
> * **The phone's settings are restored** even after an error or Ctrl+C: it records the three animation scales and
>   "stay awake", sets them for the runs, and puts your values back in a `finally` block.

---

## 1. Before you start

* The same computer and Windows account as before (the debug signing key is that account's), with JDK 17 and the
  Android SDK.
* The phone: charged above 50 %, **plugged in**, battery saver off, not warm, other apps closed, USB debugging on, and
  **unlocked** when you start. The script turns "stay awake while charging" on, so the screen stays on and unlocked
  throughout. (A screen locked with a PIN cannot be dismissed by the benchmarks: that run would fail, as in run 3.)
* In **Yamora Debug**, write down the Decks overview line of the active workspace ("… decks (… top-level) · … cards").
  Settings → Data → **Back up everything** → `before-perf.json`, to keep until the end.

## 2. Run it

In Windows PowerShell 5.1, unzip the package and run the script (*adjust* the clone path: your existing Yamora clone,
whose `origin` is `https://github.com/rahmani-lab/Yamora.git`, with no uncommitted changes):

```powershell
Expand-Archive -Path "$env:USERPROFILE\Downloads\yamora-b2.4e-bp-verification.zip" -DestinationPath "$env:USERPROFILE\Downloads\yamora-b2.4e-bp-verification" -Force
```
```powershell
Set-Location "$env:USERPROFILE\Downloads\yamora-b2.4e-bp-verification"
```
```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.13.11-hotspot"
```
*adjust*: your JDK 17 folder.

```powershell
powershell -ExecutionPolicy Bypass -File .\Run-YamoraPerformanceVerification.ps1 -RepoPath "$env:USERPROFILE\Downloads\yamora-b2.4b-acceptance\work\yamora"
```

Optional parameters: `-AndroidHome` (default `%LOCALAPPDATA%\Android\Sdk`), `-WorkDir`, `-CooldownSeconds` (default
60), `-Runs` (default 3), `-SkipDebugUpdate`.

**What it does, in order** (every step is logged to `work\runner.log`):
1. Reads, without changing anything: one phone attached; Yamora Debug's install times; the four settings.
2. In your clone: checks the remote and that nothing is uncommitted, fetches, checks out the commit above (detached)
   and **builds** the debug app, the benchmark app and its test package (assemble only). Checks the APKs: names, the
   benchmark build not debuggable, its Baseline Profile packaged, the debug APK signed with the installed app's key.
3. Updates Yamora Debug **in place**; checks its `firstInstallTime` is unchanged.
4. Turns animations off (so the navigation's 700 ms fade is not timed as loading) and "stay awake" on; installs the
   benchmark app and its test package; runs each benchmark alone in a fresh process, 3 times, in each state.
5. **Always:** removes the two benchmark packages and restores your four settings.
6. Checks Yamora Debug was not reinstalled, writes `work\summary.md` (medians per state) and zips the evidence.

**It stops** (and still restores the phone) if anything is unexpected: more or fewer than one phone, a different
remote, uncommitted changes, a failed build, an APK with the wrong name, a debuggable benchmark build, a different
signing key, or an install message that mentions `com.rahmanilab.yamora.debug`. Then send `work\runner.log`.

Do not use the phone while it runs. The console shows one line per run, for example:
`uncompiled-list-1   OK (1 test)   (app [status=verify]; ... temperature: 290)`. A run beyond twice the target shows
`FAILURES!!!`; the script carries on, and every run is kept.

## 3. Spot checks in Yamora Debug (about 10 minutes)

The rendering optimizations (`7a01990`) and the off-main-thread deck query must change nothing you can see or do. Use
data with sub-decks: restore `b24b-accept.json` (**Replace**, recovery backup on; it is in the phone's Download folder
from the B2.4e checklist; if not, `adb push <path>\b24b-accept.json /sdcard/Download/`). Use workspace **Decks A**, and
restore `before-perf.json` again at the end.

1. [ ] **Decks list:** opens with the same rows, counts and overview as before; expand and collapse work.
2. [ ] **Study:** the labelled "▶ Study" pill on top-level rows and the round ▶ on sub-deck rows look as before (shape,
   colour; Light and Dark). Tapping one starts its session. Back.
3. [ ] **Row menu ⋮:** opens with its usual animation and the same items. Tap outside: it closes. Open it again: fine.
4. [ ] **Top bar ⋮:** Expand all / Collapse all as before.
5. [ ] **Name and markers:** Go for it! B1 shows its cards glyph **4** and folder glyph **2** after the name, on the same
   line. At **130 %** font scale, a long name still wraps, and the markers wrap below it rather than cutting it.
6. [ ] **Persian RTL:** the markers are mirrored, after the name on the left side.
7. [ ] **Breadcrumb:** open Level 1 → … → Level 7. The breadcrumb opens at its **end** (Level 7 visible), in English and
   in Persian. **…** opens the hidden levels' menu and closes again.
8. [ ] **A change shows at once:** add a card to a deck (or study one), go back to Decks: its counts are updated.
9. [ ] *TalkBack (optional):* Study still reads "Study Go for it! B1 and its 2 sub-decks".
10. [ ] Restore `before-perf.json` (**Replace**). The Decks overview line is the one from §1.

## Evidence

Send **`yamora-b2.4e-bp-evidence.zip`** (written next to the `work` folder), and the ticks of §3. It holds the runner's
log, every run's output, `perf-metrics.txt`, `summary.md`, the install times before and after, the certificates, the
settings before and after, and the package lists. You need not compute anything. The CI figures to compare with are in
`EXPECTED_CI_FIGURES.md`.
