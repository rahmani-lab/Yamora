package com.rahmanilab.yamora.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.rahmanilab.yamora.ui.theme.tokens.YamoraTextRole
import com.rahmanilab.yamora.ui.theme.tokens.YamoraTypeScale

/**
 * The type scale. The system font is used on purpose (it covers Latin, Persian/Arabic and CJK, so
 * nothing is bundled). Line heights are generous (≈1.45–1.6×) and the line-height style keeps
 * the extra leading *unclipped*, so tall scripts — Arabic/Persian diacritics, Japanese, Chinese,
 * Korean — are never cut off. Hierarchy comes from weight and size, with no negative tracking
 * (it breaks joined Arabic-script letters).
 */
private val Default = Typography()

private val NoTrim = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None
)

/** Applies one [YamoraTextRole] (docs/design/tokens/tokens.json -> typography) to a Material base style. */
private fun TextStyle.role(r: YamoraTextRole) = copy(
    fontSize = r.size.sp,
    fontWeight = FontWeight(r.weight),
    lineHeight = r.lineHeight.sp,
    letterSpacing = r.letterSpacing.sp,
    lineHeightStyle = NoTrim
)

val YamoraTypography = Typography(
    displayLarge = Default.displayLarge.role(YamoraTypeScale.displayLarge),
    displayMedium = Default.displayMedium.role(YamoraTypeScale.displayMedium),
    displaySmall = Default.displaySmall.role(YamoraTypeScale.displaySmall),
    headlineLarge = Default.headlineLarge.role(YamoraTypeScale.headlineLarge),
    headlineMedium = Default.headlineMedium.role(YamoraTypeScale.headlineMedium),
    headlineSmall = Default.headlineSmall.role(YamoraTypeScale.headlineSmall),
    titleLarge = Default.titleLarge.role(YamoraTypeScale.titleLarge),
    titleMedium = Default.titleMedium.role(YamoraTypeScale.titleMedium),
    titleSmall = Default.titleSmall.role(YamoraTypeScale.titleSmall),
    bodyLarge = Default.bodyLarge.role(YamoraTypeScale.bodyLarge),
    bodyMedium = Default.bodyMedium.role(YamoraTypeScale.bodyMedium),
    bodySmall = Default.bodySmall.role(YamoraTypeScale.bodySmall),
    labelLarge = Default.labelLarge.role(YamoraTypeScale.labelLarge),
    labelMedium = Default.labelMedium.role(YamoraTypeScale.labelMedium),
    labelSmall = Default.labelSmall.role(YamoraTypeScale.labelSmall)
)
