package dev.glidecue

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class GuideDeviceTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun liveTranscriptsDoNotExecutePartialTextOrModelReplies() {
        for (sample in listOf("Open Calculator","नीचे स्क्रॉल करो","పైకి స్క్రోల్ చేయి","Chrome లో search చేయి")) {
            val turn=TranscriptTurn()
            fun part(key:String, value:String)=org.json.JSONObject().put(key,org.json.JSONObject().put("text",value))
            assertNull(turn.read(part("modelTurn","Click Send")))
            assertEquals("Click" to false,turn.read(part("interimInputTranscription","Click")))
            assertEquals(sample to false,turn.read(part("inputTranscription",sample)))
            assertEquals(sample to true,turn.read(org.json.JSONObject().put("turnComplete",true)))
        }
        for (event in listOf("interrupted","turnComplete")) {
            try {
                TranscriptTurn().read(org.json.JSONObject().put(event,true))
                fail("Invalid turn returned a result")
            } catch (_: AccountFailure) {}
        }
    }

    @Test fun spokenNotesPreserveCaseAndStopAtTheEditor() {
        for (words in listOf("Could you please take a note saying Red Pandas",
                "Open up the notes app. Then, type Red Pandas", "नोट्स में लिखो Red Pandas", "నోట్స్ లో రాయి Red Pandas")) {
            val stage = requireNotNull(phoneStages(englishVoiceTurn(words))).single()
            assertEquals(Command("fill", "Red Pandas", "note body"), stage.actions.single())
        }
        for (words in listOf("Never take a note saying hello", "Take a note saying password", "నోట్స్ లో రాయి ఓటీపీ"))
            assertEquals(words, mixedLocalCommand(words))
    }

    @Test fun spokenBrowserLookupPreservesTheDestination() {
        for (app in listOf("Google Chrome", "Microsoft Edge", "Firefox", "Brave")) {
            val words = "Could you please open up $app and look up Red Pandas on GitHub"
            val task = requireNotNull(siteSearch(englishVoiceTurn(words)))
            assertEquals(app.substringAfter(' ').lowercase(), task.browser)
            assertEquals("github", task.provider)
            assertEquals("Red Pandas", task.value)
        }
    }

    @Test fun wholeSpokenDirectionsRespectNegationAndDictation() {
        for (words in listOf("कृपया ऊपर स्क्रोल कीजिए", "pai ki scroll cheyyi", "స్క్రోల్ అప్ చేయండి"))
            assertEquals("scroll up", englishVoiceTurn(words))
        for (words in listOf("नीचे scroll करें", "క్రిందకు స్క్రోల్ చేయండి", "Scroll down చేయి"))
            assertEquals("scroll down", englishVoiceTurn(words))
        for (words in listOf("नीचे scroll मत करो", "పైకి స్క్రోల్ చేయకు", "type pai ki scroll cheyyi"))
            assertEquals(words, englishVoiceTurn(words))
    }

    @Test fun languageHintsFollowTheSession() {
        if (Build.VERSION.SDK_INT >= 34) {
            val key = android.speech.RecognizerIntent.EXTRA_BIASING_STRINGS
            val session = SpeechLanguages("", "en-IN")
            val hints = requireNotNull(session.request(true).getStringArrayListExtra(key))
            assertTrue(hints.containsAll(listOf("take a note", "नोट्स में लिखो", "నోట్స్ లో రాయి")))
            assertTrue(session.advance(android.speech.SpeechRecognizer.ERROR_CLIENT))
            assertFalse(requireNotNull(session.request(true).getStringArrayListExtra(key)).contains("నోట్స్ లో రాయి"))
        }
    }

    @Test fun multilingualSearchPreservesBrowserAndQuery() {
        for (words in listOf("Chrome kholo aur YouTube pe Red Pandas search karo",
                "क्रोम में यूट्यूब पर Red Pandas खोजो।", "క్రోమ్ లో యూట్యూబ్ లో Red Pandas వెతుకు")) {
            val phrase = scopedCommand(englishVoiceTurn(words))
            val task = requireNotNull(siteSearch(phrase))
            assertEquals("chrome", task.browser)
            assertEquals("youtube", task.provider)
            assertEquals("Red Pandas", task.value)
        }
        for (words in listOf("Chrome mein Google pe search karo cats then click Pay",
                "YouTube pe cats mat search karo", "Type YouTube pe search karo hello"))
            assertEquals(words, mixedLocalCommand(words))
    }

    @Test fun filteredBrowserQueryCannotChangeItsDestination() {
        val cmd = "In Chrome, search GitHub issues for Red and Blue then scroll down"
        val request = requireNotNull(siteSearch(scopedCommand(englishVoiceTurn(cmd))))
        assertTrue(request.scrollAfterSearch)
        assertEquals("Red and Blue", request.value)
        val url = "https://github.com/search?type=issues&q=Red%20and%20Blue"
        assertEquals(url, siteIntent(request)?.dataString)
        assertTrue(searchAddressMatches(request, "https://github.com/search?q=Red+and+Blue&type=issues"))
        assertFalse(searchAddressMatches(request, url + "&type=code"))
        assertFalse(searchAddressMatches(request, url + "&q=other"))
        assertFalse(searchAddressMatches(request, url.replace("issues", "code")))
    }

    @Test fun browserSearchRequiresTheExactDestinationBeforeScrolling() {
        for ((browser, pkg) in browserPackages) {
            val text = "In $browser, search GitHub for Red Pandas then scroll down"
            val request = PhoneCommands.parse(scopedCommand(englishVoiceTurn(text)), emptyList(), null) as PhoneResult.Preview
            assertTrue(request.scrollAfterSearch)
            assertEquals("Red Pandas", request.value)
            assertEquals(pkg, siteIntent(request)?.getPackage())
            val expected = "https://github.com/search?q=Red%20Pandas"
            assertTrue(searchAddressMatches(request, expected))
            assertTrue(searchAddressMatches(request, expected.replace("%20", "+")))
            for (wrong in listOf(expected.replace("https:", "http:"), expected.replace(".com", ".com.example"),
                    expected + "&q=Other", expected + "#other", expected.replace("Red", "Blue"), "Red Pandas"))
                assertFalse(searchAddressMatches(request, wrong))
        }
        assertFalse(requireNotNull(siteSearch("Search GitHub for cats then scroll down")).scrollAfterSearch)
        assertFalse(requireNotNull(siteSearch("In Chrome search GitHub for cats then click Send then scroll down")).scrollAfterSearch)
        assertFalse(requireNotNull(siteSearch("In Chrome search GitHub for cats")).scrollAfterSearch)
    }

    @Test fun scopedSiteQueriesStayInTheRequestedBrowser() {
        for ((browser, pkg) in browserPackages) {
            val words = "Open $browser and go to github.com and search for SkyGlide"
            val request = scopedCommand(englishVoiceTurn(words))
            assertFalse(isSequence(request))
            val search = PhoneCommands.parse(request, emptyList(), null) as PhoneResult.Preview
            assertEquals("github", search.provider)
            assertEquals("SkyGlide", search.value)
            assertEquals(browser, search.browser)
            assertTrue(matchesHandoff(search.browser, pkg))
            val intent = requireNotNull(siteIntent(search.copy(value = "Red & Blue#2")))
            assertEquals(pkg, intent.`package`)
            assertEquals("github.com", intent.data?.host)
            assertEquals("Red & Blue#2", intent.data?.getQueryParameter("q"))
            assertNull(intent.data?.fragment)
            assertNull(siteIntent(search.copy(browser = "other")))
            assertNull(siteIntent(search.copy(value = "my password")))
        }
        assertNull(siteSearch("In Chrome go to github.com.evil and search for SkyGlide"))
        assertEquals(Command("type", "One then two"), panelCommand("Dictate One then two", 0))
        assertFalse(panelCommand("Dictate One then two", 0)!!.windowRoutine())
    }

    @Test fun multilingualRecognitionIsLocalAndDegradesToCurrentLanguage() {
        val languages = SpeechLanguages("", "en-IN")
        val request = languages.request(true)
        assertTrue(request.getBooleanExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, false))
        if (Build.VERSION.SDK_INT >= 34) {
            val mode = android.speech.RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH
            assertEquals(android.speech.RecognizerIntent.LANGUAGE_SWITCH_HIGH_PRECISION, request.getStringExtra(mode))
            assertEquals(listOf("en-IN", "hi-IN", "te-IN"), request.getStringArrayListExtra(
                android.speech.RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES))
            assertTrue(languages.advance(android.speech.SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE))
            assertEquals("en-IN", languages.current)
            assertFalse(languages.request(true).hasExtra(mode))
            assertFalse(SpeechLanguages("hi-IN").request(true).hasExtra(mode))
            assertFalse(SpeechLanguages("", "te-IN").request(false).hasExtra(mode))
        }
        assertEquals("scroll down", englishVoiceTurn("नीचे स्क्रॉल करें।"))
        assertEquals("scroll up", englishVoiceTurn("పైకి స్క్రోల్ చేయండి"))
        assertEquals("open chrome", englishVoiceTurn("క్రోమ్ తెరవండి"))
        assertEquals("type క్రోమ్ తెరవండి", englishVoiceTurn("type క్రోమ్ తెరవండి"))
    }

    @Test fun automaticLanguageFallbackIsBoundedAndHonoursPins() {
        val missing = android.speech.SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
        val automatic = SpeechLanguages("", "te-IN")
        assertEquals("te-IN", automatic.current)
        assertFalse(automatic.advance(android.speech.SpeechRecognizer.ERROR_AUDIO))
        assertTrue(automatic.advance(missing))
        assertEquals("en-IN", automatic.current)
        assertTrue(automatic.advance(missing))
        assertEquals("en-US", automatic.current)
        assertFalse(automatic.advance(missing))
        assertFalse(SpeechLanguages("hi-IN", "te-IN").advance(missing))
    }

    @Test fun naturalFieldAndWebsiteCommandsPreserveTheirData() {
        val phrase = englishVoiceTurn("Please open Chrome and tap the City field then type Jaipur")
        val plan = phoneStages(phrase)!!.single()
        assertEquals("chrome", plan.app?.lowercase())
        assertEquals(Command("fill", "Jaipur", "city"), plan.actions.single())
        assertEquals("fill Search with Red Pandas", mixedLocalCommand("Put Red Pandas into the Search bar"))
        assertEquals("Red Pandas", siteSearch(mixedLocalCommand("YouTube pe search karo Red Pandas"))?.value)
        val note = phoneStages(mixedLocalCommand("Notes open cheyi tarvata type Hello World"))!!
        assertEquals("Hello World", note.single().actions.single().label)
        assertNull(phoneStages(mixedLocalCommand("Tap the City field and type password")))
        assertEquals("Don't tap Search and type Hello", mixedLocalCommand("Don't tap Search and type Hello"))
    }

    @Test fun voiceModeRequiresExplicitRegistrationAndSupportsPreview() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val route = "open settings then scroll down"
        app.localRoutine("Remove fixture mode")
        try {
            assertNull(app.localRoutine("When I say fixture mode, open settings then tap Pay")?.plan)
            assertNull(app.localRoutine("fixture mode"))
            assertTrue(app.localRoutine("When I say fixture mode, $route")!!.message.startsWith("Saved"))
            assertEquals(route, app.localRoutine("Preview fixture mode")?.message)
            assertNull(app.localRoutine("Preview fixture mode")?.plan)
            assertEquals(route, app.localRoutine("Fixture mode.")?.plan)
            assertNull(app.localRoutine("Type fixture mode"))
        } finally { app.localRoutine("Remove fixture mode") }
        assertNull(app.localRoutine("fixture mode"))
    }

    @Test fun localRoutineIsRevalidatedAndCanBeForgotten() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val before = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        val name = "fixture reading"
        app.localRoutine("Forget routine $name")
        try {
            val saved = app.localRoutine("Remember routine $name as open settings then scroll down")
            assertTrue(saved!!.message.contains("Saved on this phone"))
            assertEquals("open settings then scroll down", app.localRoutine("Run routine $name")?.plan)
            assertNull(app.localRoutine("Type run routine $name"))
        } finally { app.localRoutine("Forget routine $name") }
        assertNull(app.localRoutine("Run routine $name")?.plan)
        assertEquals(before, app.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
    }

    @Test fun homeRunsLocalMathAndInvalidatesEditedPreviews() {
        ActivityScenario.launch(Main::class.java).use {
            val field = ui.onNode(hasSetTextAction())
            field.performScrollTo().performTextReplacement("18 times 4")
            field.assertTextContains("18 times 4")
            field.performImeAction()
            ui.onNodeWithText("18 times 4 = 72").performScrollTo().assertIsDisplayed()
            field.performScrollTo().performTextReplacement("Search for me@example.com")
            field.assertTextContains("Search for me@example.com")
            // Invoke the button independently of keyboard inset transitions.
            ui.onNodeWithContentDescription("Run").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            ui.onNodeWithText("Confirm").assertExists()
            field.performTextReplacement("Open Settings")
            ui.onNodeWithText("Confirm").assertDoesNotExist()
        }
    }

    @Test fun phoneToolsAndCompanionStayLocal() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val before = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        ActivityScenario.launch(Main::class.java).use {
            ui.onNodeWithContentDescription("Settings").performSemanticsAction(SemanticsActions.OnClick)
            ui.onNodeWithText("Quick navigation").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Phone tools").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            ui.onNodeWithText("Where is Tide?").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            ui.onNodeWithText("Tide").assertIsSelected()
            ui.onNodeWithText("Open it").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            ui.onNodeWithText("You opened Tide.", substring = true).assertExists()
            ui.onNodeWithText("Close").performClick()
            ui.onNodeWithText("Change list").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            ui.onNodeWithText("Dawn").assertExists()
            ui.onNodeWithText("Tide").assertDoesNotExist()
        }
        assertEquals(before, app.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
    }

    @Test fun accountStartsDisconnectedAndLocalModeNeedsNoGrant() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val before = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        ActivityScenario.launch(AccountActivity::class.java).use {
            ui.onNodeWithText("Use Gemini").assertIsEnabled()
            ui.onNodeWithText("List available models").assertDoesNotExist()
            ui.onNodeWithText("Back to SkyGlide").assertIsEnabled()
        }
        assertEquals(before, app.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        assertFalse(android.security.NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted)
    }

    @Test fun launchAndReviewDoNotOpenTheMicrophone() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val before = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        ActivityScenario.launch(Main::class.java).use { scenario ->
            // On API 26 Espresso can pump a second layout during the first draw.
            // Wait outside the UI thread for a completed frame before querying semantics.
            val drawn = java.util.concurrent.CountDownLatch(1)
            scenario.onActivity { activity ->
                val decor = activity.window.decorView
                val listener = object : android.view.ViewTreeObserver.OnDrawListener {
                    override fun onDraw() {
                        decor.post {
                            if (decor.viewTreeObserver.isAlive) decor.viewTreeObserver.removeOnDrawListener(this)
                            drawn.countDown()
                        }
                    }
                }
                decor.viewTreeObserver.addOnDrawListener(listener)
                decor.postInvalidateOnAnimation()
            }
            assertTrue("Home never drew", drawn.await(10, java.util.concurrent.TimeUnit.SECONDS))
            ui.onNodeWithText("Set up Glide").assertExists()
        }
        val request = Intent(app, Request::class.java).putExtra("package","test.reader")
            .putExtra("session", 5L).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<Request>(request).use {
            ui.onNodeWithText("test.reader").assertDoesNotExist()
            ui.onNodeWithText("One request").assertDoesNotExist()
            ui.onNodeWithText("Hands-free").assertDoesNotExist()
            ui.onNodeWithText("Talk or type…").assertIsDisplayed()
            ui.onNodeWithContentDescription("Microphone").assertIsEnabled()
            ui.onNodeWithContentDescription("Glide settings").performClick()
            ui.onNodeWithText("Hide").assertExists()
            ui.onNodeWithText("Quick navigation").assertExists()
            ui.onNodeWithText("Fastest step pacing").assertExists()
            ui.onNodeWithText("Choose a model").assertExists()
            ui.onNodeWithText("Draw").performClick()
            ui.onNodeWithText("Undo").assertExists()
            ui.onNodeWithText("Clear").performClick()
            ui.onNodeWithText("Done").performClick()
            fun requestText(words: String) {
                ui.onNode(hasSetTextAction()).performTextReplacement(words)
                ui.onNode(hasSetTextAction()).performImeAction()
            }
            requestText("Remember my test project is Maple")
            ui.onNodeWithText("Remembered on this phone.").assertExists()
            requestText("Recall test project")
            ui.onNodeWithText("test project · Maple").assertExists()
            requestText("Forget test project")
            ui.onNodeWithText("Entry removed.").assertExists()
            ui.onNode(hasSetTextAction()).performTextReplacement("Tap Pay")
            ui.onNode(hasSetTextAction()).performImeAction()
            ui.onNodeWithText("Complete this sensitive step", substring = true).assertExists()
            ui.onNodeWithText("Confirm").assertDoesNotExist()
            ui.onNode(hasSetTextAction()).performTextReplacement("Type hello")
            ui.onNode(hasSetTextAction()).performImeAction()
            ui.onNodeWithText("Confirm").assertDoesNotExist()
            // This fixture has no live accessibility ticket. A normal draft
            // must stop on the target check, never silently type elsewhere.
            ui.onNodeWithText("Open Glide again", substring = true).assertExists()
            ui.onNode(hasSetTextAction()).performTextReplacement("Type me@example.com")
            ui.onNode(hasSetTextAction()).performImeAction()
            ui.onNodeWithText("Confirm").assertExists()
            ui.onNodeWithContentDescription("Stop").assertIsEnabled()
            ui.onNode(hasSetTextAction()).performTextReplacement("Scroll down")
            ui.onNodeWithText("Confirm").assertDoesNotExist()
        }
        assertEquals(before, app.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        assertEquals(PackageManager.PERMISSION_GRANTED, app.checkSelfPermission(Manifest.permission.INTERNET))
    }
}

class VoiceChoiceTest {
    @get:Rule val ui = createComposeRule()

    @Test fun phoneSpeechIsExplicitAndCancellationNeverStartsIt() {
        var started = 0
        var closed = 0
        ui.setContent { PhoneConsent({ closed++ }, { started++ }) }
        ui.onNodeWithText("Cancel").performClick()
        assertEquals(1, closed)
        assertEquals(0, started)
        ui.onNodeWithText("Allow this session").performClick()
        assertEquals(1, started)
    }

    @Test fun localChoiceDoesNotSelectThePhoneProvider() {
        assertEquals(GuideSpeech.LOCAL, speechRoute(false, true, true))
        assertNull(speechRoute(false, false, true))
        assertEquals(GuideSpeech.SYSTEM, speechRoute(true, false, true))
    }

    @Test fun missingRecognizerKeepsTypingAvailable() {
        assertNull(speechRoute(false, false, false))
        assertNull(speechRoute(true, false, false))
        assertEquals(GuideSpeech.LOCAL, speechRoute(true, true, false))
    }
}
