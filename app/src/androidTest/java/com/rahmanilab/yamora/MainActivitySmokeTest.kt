package com.rahmanilab.yamora

import android.view.ViewGroup
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Minimal smoke test: [MainActivity] launches, reaches RESUMED and has attached its Compose content.
 *
 * Deliberately avoids UI-text assertions, network, API keys and test-specific production code. It makes no
 * reads or writes of its own, but launching the app opens the app's normal local database like any launch,
 * so run it on an emulator or test device rather than a device holding personal learning data.
 */
@RunWith(AndroidJUnit4::class)
class MainActivitySmokeTest {

    @Test
    fun mainActivityLaunchesAndAttachesContent() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                assertFalse("MainActivity finished immediately", activity.isFinishing)
                val content = activity.findViewById<ViewGroup>(android.R.id.content)
                assertTrue("No content attached to MainActivity", content.childCount > 0)
            }
        }
    }
}
