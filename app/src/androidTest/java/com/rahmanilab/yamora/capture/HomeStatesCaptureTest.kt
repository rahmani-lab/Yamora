package com.rahmanilab.yamora.capture

import android.content.res.Configuration
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.material3.MaterialTheme
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.MainActivity
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.SurfaceMode
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.ui.home.HomeContent
import com.rahmanilab.yamora.ui.home.HomeScreenContent
import com.rahmanilab.yamora.ui.home.HomeUiState
import com.rahmanilab.yamora.ui.theme.YamoraTheme
import com.rahmanilab.yamora.ui.theme.yamora
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/**
 * EXPERIMENT ONLY (never merged). Renders the REAL Home composable (HomeScreenContent) inside the real activity on
 * a real emulator for controlled states / palettes / surfaces / locales / font scales and screenshots the screen.
 */
@RunWith(AndroidJUnit4::class)
class HomeStatesCaptureTest {

    private class Case(
        val name: String,
        val content: HomeContent,
        val title: String = "Persian → German",
        val language: Boolean = true,
        val palette: BrandPalette = BrandPalette.INDIGO_SLATE,
        val surface: SurfaceMode = SurfaceMode.CLEAN_LIGHT,
        val locale: String? = null,
        val fontScale: Float = 1f
    )

    private val review = HomeContent.Review(18, 6)

    private val cases = listOf(
        Case("st-1-due-and-new", review),
        Case("st-2-due-only", HomeContent.Review(12, 0)),
        Case("st-3-new-only", HomeContent.Review(0, 10)),
        Case("st-4-caught-up", HomeContent.CaughtUp),
        Case("st-5-empty-workspace", HomeContent.EmptyWorkspace),
        Case("st-6-general-study", HomeContent.Review(7, 4), title = "Biology 101", language = false),
        Case("st-7-general-study-empty", HomeContent.EmptyWorkspace, title = "Biology 101", language = false),
        Case("st-8-loading", HomeContent.Loading, title = ""),
        Case("su-1-mist-clean-light", review, palette = BrandPalette.INDIGO_MIST),
        Case("su-2-mist-warm-paper", review, palette = BrandPalette.INDIGO_MIST, surface = SurfaceMode.WARM_PAPER),
        Case("su-3-mist-material-dark", review, palette = BrandPalette.INDIGO_MIST, surface = SurfaceMode.MATERIAL_DARK),
        Case("su-4-mist-amoled", review, palette = BrandPalette.INDIGO_MIST, surface = SurfaceMode.AMOLED),
        Case("su-5-caught-up-dark", HomeContent.CaughtUp, surface = SurfaceMode.MATERIAL_DARK),
        Case("su-6-teal-warm-paper", review, palette = BrandPalette.TEAL, surface = SurfaceMode.WARM_PAPER),
        Case("su-7-terracotta-warm-paper", review, palette = BrandPalette.TERRACOTTA, surface = SurfaceMode.WARM_PAPER),
        Case("su-8-indigo-clean-light", review, palette = BrandPalette.INDIGO),
        Case("rtl-1-persian", review, title = "فارسی → آلمانی", locale = "fa"),
        Case("rtl-2-persian-caught-up", HomeContent.CaughtUp, title = "فارسی → آلمانی", locale = "fa"),
        Case("rtl-3-arabic-empty", HomeContent.EmptyWorkspace, title = "العربية → الألمانية", locale = "ar"),
        Case("rtl-4-persian-loading", HomeContent.Loading, title = "", locale = "fa"),
        Case("fs-1-font200", review, fontScale = 2f),
        Case("fs-2-font200-caught-up", HomeContent.CaughtUp, fontScale = 2f),
        Case("fs-3-font200-persian", review, title = "فارسی → آلمانی", locale = "fa", fontScale = 2f),
        Case("fs-4-font200-empty", HomeContent.EmptyWorkspace, fontScale = 2f),
        Case("fs-5-font150", review, fontScale = 1.5f),
        Case("ln-1-long-name", review, title = "Persian (Farsi) → Brazilian Portuguese · Medical vocabulary"),
        Case("ln-2-long-name-persian", review, title = "فارسی (ایرانی) → پرتغالی برزیلی · واژگان تخصصی پزشکی", locale = "fa"),
        Case("ln-3-long-name-font200", review, title = "Persian (Farsi) → Brazilian Portuguese · Medical vocabulary", fontScale = 2f),
        Case("ln-4-long-name-font130", review, title = "Persian (Farsi) → Brazilian Portuguese · Medical vocabulary", fontScale = 1.3f)
    )

    private val only: List<String>? =
        androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("only")?.split(',')?.map { it.trim() }

    @Test
    fun captureControlledStates() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            Thread.sleep(4000)
            for (case in cases.filter { only == null || it.name in only }) {
                scenario.onActivity { activity ->
                    val cfg = Configuration(activity.resources.configuration).apply {
                        case.locale?.let { setLocale(Locale.forLanguageTag(it)) }
                        fontScale = case.fontScale
                    }
                    val ctx = activity.createConfigurationContext(cfg)
                    val rtl = case.locale == "fa" || case.locale == "ar"
                    val dark = case.surface == SurfaceMode.MATERIAL_DARK || case.surface == SurfaceMode.AMOLED
                    activity.setContent {
                        CompositionLocalProvider(
                            LocalContext provides ctx,
                            LocalConfiguration provides cfg,
                            LocalDensity provides Density(activity.resources.displayMetrics.density, case.fontScale),
                            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                        ) {
                            YamoraTheme(
                                themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT,
                                palette = case.palette,
                                surfaceMode = case.surface
                            ) {
                                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.yamora.canvas) {
                                    HomeScreenContent(
                                        state = HomeUiState(workspaceTitle = case.title, content = case.content),
                                        languageMode = case.language,
                                        onStartReview = {}, onAddCard = {}, onOpenWorkspace = {}, onOpenPractice = {}, onOpenReading = {}
                                    )
                                }
                            }
                        }
                    }
                }
                Shots.save(case.name)
            }
        }
    }
}
