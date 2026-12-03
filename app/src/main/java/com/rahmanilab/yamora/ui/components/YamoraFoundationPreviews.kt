package com.rahmanilab.yamora.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.SurfaceMode
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.ui.theme.YamoraTheme
import com.rahmanilab.yamora.ui.theme.tokens.YamoraSpacing
import com.rahmanilab.yamora.ui.theme.tokens.YamoraStatus
import com.rahmanilab.yamora.ui.theme.yamora

// Android Studio previews of the Phase A foundation components. Sample text is English and
// illustrative; the components themselves take their text from the caller.

@Composable
private fun FoundationSample() {
    Surface(color = MaterialTheme.yamora.canvas) {
        Column(modifier = Modifier.padding(YamoraSpacing.lg), verticalArrangement = Arrangement.spacedBy(YamoraSpacing.lg)) {
            YamoraSectionHeader(
                title = "Today",
                subtitle = "12 cards are ready",
                action = { TextButton(onClick = {}) { Text("See all") } }
            )
            YamoraCard(modifier = Modifier.fillMaxWidth()) {
                Text("Soft card", style = MaterialTheme.typography.titleMedium)
                Text("Ordinary content sits on the soft tier with a hairline border.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.yamora.textSecondary)
                YamoraProgressIndicator(progress = 0.6f, modifier = Modifier.padding(top = YamoraSpacing.md), label = "Progress", valueLabel = "12 / 20")
            }
            YamoraCard(modifier = Modifier.fillMaxWidth(), tone = YamoraCardTone.Elevated, selected = true, onClick = {}) {
                Text("Selected elevated card", style = MaterialTheme.typography.titleMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(YamoraSpacing.sm)) {
                YamoraPrimaryButton(onClick = {}, text = "Start review", leadingIcon = Icons.Filled.Add)
                YamoraSecondaryButton(onClick = {}, text = "Add a card")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(YamoraSpacing.sm)) {
                YamoraPrimaryButton(onClick = {}, text = "Disabled", enabled = false)
                YamoraPrimaryButton(onClick = {}, text = "Saving", loading = true)
                YamoraSecondaryButton(onClick = {}, text = "Disabled", enabled = false)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(YamoraSpacing.sm)) {
                YamoraStatusChip("Correct", YamoraStatus.SUCCESS)
                YamoraStatusChip("Due soon", YamoraStatus.WARNING)
                YamoraStatusChip("Failed", YamoraStatus.ERROR)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(YamoraSpacing.sm)) {
                YamoraStatusChip("Offline", YamoraStatus.INFO)
                YamoraStatusChip("Draft", YamoraStatus.NEUTRAL)
            }
            YamoraFeedbackBanner(message = "Backup saved to your device.", title = "Done", status = YamoraStatus.SUCCESS)
            YamoraFeedbackBanner(message = "No API key is set, so AI auto-fill is off.", status = YamoraStatus.WARNING)
            YamoraFeedbackBanner(message = "The file is not a valid backup.", status = YamoraStatus.ERROR, action = { TextButton(onClick = {}) { Text("Retry") } })
            YamoraFeedbackBanner(message = "Dictionary lookups work offline once downloaded.", status = YamoraStatus.INFO)
            YamoraProgressIndicator(progress = null, label = "Loading")
        }
    }
}

@Preview(name = "Indigo Mist · Clean Light", showBackground = true, widthDp = 380)
@Composable
private fun MistCleanLightPreview() {
    YamoraTheme(themeMode = ThemeMode.LIGHT, palette = BrandPalette.INDIGO_MIST, surfaceMode = SurfaceMode.CLEAN_LIGHT) { FoundationSample() }
}

@Preview(name = "Indigo Mist · Warm Paper", showBackground = true, widthDp = 380)
@Composable
private fun MistWarmPaperPreview() {
    YamoraTheme(themeMode = ThemeMode.LIGHT, palette = BrandPalette.INDIGO_MIST, surfaceMode = SurfaceMode.WARM_PAPER) { FoundationSample() }
}

@Preview(name = "Indigo Mist · Material Dark", showBackground = true, widthDp = 380, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MistMaterialDarkPreview() {
    YamoraTheme(themeMode = ThemeMode.DARK, palette = BrandPalette.INDIGO_MIST, surfaceMode = SurfaceMode.MATERIAL_DARK) { FoundationSample() }
}

@Preview(name = "Indigo Mist · AMOLED", showBackground = true, widthDp = 380, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MistAmoledPreview() {
    YamoraTheme(themeMode = ThemeMode.DARK, palette = BrandPalette.INDIGO_MIST, surfaceMode = SurfaceMode.AMOLED) { FoundationSample() }
}

@Preview(name = "Indigo Slate · Clean Light (default)", showBackground = true, widthDp = 380)
@Composable
private fun SlateCleanLightPreview() {
    YamoraTheme(themeMode = ThemeMode.LIGHT, palette = BrandPalette.INDIGO_SLATE, surfaceMode = SurfaceMode.CLEAN_LIGHT) { FoundationSample() }
}

/** Right-to-left (Persian): headers, buttons and banners mirror; icons and text keep their direction rules. */
@Preview(name = "RTL (Persian) · Indigo Mist", showBackground = true, widthDp = 380, locale = "fa")
@Composable
private fun MistRtlPreview() {
    YamoraTheme(themeMode = ThemeMode.LIGHT, palette = BrandPalette.INDIGO_MIST, surfaceMode = SurfaceMode.CLEAN_LIGHT) { FoundationSample() }
}

/** All five palettes side by side (Clean Light). */
@Preview(name = "All palettes", showBackground = true, widthDp = 380, heightDp = 1100)
@Composable
private fun AllPalettesPreview() {
    Column {
        BrandPalette.entries.forEach { palette ->
            YamoraTheme(themeMode = ThemeMode.LIGHT, palette = palette, surfaceMode = SurfaceMode.CLEAN_LIGHT) {
                Surface(color = MaterialTheme.yamora.canvas) {
                    Column(modifier = Modifier.padding(YamoraSpacing.md), verticalArrangement = Arrangement.spacedBy(YamoraSpacing.sm)) {
                        Text(palette.name, style = MaterialTheme.typography.labelMedium)
                        YamoraCard(modifier = Modifier.fillMaxWidth()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(YamoraSpacing.sm)) {
                                YamoraPrimaryButton(onClick = {}, text = "Primary")
                                YamoraSecondaryButton(onClick = {}, text = "Secondary")
                            }
                            YamoraProgressIndicator(progress = 0.4f, modifier = Modifier.padding(top = YamoraSpacing.md))
                        }
                    }
                }
            }
        }
    }
}
