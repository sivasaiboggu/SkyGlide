package dev.glidecue

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureConsentDeviceTest {
    private fun children(view: View): List<View> {
        val result = mutableListOf(view)
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) result.addAll(children(view.getChildAt(i)))
        }
        return result
    }

    private fun Activity.controls() = children(findViewById<View>(android.R.id.content))

    private fun MicTest.assertIdle(message: String) {
        val views = controls()
        val level = views.filterIsInstance<ProgressBar>().single()
        assertEquals("Live input level", level.contentDescription.toString())
        assertEquals(0, level.progress)
        assertTrue(views.filterIsInstance<TextView>().any { it.text.toString() == message })
        val buttons = views.filterIsInstance<Button>().filter { it.isEnabled }.map { it.text.toString() }
        assertTrue("Record and replay" in buttons)
        assertTrue("Microphone and battery settings" in buttons)
    }

    @Test fun deniedOrDismissedMicRequestRemainsIdleWithRecovery() {
        ActivityScenario.launch(MicTest::class.java).use { scenario ->
            scenario.onActivity { screen ->
                screen.assertIdle("Ready")
                val before = screen.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                for (result in listOf(intArrayOf(PackageManager.PERMISSION_DENIED), intArrayOf())) {
                    // Drive the real activity callback without automating an OS grant.
                    screen.onRequestPermissionsResult(8, arrayOf(Manifest.permission.RECORD_AUDIO), result)
                    screen.assertIdle("Permission denied. Allow microphone access in App info.")
                }
                assertEquals(before, screen.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
            }
            scenario.recreate()
            scenario.onActivity { it.assertIdle("Ready") }
        }
    }

    @Test fun grantCallbackRequiresAnotherTapToStartRecording() {
        ActivityScenario.launch(MicTest::class.java).use { scenario ->
            scenario.onActivity { screen ->
                screen.onRequestPermissionsResult(8, arrayOf(Manifest.permission.RECORD_AUDIO),
                    intArrayOf(PackageManager.PERMISSION_GRANTED))
                screen.assertIdle("Permission granted. Tap Record and replay when ready.")
            }
        }
    }

    @Test fun doctorDoesNotStartOnPermissionResult() {
        ActivityScenario.launch(MicTest::class.java).use { scenario ->
            scenario.onActivity { screen ->
                screen.onRequestPermissionsResult(9, arrayOf(Manifest.permission.RECORD_AUDIO),
                    intArrayOf(PackageManager.PERMISSION_GRANTED))
                screen.assertIdle("Permission granted. Tap your language check when ready.")
                val choices = screen.controls().filterIsInstance<Button>().filter { it.isEnabled }
                for (language in listOf("English", "Hindi", "Telugu")) {
                    assertTrue(language, choices.any { it.text.startsWith("Check $language ") })
                }
            }
        }
    }

    @Test fun screenSharingCanBeCancelledBeforeAnySystemRequest() {
        ActivityScenario.launch(ProjectionConsent::class.java).use { scenario ->
            scenario.onActivity { screen ->
                val buttons = screen.controls().filterIsInstance<Button>().associateBy { it.text.toString() }
                assertTrue(buttons.getValue("Choose screen").filterTouchesWhenObscured)
                assertTrue(buttons.getValue("Allow floating controls").isEnabled)
                assertTrue(buttons.getValue("Cancel").performClick())
                assertTrue(screen.isFinishing)
            }
        }
    }
}
