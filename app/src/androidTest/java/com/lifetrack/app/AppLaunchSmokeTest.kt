package com.lifetrack.app

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** Minimal device-side smoke test. Robo Test explores the rest of the UI automatically. */
@RunWith(AndroidJUnit4::class)
class AppLaunchSmokeTest {
    @Test
    fun mainActivityLaunchesAndCreatesWindow() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull("MainActivity must have a window after launch", activity.window)
                assertNotNull("MainActivity must have a decor view", activity.window.decorView)
            }
        }
    }
}
