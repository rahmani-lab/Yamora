package com.rahmanilab.yamora.ui.home

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.SurfaceMode
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.ui.theme.YamoraTheme

// Android Studio previews of every Home state, the four surfaces, the Indigo Slate and Indigo Mist palettes,
// right-to-left (Persian, Arabic) and 200 % font scale. Titles and counts are illustrative sample values;
// the real screen shows the active workspace's own data. These are Compose previews, not app screenshots.

private const val WIDTH = 380
private const val HEIGHT = 820

@Composable
private fun HomeSample(
    content: HomeContent,
    title: String = "Persian → German",
    languageMode: Boolean = true,
    palette: BrandPalette = BrandPalette.INDIGO_SLATE,
    surface: SurfaceMode = SurfaceMode.CLEAN_LIGHT
) {
    val dark = surface == SurfaceMode.MATERIAL_DARK || surface == SurfaceMode.AMOLED
    YamoraTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, palette = palette, surfaceMode = surface) {
        HomeScreenContent(
            state = HomeUiState(workspaceTitle = title, content = content),
            languageMode = languageMode,
            onStartReview = {}, onAddCard = {}, onOpenWorkspace = {}, onOpenPractice = {}, onOpenReading = {}
        )
    }
}

// ---- States (Indigo Slate, Clean Light)

@Preview(name = "State · due and new", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT)
@Composable
private fun StateDueAndNew() = HomeSample(HomeContent.Review(dueCount = 18, newCount = 6))

@Preview(name = "State · due only", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT)
@Composable
private fun StateDueOnly() = HomeSample(HomeContent.Review(dueCount = 12, newCount = 0))

@Preview(name = "State · new only", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT)
@Composable
private fun StateNewOnly() = HomeSample(HomeContent.Review(dueCount = 0, newCount = 10))

@Preview(name = "State · caught up", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT)
@Composable
private fun StateCaughtUp() = HomeSample(HomeContent.CaughtUp)

@Preview(name = "State · empty workspace", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT)
@Composable
private fun StateEmptyWorkspace() = HomeSample(HomeContent.EmptyWorkspace)

@Preview(name = "State · general study", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT)
@Composable
private fun StateGeneralStudy() = HomeSample(HomeContent.Review(dueCount = 7, newCount = 4), title = "Biology 101", languageMode = false)

@Preview(name = "State · general study, empty", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT)
@Composable
private fun StateGeneralStudyEmpty() = HomeSample(HomeContent.EmptyWorkspace, title = "Biology 101", languageMode = false)

@Preview(name = "State · loading", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT)
@Composable
private fun StateLoading() = HomeSample(HomeContent.Loading, title = "")

@Preview(name = "State · long workspace name", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT)
@Composable
private fun StateLongWorkspaceName() = HomeSample(
    HomeContent.Review(dueCount = 18, newCount = 6),
    title = "Persian (Farsi) → Brazilian Portuguese · Medical vocabulary"
)

@Preview(name = "State · small phone 360 × 640", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun StateSmallPhone() = HomeSample(HomeContent.Review(dueCount = 18, newCount = 6))

// ---- Surfaces (Indigo Mist)

@Preview(name = "Mist · Clean Light", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT)
@Composable
private fun SurfaceCleanLight() = HomeSample(HomeContent.Review(18, 6), palette = BrandPalette.INDIGO_MIST)

@Preview(name = "Mist · Warm Paper", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT)
@Composable
private fun SurfaceWarmPaper() = HomeSample(HomeContent.Review(18, 6), palette = BrandPalette.INDIGO_MIST, surface = SurfaceMode.WARM_PAPER)

@Preview(name = "Mist · Material Dark", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SurfaceMaterialDark() = HomeSample(HomeContent.Review(18, 6), palette = BrandPalette.INDIGO_MIST, surface = SurfaceMode.MATERIAL_DARK)

@Preview(name = "Mist · AMOLED", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SurfaceAmoled() = HomeSample(HomeContent.Review(18, 6), palette = BrandPalette.INDIGO_MIST, surface = SurfaceMode.AMOLED)

@Preview(name = "Caught up · Material Dark", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CaughtUpDark() = HomeSample(HomeContent.CaughtUp, surface = SurfaceMode.MATERIAL_DARK)

@Preview(name = "Teal · Warm Paper (accentText)", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT)
@Composable
private fun TealWarmPaper() = HomeSample(HomeContent.Review(18, 6), palette = BrandPalette.TEAL, surface = SurfaceMode.WARM_PAPER)

@Preview(name = "Terracotta · Warm Paper (accentText)", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT)
@Composable
private fun TerracottaWarmPaper() = HomeSample(HomeContent.Review(18, 6), palette = BrandPalette.TERRACOTTA, surface = SurfaceMode.WARM_PAPER)

// ---- Right-to-left

@Preview(name = "RTL · Persian", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT, locale = "fa")
@Composable
private fun RtlPersian() = HomeSample(HomeContent.Review(18, 6), title = "فارسی → آلمانی")

@Preview(name = "RTL · Persian, caught up", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT, locale = "fa")
@Composable
private fun RtlPersianCaughtUp() = HomeSample(HomeContent.CaughtUp, title = "فارسی → آلمانی")

@Preview(name = "RTL · Arabic, empty", showBackground = true, widthDp = WIDTH, heightDp = HEIGHT, locale = "ar")
@Composable
private fun RtlArabicEmpty() = HomeSample(HomeContent.EmptyWorkspace, title = "العربية → الألمانية")

// ---- Font scale 200 %

@Preview(name = "Font 200 % · due and new", showBackground = true, widthDp = WIDTH, heightDp = 1500, fontScale = 2f)
@Composable
private fun FontScale200() = HomeSample(HomeContent.Review(18, 6))

@Preview(name = "Font 200 % · long workspace name", showBackground = true, widthDp = WIDTH, heightDp = 1500, fontScale = 2f)
@Composable
private fun FontScale200LongName() = HomeSample(
    HomeContent.Review(18, 6),
    title = "Persian (Farsi) → Brazilian Portuguese · Medical vocabulary"
)

@Preview(name = "Font 200 % · caught up", showBackground = true, widthDp = WIDTH, heightDp = 1300, fontScale = 2f)
@Composable
private fun FontScale200CaughtUp() = HomeSample(HomeContent.CaughtUp)

@Preview(name = "Font 200 % · Persian RTL", showBackground = true, widthDp = WIDTH, heightDp = 1500, fontScale = 2f, locale = "fa")
@Composable
private fun FontScale200Rtl() = HomeSample(HomeContent.Review(18, 6), title = "فارسی → آلمانی")
