# Known issue: system-bar insets may be applied twice in the app shell

**Status:** documented, **not fixed globally**. Found during Phase B1 (Home). Home corrects it locally; the navigation
shell and the other screens are untouched in that pull request. This note is for a separate, later change.

## What was observed

On an API 36 emulator, the real Home (refined layout of PR #31, before the local fix) was measured with its real window insets
and accessibility bounds (raw dumps: `docs/design/previews/home-layouts/measured/`):

- 360 × 800 dp, 3-button navigation: status bar 42.7 dp; Home's first element (the workspace chip) starts at 89.3 dp, which is
  42.7 + 42.7 + 4. The content began one status-bar height lower than needed.
- 360 × 640 dp, gesture navigation: the navigation bar's items start at 536 dp but Home's scroll area ends at 512 dp, 24 dp
  (the gesture inset) above it.

## Cause (from the code)

`ui/YamoraApp.kt`: the outer `Scaffold(bottomBar = …)` hands its `padding` (status bar at the top, the `NavigationBar` and the system
navigation inset at the bottom) to the `NavHost` with `Modifier.padding(padding)` but does not call
`consumeWindowInsets(padding)`. A screen that has its own `Scaffold` (default `contentWindowInsets` = system bars) or a
`TopAppBar` (which adds the status-bar inset to itself) therefore applies those insets a second time.

## Consequence

A screen loses about a status-bar height at the top and a navigation inset at the bottom of its usable area (roughly 58 to 97 dp
on the measured profiles). Screens with a top app bar may show an extra gap above it.

## What Phase B1 did

Home only: `Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0))` plus a horizontal display-cutout inset on its content. No change to
`YamoraApp`, the `NavHost`, navigation destinations or any other screen.

## Suggested separate change (not done, not examined for every screen)

Add `.consumeWindowInsets(padding)` after `Modifier.padding(padding)` on the `NavHost`, then review every screen that has its own
`Scaffold` or `TopAppBar` (Decks, Browse, Statistics, Settings, Review, Reading, Workspaces, editors, Smart Practice, Writing,
backup screens): their layouts would move up by the duplicated inset, which is the intended result but a visible change that
needs its own screenshots and review. I have **not** checked those screens; this is the likely, not the verified, scope.
