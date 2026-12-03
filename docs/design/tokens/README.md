# Yamora design tokens

`tokens.json` is the platform-independent source of the design foundations (Phase A). It has three tiers,
plus a `meta` block with units and notes:

| Tier | Contents |
|---|---|
| `primitive` | Raw values: spacing, radius, icon size and component sizes, motion durations/easings, interaction alphas, the type scale, palette colours (five palettes), surface-mode colours, Indigo Mist tones, status and review-grade colours |
| `semantic` | The resolved roles (canvas, surface, surfaceSoft, border, textPrimary, textSecondary, accent, …) for every palette × concrete surface mode — 5 × 4 = 20 combinations |
| `component` | Defaults of the foundation components (card, button, chip, banner, progress) |

`meta.approvedCandidates` lists the approved contrast-correction colours that are not yet active tokens (not compared by the parity test until they are implemented).

Units: dp for spacing/radius/size, sp for type, milliseconds for durations, colours as `#RRGGBB`.

## Android mapping (no code generation)

| Tokens | Kotlin |
|---|---|
| `primitive.spacing/radius/iconSize/size/motion/alpha/typography`, `component` | `ui/theme/tokens/YamoraTokens.kt` |
| status colours, Indigo Mist tones | `ui/theme/tokens/YamoraColorTokens.kt` |
| palettes, surface modes | `ui/theme/Color.kt` |
| `semantic.*` roles | `ui/theme/YamoraColors.kt` (`MaterialTheme.yamora`), resolved from the Material colour scheme |
| `primitive.typography` | `ui/theme/Type.kt` |

`app/src/test/.../ui/theme/TokensParityTest.kt` flattens this file and the Kotlin tokens and fails on any
missing, extra or differing value, so the two cannot drift. When you change a token, change both and run
the unit tests (CI runs them on every pull request). iOS mapping is deferred until a platform decision.

See [`../DESIGN_SYSTEM.md`](../DESIGN_SYSTEM.md) §11 for the rationale, the Indigo Mist mapping and the
contrast results.
