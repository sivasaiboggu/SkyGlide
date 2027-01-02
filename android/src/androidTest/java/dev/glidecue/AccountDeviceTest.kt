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

    @Test fun taskActionsAreReachableWhileReviewing() {
        ActivityScenario.launch(Main::class.java).use { scene ->
            scene.onActivity { app ->
                val controls=TaskControls(app)
                assertEquals(android.view.View.GONE,controls.approve.visibility)
                controls.approve.visibility=android.view.View.VISIBLE
                controls.label.text="Review requested action"
                app.setContentView(controls.panel)
                val width=app.resources.displayMetrics.widthPixels
                controls.panel.measure(android.view.View.MeasureSpec.makeMeasureSpec(width,android.view.View.MeasureSpec.AT_MOST),0)
                val min=(48*app.resources.displayMetrics.density).toInt()
                for(button in listOf(controls.stop,controls.redirect,controls.approve)) {
                    assertTrue(button.measuredWidth>=min && button.measuredHeight>=min)
                    assertEquals(android.view.View.VISIBLE,button.visibility)
                }
                assertTrue(controls.approve.filterTouchesWhenObscured)
                assertTrue(controls.redirect.filterTouchesWhenObscured)
            }
        }
    }

    @Test fun offlineResponseAndSchema() {
        val example = parseGeminiStep(offlineReply)
        assertEquals(500,example.x)
        assertEquals("tap",example.kind)
        for (bad in listOf(
            offlineReply.replace("500","1001"),
            offlineReply.replace("500","true"),
            offlineReply.replace("false","false,\"extra\":false"),
            offlineReply.replace("false","false,\"needs_confirmation\":true"),
            offlineReply.replace("continue","done"),
            offlineReply.replace("tap","launch"),
            offlineReply.replace("[]","[\"enter\"]"),
            offlineReply+"{}"
        )) assertTrue(runCatching { parseGeminiStep(bad) }.isFailure)
    }

    @Test fun encryptedFixtureRoundTripOnCleanInstall() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val store=GeminiKey(context)
        org.junit.Assume.assumeFalse(store.saved() || context.activeModel().isNotEmpty())
        val fixture="fixture-"+java.util.UUID.randomUUID().toString()
        try {
            store.save(fixture)
            assertEquals(fixture,store.read())
            val data=context.getSharedPreferences("account",Context.MODE_PRIVATE).all.values
            assertFalse(data.any { it.toString().contains(fixture) })
        } finally { store.forget() }
        assertFalse(store.saved())
    }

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

class OfflineScreenScenarios {
    @Test fun localSearch() = assertNull(screenRoute("search for maps","Local"))
    @Test fun taskSearch() = assertEquals("search for maps" to false,screenRoute("search for maps","Task"))
    @Test fun showSearch() = assertEquals("show me Search" to true,screenRoute("show me Search","Task"))
    @Test fun guideCannotExecute() = assertEquals("tap Save" to true,screenRoute("Gemini task tap Save","Guide"))
    @Test fun previewWins() = assertEquals("Settings" to true,screenRoute("Gemini preview Settings","Task"))
    @Test fun scroll() = assertEquals("scroll down" to false,screenRoute("Gemini please scroll down","Local"))
    @Test fun back() = assertEquals("go back" to false,screenRoute("Gemini go back","Local"))
    @Test fun home() = assertEquals("go home" to false,screenRoute("Gemini go home","Local"))
    @Test fun taskMic() = assertEquals("" to false,screenRoute("Gemini task","Local"))
    @Test fun rejectWake() = assertFalse(validGeminiGoal("Hey SkyGlide",false))
    @Test fun rejectStop() = assertFalse(validGeminiGoal("scroll then stop",false))
    @Test fun rejectNegation() = assertFalse(validGeminiGoal("do not tap",false))
    @Test fun allowLongDistinctPlan() {
        assertTrue(validGeminiGoal(List(12){"tap Item $it"}.joinToString(" then "),false))
        val history=GeminiHistory()
        repeat(12) { history.observe(it); assertTrue(history.allow("tap Item $it")) }
        assertEquals(12, history.total)
    }
    @Test fun rejectLongPlan() = assertFalse(validGeminiGoal(List(11){"scroll"}.joinToString(" then "),false))
    @Test fun guideOnly() = assertFalse(validGeminiGoal("where is Search",false))
    @Test fun allowGuide() = assertTrue(validGeminiGoal("where is Search",true))
    @Test fun reviewSend() = assertTrue(reviewRequired("tap","Send",false))
    @Test fun reviewPayment() = assertTrue(reviewRequired("tap","Pay",false))
    @Test fun reviewDelete() = assertTrue(reviewRequired("delete draft","Trash",false))
    @Test fun reviewOverride() = assertTrue(reviewRequired("tap","Search",true))
    @Test fun savedResponse() = assertEquals("tap",parseGeminiStep(offlineReply).kind)
}
