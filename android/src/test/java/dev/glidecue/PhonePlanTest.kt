package dev.glidecue

import org.junit.Assert.*
import org.junit.Test

class PhonePlanTest {
    @Test fun listeningPlansRequireAgreementAndOnlyNavigate() {
        val words = "tap library then scroll down"
        assertEquals(listOf("tap","down"), liveNavigation(liveTurn(listOf(words,words.uppercase()), .99f)!!)!!.map { it.verb })
        assertEquals("up", liveNavigation("instead scroll up")!!.single().verb)
        for (score in listOf(null,.2f,Float.NaN)) assertNull(liveTurn(listOf(words),score))
        assertNull(liveTurn(listOf(words,"tap home then scroll down"),.95f))
        for (extra in listOf("tap send","type Blue","tap delete","tap settings","open maps","tap pay"))
            assertNull(liveNavigation("scroll down then $extra"))
        assertNull(liveNavigation(List(7) { "scroll up" }.joinToString(" then ")))
    }
    @Test fun privateSpeechIsNotShownInTransientCaptions() {
        assertEquals("Open Calculator", speechCaption("Open Calculator"))
        for (words in listOf("enter my password", "my OTP is 123456", "foo@example.test", "x".repeat(71)+" secret"))
            assertEquals("Private speech hidden", speechCaption(words))
    }

    @Test fun monthlyGeminiAttemptsSurviveMidnightAndRejectClockRollback() {
        assertEquals(4, monthAttempts("2026-12-01",4,"2026-12-31"))
        assertEquals(0, monthAttempts("2026-12-31",4,"2027-01-01"))
        assertEquals(0, monthAttempts("",0,"2027-01-01"))
        assertTrue(runCatching { monthAttempts("2027-01-01",4,"2026-12-01") }.isFailure)
        assertTrue(runCatching { monthAttempts("2027-01-01",-1,"2027-01-01") }.isFailure)
    }

    @Test fun mixedLanguageCommandsRequireTheWholeUtterance() {
        for (words in listOf("Calculator ko kholo", "calculator खोल दो", "calculator open చేయి", "క్యాలిక్యులేటర్ open cheyi!"))
            assertEquals("open calculator", englishVoiceTurn(words))
        assertEquals("scroll up", mixedLocalCommand("పైకి scroll cheyi"))
        assertEquals("scroll down", mixedLocalCommand("neeche scroll करो"))
        for (words in listOf("type Chrome kholo", "never calculator kholo", "chrome kholo then pay", "search for notes open karo"))
            assertEquals(words, mixedLocalCommand(words))
    }

    @Test fun languageChecksDoNotAcceptAnOppositeOrUncertainDirection() {
        assertTrue(checkPhraseResult("hi-IN", "नीचे स्क्रॉल करो।", .97f).startsWith("Phrase matched"))
        assertTrue(checkPhraseResult("te-IN", "పైకి స్క్రోల్ చేయి", .97f).startsWith("Phrase matched"))
        assertFalse(checkPhraseResult("te-IN", "కిందకి స్క్రోల్ చేయి", .97f).startsWith("Phrase matched"))
        assertFalse(checkPhraseResult("hi-IN", "नीचे स्क्रॉल करो", .1f).startsWith("Phrase matched"))
        assertFalse(checkPhraseResult("hi-IN", "personal phrase", .98f).contains("personal phrase"))
    }

    @Test fun missingLanguagePacksAreExcludedFromSwitching() {
        assertEquals(listOf("en-IN","te-IN"), SpeechLanguages.allowed("en-IN",setOf("te-in")))
        assertEquals(listOf("hi-IN"), SpeechLanguages.allowed("hi-IN",emptySet()))
        assertEquals(listOf("te-IN","en-IN","hi-IN"), SpeechLanguages.allowed("te-IN",null))
    }

    @Test fun pauseFreezesOnlyUnusedTimeAndExpiresAcrossMultipleHolds() {
        val pause = StepPause()
        assertFalse(pause.hold(200,200))
        assertTrue(pause.hold(180,200))
        assertFalse(pause.hold(181,200))
        assertEquals(10200L, pause.resume(10180,200))
        assertNull(pause.resume(10181,10200))
        assertTrue(pause.hold(10190,10200))
        assertFalse(pause.expired(15189))
        assertTrue(pause.expired(15190))
        assertNull(pause.resume(15190,10200))
    }

    @Test fun explicitWaitAndLocalizedFieldGoals() {
        fun plan(text: String) = phoneStages(scopedCommand(englishVoiceTurn(text)))?.single()?.actions
        assertEquals(listOf(Command("await","Filters"),Command("fill","Jaipur","city")),
            plan("In this website wait for Filters then tap it and set City to Jaipur"))
        assertEquals(listOf(Command("tap","Library"),Command("fill","Red and Blue","search")),
            plan("In this app go to Library and find Red and Blue"))
        assertEquals(listOf(Command("fill","जयपुर","city")),plan("शहर में जयपुर लिखो"))
        assertEquals(listOf(Command("fill","హైదరాబాద్","city")),plan("నగరంలో హైదరాబాద్ రాయి"))
        assertNull(plan("शहर में पासवर्ड लिखो"))
        assertNull(plan("In this app wait for Pay then tap it and set City to Jaipur"))
        assertNull(plan("In this app wait for Filters then set City to Jaipur"))
    }

    @Test fun navigationThenPlacement() {
        val request = "In this website tap Filters then type Jaipur into City"
        val plan = requireNotNull(phoneStages(scopedCommand(englishVoiceTurn(request)))).single()
        assertEquals(listOf(Command("tap","Filters"), Command("fill","Jaipur","city")), plan.actions)
        for (bad in listOf("then tap Send", "then click Home", "password")) {
            assertFalse(scopedCommand(request.replace("Jaipur",bad)).contains("fill City"))
        }
    }

    @Test fun appNavigationEndsInOneVerifiedEditor() {
        for (request in listOf("In this app tap Library then search for Red and Blue",
                "Open Photos and tap Library then look up Red and Blue")) {
            val route = scopedCommand(englishVoiceTurn(request))
            val plan = requireNotNull(phoneStages(route)).single()
            assertEquals(listOf(Command("tap","Library"), Command("fill","Red and Blue","search")), plan.actions)
        }
    }

    @Test fun englishVoicePreservesLiteralTextAndUsesExistingPlanGuards() {
        val q = englishVoiceTurn("Could you please, open Settings. Then, scroll down, after that, open Clock")
        assertEquals("open Settings then scroll down then open Clock", q)
        assertEquals(2, phoneStages(q)?.size)
        assertNull(phoneStages(englishVoiceTurn("Open Chrome. Then, tap Send then open Calculator")))
        assertEquals("open Notes then type One. Then, two.", englishVoiceTurn("open Notes. Then, type One. Then, two."))
        for (words in listOf("Never open Photos", "Type One. Then, two.", "Search for A. Then, B", "Stop")) {
            assertEquals(words, englishVoiceTurn(words))
        }
    }

    @Test fun watchRequiresExplicitReviewAndCannotBecomeABackgroundAction() {
        for (request in listOf("Watch for Downloads", "Wait for Downloads.", "Tell me when Downloads appears", "Let me know when Downloads is visible")) {
            val command = panelCommand(request, 0)!!
            assertEquals("watchLabel", command.verb)
            assertEquals("Downloads", command.label)
            assertFalse(command.canNavigate())
            assertFalse(command.windowRoutine())
            assertTrue(command.previewLabel().contains("Highlight only"))
        }
        for (label in listOf("password", "123456", "a@b", "Downloads then tap Send", "Pay", "Private"))
            assertNull(watchLabel("Watch for $label"))
        assertNull(watchLabel("Type watch for Downloads"))
        assertNull(storedRoute("open settings then watch for Downloads"))
    }

    @Test fun notebookIsDataOnly() {
        var rows = emptyList<Entry>()
        fun run(q: String): String {
            val r = notebook(q,rows)!!
            r.update?.let { rows = it }
            return r.text
        }
        assertNull(notebook("Remember routine reading as open Clock",rows))
        run("Remember that my project is Maple.")
        assertEquals("project · Maple",run("What is my project?"))
        run("Add task Open Calculator")
        run("Add task Read paper")
        assertEquals("open calculator",run("Next task"))
        run("Finish task open calculator")
        assertEquals("read paper",run("Next task"))
        run("Reopen task open calculator")
        assertEquals("open calculator",run("Next task"))
        run("Forget task open calculator")
        run("Forget project")
        run("Remember my password is secret")
        run("Add task 12345678")
        assertEquals(1,rows.size)
        repeat(22) { run("Add task item $it") }
        assertEquals(20,rows.size)
        assertTrue(repeatAnswer("Say that again."))
    }

    @Test fun crossAppStagesAreExplicitAndBounded() {
        val chain = phoneStages("Open Settings then scroll down twice then open Clock then open Calculator.")!!
        assertEquals(listOf("Settings", "Clock", "Calculator"), chain.map { it.app })
        assertEquals(listOf(Command("down"), Command("down")), chain.first().actions)
        assertTrue(chain.last().actions.isEmpty())
        assertTrue(matchesHandoff("Clock","com.android.deskclock"))
        assertFalse(matchesHandoff("Clock","com.example.copy"))
        assertFalse(matchesHandoff("Calculator","com.android.settings"))
        assertEquals(1,phoneStages("Open Settings then scroll down")?.size)
        for (phrase in listOf("Type open Clock then open Maps", "Open Chrome then tap Send then open Calculator",
            "Open Settings then open bank", "Open Clock then open Chrome then open Maps then open Settings",
            "Open Clock then open Calculator then pay", "Open Settings then tap Search then open Chrome",
            "Open Settings then note open Clock then open Calculator", "Open Clock then open Calculator then type password"))
            assertNull(phrase,phoneStages(phrase))
    }

    @Test fun notesUseOneBoundBlankBodyAndLiteralWords() {
        assertTrue(noteBodyLabel(listOf("Note body")))
        assertFalse(noteBodyLabel(emptyList()))
        assertFalse(noteBodyLabel(listOf("Note", "Search")))
        assertFalse(noteBodyLabel(listOf("Title")))
        val keep = "com.google.android.keep"
        val samsung = "com.samsung.android.app.notes"
        assertNull(notePackage("Notes",listOf(keep,samsung)))
        assertNull(notePackage("Notes",listOf("com.example.notes")))
        assertEquals(keep,notePackage("Google Keep",listOf(keep,samsung)))
        assertEquals(samsung,notePackage("Notes app",listOf(samsung)))
        repeat(5) {
            val text = "Open the notes app and type hello"
            val plan = phoneStages(scopedCommand(text))!!.single()
            assertEquals(Command("fill","hello","note body"),plan.actions.single())
            assertTrue(plan.actions.single().planStep())
            assertEquals(plan.actions,phoneStages(scopedCommand(englishVoiceTurn(text)))!!.single().actions)
        }
        assertEquals("Hello then open Clock", phoneStages("Open Google Keep then type Hello then open Clock")!!
            .single().actions.single().label)
        for (body in listOf("my password", "hello then pay", "send now", "otp 123456"))
            assertNull(phoneStages("Open Notes and type $body"))
        assertNull(phoneStages("Open Chrome and type hello"))
    }

    @Test fun boundedNavigation() {
        assertEquals(listOf(Command("down"),Command("down")),
            phonePlan(scopedCommand("Open Settings and scroll down twice"))?.actions)
        assertEquals(3, phonePlan(scopedCommand("scroll up three times"))?.actions?.size)
        assertEquals(Command("seekDown","Battery"),phonePlan("Scroll until you see Battery")?.actions?.single())
        assertEquals(Command("seekUp","About"),phonePlan("Open Settings then scroll up to About")?.actions?.single())
        assertEquals(2,phonePlan("Open Photos then tap Library then scroll down")?.actions?.size)
        assertNull(phonePlan("Open Photos then tap Send then scroll down"))
        assertEquals(2,phonePlan("Open Photos then tap Library then tap Search")?.actions?.size)
        assertNull(phonePlan("Scroll to my password"))
        assertNull(phonePlan("Open Settings then scroll to Battery then tap Next"))
        assertNull(phonePlan("Scroll down seven times"))
        assertEquals("Type scroll down twice",scopedCommand("Type scroll down twice"))
    }
    @Test fun routinesNeverStoreArbitraryText() {
        assertEquals("open settings then scroll down",storedRoute("open settings, then scroll down"))
        for (tail in listOf("type text","tap send","open terminal","search for cats","tap pay","tap search then tap menu"))
            assertNull(storedRoute("open chrome then $tail"))
    }

    @Test fun spokenGuideExamples() {
        val answer = PhoneCommands.parse("Multiply forty-eight by seventeen in Calculator", emptyList(), null)
        assertEquals("48 * 17 = 816", (answer as PhoneResult.Answer).text)
        assertEquals("Ada Lovelace", siteSearch("Open wikipedia.org, search for Ada Lovelace")?.value)
    }
    @Test fun literalActionsAndExplicitLaunch() {
        val plan = phonePlan("Please open the Calculator app then scroll down then tap Search")!!
        assertEquals("Calculator", plan.app)
        assertEquals(listOf(Command("down"), Command("tap", "Search")), plan.actions)
        assertEquals("Settings", phonePlan("Open Settings then scroll down")?.app)
        assertEquals("whatsapp", launcherKey("Whats App"))
        assertFalse(isSequence("Type hello then tap Send"))
        assertFalse(isSequence("Write on screen buy then pay"))
        assertNull(phonePlan("Open Chrome then tap Pay"))
        assertNull(phonePlan("Open Chrome then tap Send"))
        assertNull(phonePlan("Open Clock then tap Search then tap Search"))
        assertNull(phonePlan("Open Clock then type hello"))
        assertEquals(9, phonePlan(List(9) { "scroll down" }.joinToString(" then "))?.actions?.size)
        assertNull(phonePlan(List(65) { "scroll down" }.joinToString(" then ")))
        val browser = phoneStages("Open Chrome then open a new tab then scroll down")?.single()
        assertEquals(listOf(Command("tap", "New tab"), Command("down")), browser?.actions)
    }
    @Test fun intentCannotBeGrantedByResponseText() {
        fun request(text: String) = PhoneCommands.parse(text, emptyList(), null) as PhoneResult.Preview
        assertTrue(request("Open Camera").immediate(explicit = true))
        assertFalse(request("Open Camera").immediate(explicit = false))
        assertTrue(request("Search for red pandas").immediate(explicit = true))
        assertFalse(request("Search for me@example.com").immediate(explicit = true))
        assertFalse(Command("type", "my password").canNavigate())
    }
    @Test fun namedFieldsAndSeveralNavigationControls() {
        val plan = phonePlan(scopedCommand("In Photos tap Library and tap Serach then fill Search with blue sky"))!!
        assertEquals(listOf(Command("tap","Library"), Command("tap","search"), Command("fill","blue sky","search")), plan.actions)
        assertEquals("red and green", phonePlan(scopedCommand("In Photos search for red and green"))!!.actions.single().label)
        assertEquals("one then open Clock", phoneStages("Open Chrome then fill City with one then open Clock")!!.single().actions.last().label)
        assertTrue(sameControl("Search","Search box"))
        assertFalse(sameControl("Search","Search and pay"))
        assertFalse(Command("fill","Boston","city").windowRoutine())
        assertFalse(Command("fill","Boston","password").planStep())
        for (phrase in listOf("Fill City with my password", "Fill City with 4111111111111111",
                "Open Chrome then fill Title with x then tap Send","Fill Password with x", "Fill City with test@example.com"))
            assertNull(phrase,phonePlan(phrase))
    }

    @Test fun multipleDraftsCannotSubmitOrRepeat() {
        val plan = phonePlan("Tap Edit then fill form first name Ada, last name Lovelace, city London, don't submit")!!
        assertEquals(listOf("tap","fill","fill","fill"),plan.actions.map { it.verb })
        assertEquals("last name",plan.actions[2].field)
        assertEquals("London",plan.actions.last().label)
        assertEquals(2,phoneStages(scopedCommand("In Chrome fill this form city London and country UK"))!!.single().actions.size)
        for (item in listOf("city London, city Bath","city London, password hi","title ok then tap Send","subject hi, bank account test"))
            assertNull(item, phonePlan("Fill form $item"))
    }

    @Test fun spokenFieldOrderAndMoreHandOffs() {
        val work = phonePlan(scopedCommand("In Chrome put Hyderabad into the City field"))!!
        assertEquals("Chrome", work.app)
        assertEquals(Command("fill", "Hyderabad", "city"), work.actions.single())
        assertEquals("fill Search with blue sky", scopedCommand("Type blue sky in Search box"))
        assertEquals("Open Chrome then scroll down", scopedCommand("Nyx: in Chrome scroll down"))
        assertNull(phonePlan(scopedCommand("Put my password into City")))
        assertNull(phonePlan(scopedCommand("Put cat into password")))
        assertTrue(matchesHandoff("Microsoft Edge", "com.microsoft.emmx"))
        assertFalse(matchesHandoff("Brave", "com.brave.unknown"))
        assertEquals(2, phoneStages("Open Brave then scroll down then open VLC")!!.size)
    }

    @Test fun userRequests() {
        assertTrue(launcherRank("Telgeram", "Telegram") > 0)
        assertTrue(launcherRank("Whats App", "WhatsApp Messenger") > 0)
        assertEquals(0, launcherRank("Reset", "Reset device"))
        assertEquals("Chrome", phonePlan(scopedCommand("In Chrome click Search"))?.app)
        assertNull(phonePlan(scopedCommand("In Chrome click Pay")))
        val search = siteSearch("Open YouTube then search for red pandas")!!
        assertEquals("youtube", search.provider)
        assertTrue(search.immediate(explicit = true))
        assertFalse(search.immediate(explicit = false))
        assertFalse(siteSearch("Search me@example.com on GitHub")!!.immediate(explicit = true))
        for (text in listOf("in calculator add 7+6", "open calculator then add seven and six")) {
            val result = PhoneCommands.parse(text, emptyList(), null) as PhoneResult.Answer
            assertTrue(result.text.endsWith("= 13"))
        }
    }

    @Test fun aSpokenAliasCannotBypassPrivateAppReview() {
        val app = PhoneResult.Preview(Destination.APP, "Chrome", "Open Chrome")
        assertTrue(app.immediate("com.android.chrome", true))
        assertFalse(app.immediate("com.android.chrome", false))
        for (pkg in listOf("com.microsoft.office.outlook", "com.google.android.gm", "com.whatsapp", "com.fake.chrome"))
            assertFalse(app.immediate(pkg, true))
        assertTrue(app.copy(value = "Settings").immediate("com.android.settings", true))
    }

    @Test fun repeatingUncertainSpeechDoesNotGrantInput() {
        repeat(2) {
            assertTrue(needsRepeat(.3f))
            assertNull(quickVoiceTap(listOf("Tap Search"), .3f))
        }
    }
}
