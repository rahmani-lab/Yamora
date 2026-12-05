package com.rahmanilab.yamora.capture

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.MainActivity
import com.rahmanilab.yamora.ui.home.HomeContent
import com.rahmanilab.yamora.ui.home.HomeScreenContent
import com.rahmanilab.yamora.ui.home.HomeUiState
import com.rahmanilab.yamora.ui.navigation.topLevelDestinations
import com.rahmanilab.yamora.ui.theme.YamoraTheme
import org.junit.Test
import org.junit.runner.RunWith

/**
 * EXPERIMENT ONLY (never merged). The real Home composable in the loading state, inside a replica of the app shell
 * (Scaffold + the real NavigationBar destinations): the loading state lasts only milliseconds in the real app, so it
 * cannot be screenshotted there. This is therefore NOT a whole-app screenshot.
 */
@RunWith(AndroidJUnit4::class)
class HomeLoadingShellTest {
    @Test
    fun captureLoading() {
        val tag = InstrumentationRegistry.getArguments().getString("tag") ?: "x"
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            Thread.sleep(4000)
            sc.onActivity { a ->
                a.setContent {
                    YamoraTheme {
                        Scaffold(bottomBar = {
                            NavigationBar {
                                topLevelDestinations.forEach { d ->
                                    NavigationBarItem(
                                        selected = d.routePrefix == "home", onClick = {},
                                        icon = { Icon(d.icon, contentDescription = stringResource(d.labelRes)) },
                                        label = { Text(stringResource(d.labelRes), style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                                        alwaysShowLabel = true
                                    )
                                }
                            }
                        }) { padding ->
                            Box(Modifier.padding(padding)) {
                                HomeScreenContent(
                                    state = HomeUiState(workspaceTitle = "", content = HomeContent.Loading),
                                    languageMode = true,
                                    onStartReview = {}, onAddCard = {}, onOpenWorkspace = {}, onOpenPractice = {}, onOpenReading = {}
                                )
                            }
                        }
                    }
                }
            }
            Thread.sleep(1500)
            var act: MainActivity? = null; sc.onActivity { act = it }; Shots.measure(act!!, "$tag-loading")
            Shots.save("$tag-loading")
        }
    }
}
