package dev.glidecue

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Exercise the actual local UI without granting permissions or invoking another app. */
class GalleryDeviceTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun reviewThenCancelAndOpenTools() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val render = InstrumentationRegistry.getArguments().getString("gallery") == "yes"
        val before = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        fun picture(name: String) {
            if (!render) return
            ui.waitForIdle()
            // Only the app's own Compose root. No device screenshot or other window.
            val pixels = ui.onRoot().captureToImage().asAndroidBitmap()
            app.openFileOutput("$name.png", Context.MODE_PRIVATE).use {
                check(pixels.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        }
        ActivityScenario.launch(Main::class.java).use {
            ui.onNodeWithContentDescription("Speak until stopped").assertExists()
            ui.onNodeWithText("Set up Glide").assertIsDisplayed()
            ui.onNodeWithText("Choose a model").assertIsDisplayed()
            picture("home")
            ui.onNode(hasSetTextAction()).performTextReplacement("Search for me@example.com")
            ui.onNodeWithContentDescription("Run").performSemanticsAction(SemanticsActions.OnClick)
            ui.onNodeWithText("Confirm").performScrollTo().assertIsDisplayed()
            picture("review")
            ui.onNodeWithText("Cancel").performSemanticsAction(SemanticsActions.OnClick)
            ui.onNodeWithText("Confirm").assertDoesNotExist()
            ui.onNodeWithContentDescription("Settings").performSemanticsAction(SemanticsActions.OnClick)
            ui.onNodeWithText("Phone tools").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            ui.onNodeWithText("Practice list").assertExists()
            picture("tools")
            ui.onNodeWithContentDescription("Back").performSemanticsAction(SemanticsActions.OnClick)
            ui.onNodeWithContentDescription("Settings").performSemanticsAction(SemanticsActions.OnClick)
            ui.onNodeWithText("Microphone").assertExists()
            picture("settings")
        }
        ActivityScenario.launch(AccountActivity::class.java).use {
            ui.onNodeWithText("Use built-in commands only").assertExists()
            ui.onNodeWithText("Check and use Gemini Nano").assertExists()
            ui.waitUntil(10000) {
                ui.onAllNodesWithText("Continue with ChatGPT").fetchSemanticsNodes().isNotEmpty()
            }
            picture("models")
        }
        val request = Intent(app, Request::class.java).putExtra("package","test.reader")
            .putExtra("session", 5L).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<Request>(request).use {
            ui.onNodeWithText("Talk or type…").assertIsDisplayed()
            picture("bar")
            ui.onNodeWithContentDescription("Glide settings").performClick()
            ui.onNodeWithText("Quick navigation").assertIsDisplayed()
            picture("options")
        }
        assertEquals(before, app.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        assertEquals(PackageManager.PERMISSION_GRANTED, app.checkSelfPermission(Manifest.permission.INTERNET))
    }
}
