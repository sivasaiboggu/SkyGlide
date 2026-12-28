package dev.glidecue

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AccountDeviceTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun useDeviceLanguageUnlessOverridden() {
        val key = android.speech.RecognizerIntent.EXTRA_LANGUAGE
        val request = localSpeechRequest("", true)
        assertEquals(java.util.Locale.getDefault().toLanguageTag(), request.getStringExtra(key))
        assertEquals(700L, request.getLongExtra(android.speech.RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, -1L))
        assertTrue(request.getBooleanExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, false))
        assertTrue(request.getBooleanExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, false))
        assertEquals("te-IN", localSpeechRequest("te-IN", true).getStringExtra(key))
    }

    @Test fun onlyCompleteAssistantMessagesReachReview() {
        val part = org.json.JSONObject().put("text","""{"command":"Open Camera"}""")
        val candidate = org.json.JSONObject().put("finishReason","STOP").put("content",
            org.json.JSONObject().put("parts", org.json.JSONArray().put(part)))
        val response = org.json.JSONObject().put("candidates",org.json.JSONArray().put(candidate))
        assertEquals(Destination.CAMERA, (parseProposal(geminiText(response)) as PhoneResult.Preview).target)
        candidate.put("finishReason","MAX_TOKENS")
        assertTrue(runCatching { geminiText(response) }.isFailure)
    }

    @Test fun accountScreenIsPrivateAndDoesNotStartAudioOrSignIn() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val before = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        val info = context.packageManager.getActivityInfo(ComponentName(context, AccountActivity::class.java), 0)
        assertFalse(info.exported)
        ActivityScenario.launch(AccountActivity::class.java).use { scenario ->
            scenario.onActivity {
                assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            }
            ui.waitUntil(10000) {
                ui.onAllNodesWithText("Use Gemini").fetchSemanticsNodes().isNotEmpty()
            }
            ui.onNodeWithText("List available models").assertDoesNotExist()
            ui.onNodeWithText("Back to SkyGlide").performScrollTo().assertIsDisplayed()
        }
        assertEquals(before, context.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
    }
}
