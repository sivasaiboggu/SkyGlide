package dev.glidecue

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class VoiceSetupDeviceTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun openingTalkShowsSetupWithoutGrantingMicAccess() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val before = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        ActivityScenario.launch(TalkActivity::class.java).use {
            ui.onNodeWithText("Voice setup").assertExists()
            ui.onNodeWithText("Check local speech without Gemini or Accessibility.", substring = true).assertExists()
        }
        assertEquals(before, app.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        assertEquals(PackageManager.PERMISSION_GRANTED, app.checkSelfPermission(Manifest.permission.INTERNET))
    }
}

class VoiceSetupCardTest {
    @get:Rule val ui = createComposeRule()

    @Test fun requiresSeparateUserActionsForPermissionAndTheLocalTest() {
        val calls = mutableListOf<String>()
        val input = mutableStateOf(LocalVoiceInput.NEEDS_PERMISSION)
        val checking = mutableStateOf(false)
        ui.setContent {
            MaterialTheme {
                VoiceSetupCard(input.value, checking.value, "",
                    { calls.add("permission") }, { calls.add("settings") },
                    { checking.value = true; calls.add("check") },
                    { checking.value = false; calls.add("stop") })
            }
        }
        ui.onNodeWithText("Test local speech").assertDoesNotExist()
        ui.onNodeWithText("Allow microphone").performClick()
        ui.runOnIdle {
            assertEquals(listOf("permission"), calls)
            input.value = LocalVoiceInput.CAN_TEST
        }
        ui.onNodeWithText("Test local speech").assertIsEnabled().performClick()
        ui.onNodeWithText("Stop speech check").performClick()
        ui.runOnIdle { assertEquals(listOf("permission", "check", "stop"), calls) }
    }

    @Test fun missingLocalRecognizerDoesNotOfferNetworkFallbackOrMicPrompt() {
        ui.setContent {
            MaterialTheme { VoiceSetupCard(LocalVoiceInput.NO_SERVICE, false, "", {}, {}, {}, {}) }
        }
        ui.onNodeWithText("Android did not find an on-device recognizer.", substring = true).assertExists()
        ui.onNodeWithText("Test local speech").assertDoesNotExist()
        ui.onNodeWithText("Allow microphone").assertDoesNotExist()
    }
}
