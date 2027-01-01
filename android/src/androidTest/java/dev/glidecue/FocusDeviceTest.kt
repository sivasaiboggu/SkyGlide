package dev.glidecue

import android.Manifest
import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FocusDeviceTest {
    @get:Rule val ui = createEmptyComposeRule()

    // Settings and Tools animate independently. A coordinate click can land
    // on the outgoing page, especially on the smaller API 26 emulator.
    private fun activate(label: String) {
        ui.waitUntil(10_000) {
            // The outgoing activity can detach before FocusActivity has its first frame.
            ui.onAllNodesWithText(label).fetchSemanticsNodes(atLeastOneRootRequired = false).size == 1
        }
        ui.onNodeWithText(label).performScrollTo().assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    @Test fun reviewSteerAndCancelWithoutGrantingMicOrOpeningCalendar() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val before = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        val scenario: ActivityScenario<Main> = ActivityScenario.launch(Main::class.java)
        try {
            ui.waitUntil(10_000) {
                ui.onAllNodesWithContentDescription("Settings")
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).size == 1
            }
            ui.onNodeWithContentDescription("Settings").performSemanticsAction(SemanticsActions.OnClick)
            activate("Phone tools")
            activate("Plan a focus session")
            activate("Try a 25-minute session")
            activate("Keep focus card")
            ui.onNodeWithText("Open Calendar draft").assertIsEnabled()
            ui.onNode(hasSetTextAction()).performScrollTo().performTextReplacement("Make it fifteen minutes")
            ui.onNodeWithText("Open Calendar draft").assertIsNotEnabled()
            activate("Preview")
            ui.onNodeWithText("15 minutes").assertExists()
            ui.onNodeWithText("Open Calendar draft").assertDoesNotExist()
            activate("Stop and clear")
            ui.onNodeWithText("Plan and card cleared from SkyGlide.").assertExists()
            ui.onNodeWithText("15 minutes").assertDoesNotExist()
            ui.onNodeWithText("Open Calendar draft").assertDoesNotExist()
        } finally {
            try {
                ui.runOnIdle {
                    // Close the secondary Activity even if an assertion fails or the IME is open.
                    ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                        .filterIsInstance<FocusActivity>().forEach { it.finish() }
                }
            } finally {
                scenario.close()
            }
        }
        assertEquals(before, app.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
    }
}
