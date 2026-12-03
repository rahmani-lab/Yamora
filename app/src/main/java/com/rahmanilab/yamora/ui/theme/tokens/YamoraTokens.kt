package com.rahmanilab.yamora.ui.theme.tokens

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Kotlin mapping of docs/design/tokens/tokens.json (the platform-independent source). Values are
 * written out here, not generated; `TokensParityTest` fails when the two drift apart. Each object's
 * `all` map is what the test enumerates, so adding a token here without adding it to the JSON (or
 * the other way round) is caught.
 */

/** Spacing scale in dp: 4, 8, 12, 16, 20, 24, 32, 40, 48. Exceptions need a stated reason. */
object YamoraSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp
    val huge = 40.dp
    val giant = 48.dp

    val all: Map<String, Dp> = mapOf(
        "xs" to xs, "sm" to sm, "md" to md, "lg" to lg, "xl" to xl,
        "xxl" to xxl, "xxxl" to xxxl, "huge" to huge, "giant" to giant
    )
}

/** Corner radii in dp. They match `YamoraShapes` (12 / 16 / 20 / 24) plus an 8 dp chip radius. */
object YamoraRadius {
    val small = 8.dp
    val control = 12.dp
    val card = 16.dp
    val panel = 20.dp
    val sheet = 24.dp

    val all: Map<String, Dp> = mapOf("small" to small, "control" to control, "card" to card, "panel" to panel, "sheet" to sheet)
}

object YamoraIconSize {
    val inline = 16.dp
    val compact = 20.dp
    val standard = 24.dp
    val prominent = 32.dp

    val all: Map<String, Dp> = mapOf("inline" to inline, "compact" to compact, "standard" to standard, "prominent" to prominent)
}

/** Component dimensions and the minimum touch target (48 dp). */
object YamoraSize {
    val minTouchTarget = 48.dp
    val buttonHeight = 48.dp
    val chipHeight = 32.dp
    val progressHeight = 6.dp
    val borderHairline = 1.dp
    val borderEmphasis = 2.dp

    val all: Map<String, Dp> = mapOf(
        "minTouchTarget" to minTouchTarget, "buttonHeight" to buttonHeight, "chipHeight" to chipHeight,
        "progressHeight" to progressHeight, "borderHairline" to borderHairline, "borderEmphasis" to borderEmphasis
    )
}

object YamoraMotion {
    const val FAST_MS = 120
    const val STANDARD_MS = 220
    const val DELIBERATE_MS = 320
    const val FLIP_MS = 400

    // Created on demand (not at class init) so the numeric tokens above stay cheap to read in unit tests.
    val standardEasing: CubicBezierEasing get() = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val emphasizedEasing: CubicBezierEasing get() = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    val durations: Map<String, Int> = mapOf("fast" to FAST_MS, "standard" to STANDARD_MS, "deliberate" to DELIBERATE_MS, "flip" to FLIP_MS)
    /** Cubic-bezier control points "x1,y1,x2,y2". */
    val easings: Map<String, String> = mapOf("standard" to "0.2,0,0,1", "emphasized" to "0.05,0.7,0.1,1")
}

/** Interaction-state alphas (Material convention for disabled content and containers). */
object YamoraAlpha {
    const val DISABLED_CONTENT = 0.38f
    const val DISABLED_CONTAINER = 0.12f
    const val DIVIDER = 0.6f

    val all: Map<String, Float> = mapOf("disabledContent" to DISABLED_CONTENT, "disabledContainer" to DISABLED_CONTAINER, "divider" to DIVIDER)
}

/** One text role: sizes in sp, weight as a number (400 / 500 / 600 / 700), letter spacing in sp. */
data class YamoraTextRole(val size: Int, val lineHeight: Int, val weight: Int, val letterSpacing: Int = 0)

/**
 * The type scale. Phase A codifies the scale the app already ships (Material 3 sizes with Yamora's
 * generous, unclipped line heights, no negative tracking so joined Arabic-script letters stay intact);
 * it uses system fonts so Persian, Arabic, CJK and Latin all render with native fallback.
 */
object YamoraTypeScale {
    val displayLarge = YamoraTextRole(57, 68, 700)
    val displayMedium = YamoraTextRole(45, 56, 700)
    val displaySmall = YamoraTextRole(36, 46, 700)
    val headlineLarge = YamoraTextRole(32, 44, 700)
    val headlineMedium = YamoraTextRole(28, 40, 700)
    val headlineSmall = YamoraTextRole(24, 36, 600)
    val titleLarge = YamoraTextRole(22, 32, 600)
    val titleMedium = YamoraTextRole(16, 26, 600)
    val titleSmall = YamoraTextRole(14, 22, 600)
    val bodyLarge = YamoraTextRole(16, 26, 400)
    val bodyMedium = YamoraTextRole(14, 22, 400)
    val bodySmall = YamoraTextRole(12, 18, 400)
    val labelLarge = YamoraTextRole(14, 22, 600)
    val labelMedium = YamoraTextRole(12, 18, 500)
    val labelSmall = YamoraTextRole(11, 16, 500)

    val all: Map<String, YamoraTextRole> = mapOf(
        "displayLarge" to displayLarge, "displayMedium" to displayMedium, "displaySmall" to displaySmall,
        "headlineLarge" to headlineLarge, "headlineMedium" to headlineMedium, "headlineSmall" to headlineSmall,
        "titleLarge" to titleLarge, "titleMedium" to titleMedium, "titleSmall" to titleSmall,
        "bodyLarge" to bodyLarge, "bodyMedium" to bodyMedium, "bodySmall" to bodySmall,
        "labelLarge" to labelLarge, "labelMedium" to labelMedium, "labelSmall" to labelSmall
    )
}

/** Component-level tokens: defaults of the foundation components, built from the primitives above. */
object YamoraComponent {
    object Card {
        val padding = YamoraSpacing.lg
        val radius = YamoraRadius.card
        val borderWidth = YamoraSize.borderHairline
        val borderWidthSelected = YamoraSize.borderEmphasis
    }

    object Button {
        val minHeight = YamoraSize.buttonHeight
        val radius = YamoraRadius.control
        val horizontalPadding = YamoraSpacing.xl
        val verticalPadding = YamoraSpacing.md
        val iconSize = YamoraIconSize.compact
        val iconGap = YamoraSpacing.sm
        val borderWidth = YamoraSize.borderHairline
    }

    object Chip {
        val minHeight = YamoraSize.chipHeight
        val radius = YamoraRadius.small
        val horizontalPadding = YamoraSpacing.md
        val verticalPadding = YamoraSpacing.xs
        val iconSize = YamoraIconSize.inline
        val iconGap = YamoraSpacing.xs
    }

    object Banner {
        val radius = YamoraRadius.control
        val padding = YamoraSpacing.lg
        val iconSize = YamoraIconSize.standard
        val gap = YamoraSpacing.md
        val borderWidth = YamoraSize.borderHairline
    }

    object Progress {
        val height = YamoraSize.progressHeight
        val labelGap = YamoraSpacing.sm
    }

    val all: Map<String, Dp> = mapOf(
        "card.padding" to Card.padding, "card.radius" to Card.radius, "card.borderWidth" to Card.borderWidth,
        "card.borderWidthSelected" to Card.borderWidthSelected,
        "button.minHeight" to Button.minHeight, "button.radius" to Button.radius,
        "button.horizontalPadding" to Button.horizontalPadding, "button.verticalPadding" to Button.verticalPadding,
        "button.iconSize" to Button.iconSize, "button.iconGap" to Button.iconGap, "button.borderWidth" to Button.borderWidth,
        "chip.minHeight" to Chip.minHeight, "chip.radius" to Chip.radius, "chip.horizontalPadding" to Chip.horizontalPadding,
        "chip.verticalPadding" to Chip.verticalPadding, "chip.iconSize" to Chip.iconSize, "chip.iconGap" to Chip.iconGap,
        "banner.radius" to Banner.radius, "banner.padding" to Banner.padding, "banner.iconSize" to Banner.iconSize,
        "banner.gap" to Banner.gap, "banner.borderWidth" to Banner.borderWidth,
        "progress.height" to Progress.height, "progress.labelGap" to Progress.labelGap
    )
}
