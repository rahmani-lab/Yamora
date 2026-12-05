# Yamora — Design System

**Version:** 0.1 · **Status:** Draft specification; numerical candidates are not approved implementation tokens.

This document records the current foundation, target rules and unresolved decisions. It is not a request to modify source code. [Design Vision](DESIGN_VISION.md) defines the approved Modern Premium direction.

## 1. Architecture and governance

Separate primitive values (hex colors, sizes, durations), semantic tokens (text, success, spacing roles), component specifications (cards, buttons, sheets) and platform adapters. The platform-neutral [`tokens/tokens.json`](tokens/tokens.json) now exists (Phase A, §11). Kotlin theme mapping remains the Android adapter; iOS mapping is deferred until the platform architecture is chosen. Do not copy Material 3 implementation details blindly into the shared specification.

Proposed token namespaces: `color.brand`, `color.surface`, `color.text`, `color.border`, `color.status`, `color.rating`, `typography`, `spacing`, `radius`, `icon`, `elevation`, `motion`, `size`. Record units, modes, semantic usage, derivation and fallback rules. A generated or validated mapping should prevent silent token drift. Avoid parallel manual sources of truth where practical.

All new shared components must document state, layout, semantics, theme behavior and RTL behavior. Avoid creating a wrapper for every Material primitive; extract repeated patterns with a real consistency benefit.

## 2. Color and theme

### Current baseline (from audit; preserve options)

| Brand palette | Primary light / dark | Secondary light / dark | Primary container light / dark |
|---|---|---|---|
| INDIGO_SLATE (current default) | #3B5BDB / #748FFC | #475569 / #94A3B8 | #E7ECFF / #25346B |
| INDIGO | #3B5BDB / #748FFC | #0CA678 / #38D9A9 | #E7ECFF / #25346B |
| TEAL | #0F766E / #2DD4BF | #D97706 / #FBBF24 | #CCFBF1 / #134E4A |
| TERRACOTTA | #C2410C / #FB923C | #334155 / #94A3B8 | #FFEDD5 / #5A220B |
| INDIGO_MIST (opt-in, added in Phase A) | #3B5BDB / #748FFC | #4F6190 / #A5B4D6 | #E0E8FA / #2A3A75 |

| Surface mode | Background | Surface | Surface variant |
|---|---|---|---|
| CLEAN_LIGHT | #F8F9FC | #FFFFFF | #EFF2F7 |
| WARM_PAPER | #F7F4EC | #FFFDF8 | #EDE7D8 |
| MATERIAL_DARK | #111318 | #1B1E26 | #252A36 |
| AMOLED | #000000 | #0E1015 | #181B22 |

SYSTEM resolves to Clean Light or Material Dark. Preserve user-selected palette and surface settings. The audit reports surface-container interpolation weights 0.35/0.55/0.80 and secondary-container compositing for non-default palettes (0.16 light, 0.24 dark); document and verify these before extracting portable tokens. Current `tertiary` aliases `secondary`; do not use that alias for correctness feedback.

### Target rules

- Use semantic foreground/background pairs, not literal hex values inside screens.
- Reserve primary accent for actionable emphasis and selection; use neutral surfaces for ordinary content.
- Separate `success`, `warning`, `error` and `info` from brand palette and review grades. Define foreground, container, on-container and border roles for both light and dark modes.
- Retain distinct review grades Again, Hard, Good, Easy. Existing light/dark colors are #E03131/#FF6B6B, #E67700/#FFA94D, #2F9E44/#69DB7C, #1971C2/#4DABF7. Verify contrast of actual foreground/background pairs; do not rely on color alone.
- Validate text contrast (target WCAG AA: 4.5:1 for normal text, 3:1 for qualifying large text) and meaningful non-text controls/indicators (target 3:1 where applicable). Test disabled and selected states for usability too. Do not claim compliance before validation.
- Keep reading highlights legible and distinct from selections. Use gradients sparingly.
- Align launcher/splash assets with final brand identity, avoiding obvious startup flashes. The OS splash may not know persisted in-app theme settings; document platform limitations.

**Pending:** final default palette (Indigo Mist is an opt-in candidate; see §11), refined brand colors and any updated gradient. Status colors and card tones are defined in §11 for all 20 resolved palette/surface combinations; SYSTEM transitions still need a device check.

## 3. Typography and internationalization

The existing system uses system fonts, Material 3 size defaults with customized line heights and weights, and a reader default of 19sp scaled by a setting (0.8–1.8). Preserve these capabilities until tested replacements exist. Existing language resources: en, de, es, fr, tr, ja, ko, zh, ar, fa.

| Role | Current nominal scale (sp) | Target use |
|---|---|---|
| Display | 36 / 45 / 57 | Rare, prominent numeric or editorial content |
| Headline | 24 / 28 / 32 | Screen and major section hierarchy |
| Title | 14 / 16 / 22 | Cards, dialogs and sections |
| Body | 12 / 14 / 16 | Descriptions, explanations and learning content |
| Label | 11 / 12 / 14 | Supporting labels and controls |

These are baseline roles, not a new final type scale. Test typeface candidates using real Persian/Arabic, Latin, IPA and CJK content; keep system fallback where needed. Define shared text styles for user-authored/mixed-direction text (`TextDirection.Content` where appropriate), while allowing UI layout direction to follow locale. Use Start/End alignment, auto-mirrored directional icons and tested tree connectors. Avoid fixed text heights and truncation of essential controls. Respect system font scaling and retain reader-specific scale. Test long translated strings and mixed numbers/punctuation; never translate user-authored data automatically.

**Pending:** brand font, fallback policy, adjusted weights/line heights and final role names.

## 4. Spacing, sizing, shapes and depth

Audit: spacing is currently literal dp; shape tokens exist but several screens bypass them. Existing shape radii: extraSmall 12, small 12, medium 16, large 20, extraLarge 24; `CardShape` and `SheetShape` reportedly unused.

| Token group | Proposed candidate (not final) |
|---|---|
| Spacing | 4, 8, 12, 16, 24, 32, 48 logical units; 0 where necessary |
| Screen inset | 16 compact; 24 on wider layouts where appropriate |
| Card inset / gaps | 16 / 12, with content-specific exceptions |
| Radius | 8 small control, 12 control, 16 card, 24 sheet; pill for truly pill-shaped elements |
| Interactive targets | Android at least 48dp; iOS at least 44pt as design targets |
| Icons | 16 inline, 20 compact, 24 standard, 32 prominent; optical exceptions documented |

Use responsive constraints rather than fixed sizes for reading, flashcards and dialogs. A small visual icon can have a larger interactive target. Inspect the 40dp tree icon buttons and verify effective hit areas. Define a consistent card surface rule: ordinary content neutral/tonal, actionable card accent only when appropriate, raised surfaces reserved for hierarchy or overlays. Use subtle borders if needed for separation, not decoration. Avoid arbitrary shadows and corner radii; exceptions require a reason. Ensure safe area and keyboard handling.

## 5. Iconography

Current icons are predominantly Material Filled; directional icons use AutoMirrored variants according to the audit. Choose one coherent visual family after concept comparison, with selected/unselected differences only where helpful. Map shared concepts to platform-appropriate assets; do not assume icons are interchangeable between libraries. Standardize chevrons for expand/collapse, disclosure and navigation. Label unfamiliar icons, use accessible names for icon-only controls, and mark decorative icons appropriately. Preserve mirrored direction in RTL. Do not indicate correctness or selection by icon color alone.

## 6. Motion and haptics

Current baseline: 400ms flashcard flip, default spring/crossfade for other interactions; no haptics reported.

Proposed motion candidates: 100–150ms for small feedback, 180–250ms for simple transitions, 250–400ms for deliberate card/sheet movement. These are exploratory ranges, not approved timings. Define easing, interruption behavior and reduced-motion alternatives. Never delay learning input or navigation just to finish animation. Avoid looping decorative animations during study. Preserve flip semantics for assistive technology; provide a simple reveal alternative. Haptics should be subtle, optional, and platform-aware, with candidates for meaningful rating selection or completed actions. Never depend on vibration alone or require it for normal use.

## 7. Shared components and states

| Component family | Contract / purpose |
|---|---|
| Buttons, icon buttons | Primary, secondary, tertiary and destructive intent; enabled, disabled, pressed, loading and accessible labels |
| Cards / list rows | Consistent padding, hierarchy, tonal surface, optional actions; avoid nested ambiguous tap targets |
| Section header / labeled row / stats | Predictable hierarchy, optional actions, long strings and numeric alignment |
| Chips / badges | Filter, status or category; clear selected state; no excessive decoration |
| Learning card / rating row | Question/reveal states, Again/Hard/Good/Easy labels, accessible grade selection |
| Feedback banner / notice | Success, info, warning, error; plain-language explanation and recovery action |
| Empty / loading / offline states | Explain situation and offer a next step; no false progress; retain cached data where possible |
| Dialog / bottom sheet / menus | Focus management, dismissal, scrolling, keyboard/safe area, clear confirmation for destructive actions |
| Collapsible section / tree row | Shared disclosure, connector geometry, expansion semantics, RTL and touch target |
| Language selector / settings switch | Consistent labels, current state, long locale names and accessible interactions |
| Reader and pronunciation controls | Mixed-script rendering, readable content, loading/error states, audio accessibility |
| Progress indicators | Honest values, distinguish observed vs estimated data, text alternative and no color-only encoding |

Inventory starting points: `ui/components/` (Chips, CommonComponents, EmptyState, OffsetTapText, PronunciationControls, RatingButtons, TokenEditor); screen-local and backup patterns from the audit. Prioritize extracting disclosure/tree rows, feedback banners, labeled rows, language dropdowns, switch rows and card styles where behavior matches. Do not merge unrelated domain-specific components merely because they look alike.

## 8. Accessibility, localization and quality gates

Test screen-reader traversal, names/roles/states, focus order, larger text, keyboard navigation where relevant, reduced motion, theme contrast, RTL mirroring, long translations, small and large displays, orientation where supported, offline and error states. Use text/icons in addition to color. Verify charts and progress can be understood without visual perception. Verify persistent settings, backups and review data across upgrades. Include visual regression screenshots or Compose previews with representative locales/themes; automation complements device tests, not replaces them.

## 9. Platform boundaries

Keep shared tokens free of Android-specific types and resource IDs. Android `ColorScheme`, CompositionLocals, `R.string`, activity result launchers, system bars, splash assets, permissions and native time pickers remain adapters or platform integrations. The audit identifies these as coupling points; their presence is not itself a defect. Use iOS-native accessibility and navigation conventions when an iOS implementation is chosen. No commitment to KMP, SwiftUI or other stack is made here.

## 10. Decision log and baseline references

Approved direction and constraints: see DESIGN_VISION.md. Candidate numeric scales and design rules above were implemented as `tokens.json` in Phase A (§11); screens adopt them in Phases B–F. Current implementation references: `ui/theme/Color.kt`, `Theme.kt`, `Type.kt`, `Shape.kt`, `ui/components/`, `YamoraApp.kt`, `res/values/`, plus screen paths in the supplied read-only audit of `feat/selective-export-import`. Audit findings are reported, not independently verified. No app files have been changed.

## 11. Phase A — design foundations (implemented)

Phase A of the Modern Premium transformation adds the foundations only: tokens, the Indigo Mist palette, semantic colours, a codified type scale and five foundation components. **No live screen was redesigned** and global navigation is unchanged; screens adopt the foundations in Phases B–F. Automated checks run in CI on the pull request; behaviour on a device has **not** yet been verified.

### 11.1 Tokens

[`tokens/tokens.json`](tokens/tokens.json) is the platform-independent source, in three tiers:

| Tier | Content |
|---|---|
| `primitive` | Spacing scale (4, 8, 12, 16, 20, 24, 32, 40, 48), radii (8 / 12 / 16 / 20 / 24), icon sizes (16 / 20 / 24 / 32), sizes (48 dp touch target, 1 / 2 dp borders), motion durations and easings, interaction alphas, the type scale, palette values for all five palettes, surface-mode values, Indigo Mist tones, status and review-grade colours |
| `semantic` | For each of the **20** palette × concrete surface combinations: canvas, elevated surface, soft card, border, primary/secondary text, accent, accent container |
| `component` | Defaults of the card, button, chip, banner and progress components, built from the primitives |

Kotlin mapping: `ui/theme/tokens/` (`YamoraTokens.kt`, `YamoraColorTokens.kt`), `ui/theme/YamoraColors.kt` (the `MaterialTheme.yamora` extended colours) and `Type.kt` (the typography is built from the token scale). There is no code generation: `TokensParityTest` flattens `tokens.json` and the Kotlin tokens (including the semantic roles resolved by the real theme code for all 20 combinations) and fails on any missing, extra or different value.

### 11.2 Indigo Mist (opt-in fifth palette)

The four original palettes and their stored identifiers (`INDIGO_SLATE`, `INDIGO`, `TEAL`, `TERRACOTTA`) are unchanged; Indigo Slate remains the default. `INDIGO_MIST` is appended and is selected in the existing palette list. It is a candidate future default pending visual approval. Reference (light): Yamora Indigo `#3B5BDB`, Cloud `#F8F9FC`, Indigo Mist `#EBF0F6`, white `#FFFFFF`, Deep Ink `#0F172A`, Slate `#475569`, border `#D5DAE4`; dark accent `#748FFC`.

Indigo Mist never overrides the user's surface mode. Canvas and elevated surface are always those of the surface mode; the palette refines the soft card tier, the text and the border:

| Role | Clean Light (and System light) | Warm Paper | Material Dark (and System dark) | AMOLED |
|---|---|---|---|---|
| Canvas (page background) | `#F8F9FC` | `#F7F4EC` | `#111318` | `#000000` |
| Elevated surface | `#FFFFFF` | `#FFFDF8` | `#1B1E26` | `#0E1015` |
| Soft card | `#EBF0F6` | `#EDE7D8` | `#232B3B` | `#161C2A` |
| Border / hairline | `#D5DAE4` | `#DCDAD2` | `#33405A` | `#2A3550` |
| Primary text | `#0F172A` | `#0F172A` | `#E2E8F0` | `#E2E8F0` |
| Secondary text | `#475569` | `#475569` | `#A8B4CC` | `#A8B4CC` |
| Accent | `#3B5BDB` | `#3B5BDB` | `#748FFC` | `#748FFC` |
| Accent container | `#E0E8FA` | `#E0E8FA` | `#2A3A75` | `#2A3A75` |

- **Clean Light** expresses the full signature hierarchy. **Warm Paper** keeps its warm canvas, surface and soft tier; Mist contributes Deep Ink / Slate text, the accent and a border blended toward the paper tone. **Material Dark** and **AMOLED** keep `#111318` / `#000000` and gain cool slate-indigo soft tiers, borders and `#748FFC`, distinct from Indigo Slate. SYSTEM resolves to Clean Light or Material Dark.
- Mist's secondary (`#4F6190` light, `#A5B4D6` dark) and containers (`#E0E8FA`, `#2A3A75`) are derived by this project; only the light reference colours and the dark accent were specified.

### 11.3 Semantic colours (palette-independent)

Status and review-grade colours are the same for every palette and are always shown with an icon or text, never colour alone. Selected state uses the accent container plus an accent border and the `selected` accessibility state; disabled state uses 38 % content and 12 % container alphas (exempt from contrast targets).

| Role | Light content / container / on-container | Dark content / container / on-container |
|---|---|---|
| `success` | `#1A6E34` / `#E3F5E8` / `#0F4D24` | `#6FD58A` / `#12351F` / `#B8F0C8` |
| `warning` | `#935300` / `#FFF1D6` / `#5C3500` | `#F5B85A` / `#3D2A0B` / `#FFE0A8` |
| `error` | `#BA1A1A` / `#FFDAD6` / `#410002` | `#FF8A80` / `#5C1A17` / `#FFDAD6` |
| `info` | `#0A6296` / `#E0F0FA` / `#04405F` | `#6CC0F0` / `#0E2F44` / `#BDE4FA` |
| `neutral` | `#475569` / `#E8EBF0` / `#1E293B` | `#A9AFBD` / `#2A303C` / `#E6E8EE` |

| Grade | Light | Dark |
|---|---|---|
| `again` | `#E03131` | `#FF6B6B` |
| `hard` | `#E67700` | `#FFA94D` |
| `good` | `#2F9E44` | `#69DB7C` |
| `easy` | `#1971C2` | `#4DABF7` |

**Contrast results.** `BrandContrastTest`, `ThemeContrastTest` and `SemanticContrastTest` cover all **20** combinations: text roles ≥ 4.5:1 on canvas, surface and soft card; accent ≥ 4.5:1 on canvas and surface; button and selection labels ≥ 4.5:1; control outline ≥ 3:1; status colours ≥ 4.5:1 on all three tiers and on their containers; review-grade labels ≥ 4.5:1 on their fills; the wordmark and tagline ≥ 4.5:1 (see `docs/brand/README.md`). Two exceptions were found; both have approved corrections (below), applied in Phases B and C.

**Contrast exceptions and their approved corrections.** Phase A found two exceptions (thresholds: WCAG 2.x AA 4.5:1 for normal text; 3:1 for large text — ≥ 24 px, or ≥ 18.66 px bold — and for non-text UI components and graphics, 1.4.11). The Phase A sign-off chose to **resolve them rather than accept them**, using four approved candidate colours and *localized semantic roles*, not changes to the brand palettes. Nothing was changed in the app in Phase A. **Update:** the two `accentText` corrections are implemented in Phase B1 (`YamoraColors.accentText`, `tokens.json`, asserted by `TokensParityTest` and `HomeContrastTest`); the `srs.hard` / `srs.good` corrections ship in Phase C (Review rating buttons).

| Exception | Today (exact) | Approved candidate | Role it lands in |
|---|---|---|---|
| Teal small text on the Warm Paper soft card `#EDE7D8` | `#0F766E` = 4.437:1 (fails 4.5) | `#0F746C` | `accentText` — Teal × Warm Paper only; equals the accent everywhere else |
| Terracotta small text on the Warm Paper soft card | `#C2410C` = 4.198:1 (fails 4.5) | `#BA3E0C` | `accentText` — Terracotta × Warm Paper only |
| Light `hard` rating fill | `#E67700` = 2.43–2.9986:1 against the light surfaces (fails 3:1) | `#CD6A00` | `srs.hard` (light variant only) |
| Light `good` rating fill | `#2F9E44` = 2.79–3.45:1 (fails 3:1 on Warm Paper soft cards) | `#2D9641` | `srs.good` (light variant only) |

**Recalculated ratios for the candidates** (WCAG relative luminance; interaction states use Material's state layers — hover 8 %, focus 10 %, pressed 10 % of the content colour over the container):

| Candidate | Check | Result | Requirement | Verdict |
|---|---|---|---|---|
| Teal `#0F746C` text | on Warm Paper soft card / canvas / surface | 4.558 / 5.115 / 5.531 | 4.5 | Passes |
| Teal text | on the other surfaces (Clean Light canvas, surface, soft ×2) | 5.341 / 5.622 / 5.010 / 4.907 | 4.5 | Passes |
| Terracotta `#BA3E0C` text | on Warm Paper soft card / canvas / surface | **4.5008** / 5.052 / 5.462 | 4.5 | Passes, with almost no margin on the soft card |
| Terracotta text | on the other surfaces | 5.274 / 5.552 / 4.948 / 4.846 | 4.5 | Passes |
| Teal / Terracotta as a filled button | label on fill (white) · fill vs adjacent surface | 5.62 / 5.55 · ≥ 4.56 / ≥ 4.50 | 4.5 · 3 | Passes (unchanged role: only the small-text role is adjusted) |
| Hard `#CD6A00` | label `#0B0F1A` on fill | 5.155 | 4.5 | Passes |
| Hard | fill vs the 7 light surfaces | 3.009 (Warm Paper soft) to 3.712 (white); on the page 3.38–3.53 | 3 | **Passes on all seven** (was 2.43–2.9986) |
| Good `#2D9641` | label `#0B0F1A` on fill | 5.057 | 4.5 | Passes |
| Good | fill vs the 7 light surfaces | 3.067 (Warm Paper soft) to 3.783 (white); on the page 3.44–3.59 | 3 | **Passes on all seven** (was 2.79–3.45) |
| Hard / Good | state layers (hover · focus · pressed) | label 4.51 · 4.37 · 4.37 / 4.43 · 4.27 · 4.27; fill vs surface ≥ 3.44 / ≥ 3.50 | 4.5 label (transient) · 3 fill | Fill passes in all states; label dips slightly below 4.5 while pressed |
| Hard / Good | hue / meaning | 31° and 131°, identical to today's colours | semantic identity | Preserved (darker, same hue; labels unchanged) |

Findings and decisions to carry into implementation:
1. **All four candidates meet their applicable requirement at rest**, so none needed refining and no extra border treatment is required. Terracotta text on the Warm Paper soft card is 4.5008:1, so any rounding in the final implementation must keep it ≥ 4.5; use exactly `#BA3E0C` or darker. The hard fill on the Warm Paper soft card is also thin (3.009:1); rating buttons normally sit on the page (3.38+), but if one is ever placed on that card, add a 1 dp `outline` border.
2. **State layers.** Pressed / hover / focus overlays lower the contrast of text and labels by roughly 0.4–0.6 for *every* accent colour, including the approved Indigo (4.95 at rest → 4.32 pressed on the Mist soft card). The 4.5:1 target is applied to the resting state; the transient pressed values above (≥ 3.9 for text, ≥ 4.27 for labels) are recorded, not hidden. Holding pressed states to 4.5:1 would need visibly darker colours (Teal `#0E6B63`, Terracotta `#A9380B`) and is **not** proposed. When the Review rating buttons are rebuilt (Phase C), their pressed state can use a custom state layer (a darkening overlay for ink labels, a lightening one for white labels) that keeps the label ≥ 4.5:1; today's `again` / `easy` buttons are 4.01 / 4.20 when pressed, so this also improves existing behaviour.
3. **Scope.** Corrections are localized semantic roles (`accentText`, light `srs.hard` / `srs.good`) in `YamoraColors` and `tokens.json`, with `TokensParityTest`, `ThemeContrastTest` and `SemanticContrastTest` extended to assert them (accent text ≥ 4.5 on all tiers; rating fills ≥ 3 against every light surface; labels ≥ 4.5). Scheduling algorithms and rating meanings are not touched. Dark variants and the other grades (`again`, `easy`) are unchanged.

### 11.4 Typography policy and Inter evaluation

The scale in `tokens.json` codifies what the app already ships (Material 3 sizes with generous, unclipped line heights, no negative tracking) so nothing changes on live screens; refinements are decided per screen in Phases B–F. **System fonts only: no `.ttf` / `.otf` files are bundled in Phase A**, so Persian, Arabic, Chinese, Japanese, Korean and Latin content renders with native fallback.

Evaluation of Inter for Latin UI chrome only (for a future decision; not implemented):

| Topic | Finding |
|---|---|
| Licence | SIL Open Font License 1.1: bundling and embedding in an app is permitted; the copyright and licence text must accompany the font, the font may not be sold on its own, and no Reserved Font Name is declared (see `docs/brand/README.md` §5). The brand wordmark is already outlined paths, so it does not need the font at runtime |
| Scope | Latin titles and labels only. Inter has no Arabic-script glyphs, so Persian and Arabic would fall back to the system font; CJK likewise. Reader text and user-authored content must stay on system fonts |
| Mixed scripts | A bundled Latin font next to a system fallback can differ in x-height and baseline. The type tokens already use generous line heights with unclipped leading; mixed Persian/Latin and CJK/Latin lines would need side-by-side checks |
| Size | The full variable font is roughly a megabyte; a Latin-only subset of two or three static weights is much smaller. Sizes are unverified estimates — measure before deciding |
| Delivery | Bundling is compatible with offline-first and no telemetry. Android downloadable fonts (Google Play services) are rejected: they add a network dependency |
| API level | Variable-font axes are available from API 26 (the project's `minSdk`) |
| Recommendation | Keep system fonts for now. If wanted, run a time-boxed spike on Home and About (Phase B) comparing system vs Inter in `en`, `fa`, `ar`, `ja`, and decide with approval |

### 11.5 Foundation components

`ui/components/`: `YamoraCard` (soft / elevated tone, hairline border, optional click and selected state), `YamoraPrimaryButton` and `YamoraSecondaryButton` (48 dp minimum height, 12 dp corners, loading state), `YamoraSectionHeader` (heading semantics, optional action), `YamoraStatusChip` and `YamoraFeedbackBanner` (semantic tokens, icon + text, localized spoken status, live region for banners) and `YamoraProgressIndicator` (determinate or indeterminate, optional text labels). They are stateless, use start/end layout so they mirror in RTL, and have Compose `@Preview`s for the four Indigo Mist surfaces, Indigo Slate, RTL and all five palettes. Screen-specific components (navigation bar, search, settings rows, dialogs) are built in Phases B–F with the screens that use them. The existing `Pill`, `StatTile`, `RatingButtons` and others are untouched.

### 11.6 Review package and open decisions

Conceptual mockups (drawn from the tokens, **not** Compose renders or app screenshots): [`previews/`](previews/) — the five palettes, Indigo Mist across the four surface modes, typography and spacing, and the components. The earlier conceptual Home and About screens are **superseded**; the Phase B direction for them is in [`UI_UX_ROADMAP.md`](UI_UX_ROADMAP.md) §5.1. The foundations were approved in the Phase A review (Indigo Slate stays the default for now; system fonts for this phase). Phase A sign-off (recorded in §11.7) approved the foundations, Indigo Mist including its derived colours, and the contrast corrections as candidates; on-device validation is still required.

### 11.7 Phase A sign-off (design decisions)

- **Indigo Mist approved**, including the derived colours: primary `#3B5BDB`, secondary `#4F6190`, primary container `#E0E8FA`, soft surface `#EBF0F6`, canvas `#F8F9FC`, surface `#FFFFFF`, border `#D5DAE4`, primary text `#0F172A`, secondary text `#475569`, dark primary `#748FFC`; and its adaptations for Clean Light, Warm Paper, Material Dark and AMOLED (§11.2), **subject to on-device visual validation**. Indigo Mist stays opt-in; **Indigo Slate remains the default** for now, and the four original palettes are preserved.
- **Contrast corrections approved as candidates** and recalculated in §11.3; they are implemented with the components that use them (Phase B) and with the Review rating buttons (Phase C), tracked in `UI_UX_ROADMAP.md`.
- **Daily progress** *(superseded for Home by the Phase B1 review: Home has no progress section; see `HOME_SCREEN_PROPOSAL.md`)*: no configurable daily goal is introduced by the UI redesign; the Home progress is labelled "Today's progress" and uses the existing calculation (see `UI_UX_ROADMAP.md` §5.1). A configurable goal would be a separately approved learning feature.
- PR #3 stays limited to Phase A; Phase B starts only with explicit approval.
