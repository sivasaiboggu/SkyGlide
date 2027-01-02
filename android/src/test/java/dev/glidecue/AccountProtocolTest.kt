package dev.glidecue

import org.junit.Assert.*
import org.junit.Test

class AccountProtocolTest {
    @Test fun naturalNavigationNeedsTheExactRequestedName() {
        assertTrue(requestedNavigation("Could you open the Library button?","Library"))
        assertFalse(requestedNavigation("Select Library","Help"))
        assertTrue(requestedNavigation("Open Library until Trail index is visible","Library"))
        val request="Please open Library then fill the Topic field with North"
        assertTrue(pendingNavigation(request,0,1))
        assertFalse(pendingNavigation(request,1,1))
        assertFalse(requestedNavigation("Choose Send","Send"))
        assertFalse(requestedNavigation("Do not open Help","Help"))
    }
    @Test fun verifiedHandoffNeverSendsTheLocalTailToThePlanner() {
        val source="Browse until \"Trail index\" is visible"
        val note=requireNotNull(localHandoff("$source then open Google Keep and type North"))
        assertEquals(source,note.command)
        assertEquals("note body",note.plan.actions.single().field)
        assertEquals("North",note.plan.actions.single().label)
        assertThrows(AccountFailure::class.java) { localHandoff("$source then open Chrome then tap Send") }
        assertNull(localHandoff("open Calculator"))
    }
    @Test fun ordinaryScreenGoalsAreReviewOnlyAndGuidanceCannotAct() {
        val text="Locate the trail directory and sort the entries by distance"
        assertEquals(text to false,ordinaryScreenRequest(text))
        assertEquals("Show me the trail list" to true,ordinaryScreenRequest("Show me the trail list"))
        for (unsafe in listOf("cancel task","Hey Sky Glide","Do not tap Send","type a note","delete file","password field","open captcha"))
            assertNull(ordinaryScreenRequest(unsafe))
    }
    @Test fun rawSpeechRequiresMonoPcm16AtTheAdvertisedRate() {
        val pcm=android.media.AudioFormat.ENCODING_PCM_16BIT
        assertTrue(supportedInput(16000,1,pcm))
        assertFalse(supportedInput(48000,1,pcm))
        assertFalse(supportedInput(16000,2,pcm))
        assertFalse(supportedInput(16000,1,android.media.AudioFormat.ENCODING_PCM_8BIT))
    }
    @Test fun ordinaryFormsPreserveCaseAndRejectExtraInstructions() {
        assertEquals(listOf(FieldDraft("Project","North Trail"),FieldDraft("Zone","East")),
            fieldDrafts("Could you fill the Project field with North Trail then put East into the Zone field?"))
        for (part in listOf("this","North and click Next","it from the screen","North and pay")) {
            assertThrows(AccountFailure::class.java) { fieldDrafts("fill Project field with $part") }
        }
    }
    @Test fun orderedFieldDraftsAreBoundOnlyToUserAssignments() {
        val first="fill \"Survey group\" with \"North Trail\""
        assertEquals(listOf(FieldDraft("Survey group","North Trail"),FieldDraft("Planning zone","East")),
            fieldDrafts("find the trail form then $first then enter \"East\" into \"Planning zone\""))
        assertTrue(fieldDrafts("").isEmpty())
        val goal="find the form then $first"
        assertTrue(draftActionAllowed(goal,1,0,"tap"))
        for (kind in listOf("tap","long_press","back","home","swipe")) {
            assertFalse(draftActionAllowed(first,1,0,kind))
            assertFalse(draftActionAllowed(goal,1,1,kind))
        }
        assertTrue(draftActionAllowed(first,1,0,"type"))
        for (unsafe in listOf("$first then $first","$first then scroll down",
            "fill \"Token\" with \"North\"","fill \"Password\" with \"North\"")) {
            try { fieldDrafts(unsafe);fail("Accepted unsafe draft") } catch (_:AccountFailure) {}
        }
    }

    @Test fun terminalLabelMustBeExplicitAndUnique() {
        val target=requireNotNull(visibleGoal("Browse until “Public archive” appears"))
        assertTrue(observedControl(target,listOf("Public Archive")))
        assertFalse(observedControl(target,listOf("Public Archive","Public archive")))
        assertFalse(observedControl(target,listOf("Public archive copy")))
        assertNull(visibleGoal("Type until “Public archive” appears"))
        assertEquals("Public archive",visibleGoal("Browse until Public archive is visible"))
        assertEquals("Browse until Public archive appears",localHandoff("Browse until Public archive appears then open Google Keep and type North")?.command)
    }
    @Test fun modelCannotPromoteDeliveryToVerifiedSuccess() {
        val history = GeminiHistory()
        assertTrue(history.outcome("done").startsWith("No input"))
        assertTrue(history.allow("type hello"))
        history.record("1 type verified")
        assertTrue(history.outcome("done").startsWith("Text verified"))
        assertTrue(history.outcome("error").startsWith("Task stopped"))
        assertTrue(history.allow("tap edit"))
        history.record("2 tap delivered")
        assertTrue(history.outcome("done").contains("could not verify"))
    }

    @Test fun spokenRequestsNeedAnAddressAndACompleteGoal() {
        assertEquals("tap Search" to false,spokenScreenRequest("Hey Sky Glide, Gemini, tap Search."))
        assertEquals("show me Edit" to true,spokenScreenRequest("Gemini task show me Edit"))
        for (text in listOf("Hey SkyGlide","tap Search","Gemini task","Gemini task stop","Gemini task do not submit","Quote Gemini task tap Search"))
            assertNull(spokenScreenRequest(text))
    }
    @Test fun invalidKeyStopsInsteadOfChangingModels() {
        assertEquals(401, Refused(400,"API_KEY_INVALID").code)
        assertEquals(400, Refused(400,"INVALID_ARGUMENT").code)
        assertEquals(403, Refused(403).code)
    }
    @Test fun explicitAddressOnlyOpensReview() {
        assertEquals("tap Search" to false,geminiBarRequest("Gemini, could you please tap Search"))
        assertEquals("to Search" to true,geminiBarRequest("Gemini guide me to Search"))
        assertEquals("type Yes, please" to false,geminiBarRequest("Gemini task type Yes, please"))
        assertNull(geminiBarRequest("type Gemini task tap Search"))
        assertNull(geminiBarRequest("Gemini don't tap Send"))
    }
    @Test fun manualOnlyAndBoundedFallback() {
        with(GeminiConfig) {
            assertEquals(listOf(live,flash,backup),route(live,true))
            assertEquals(listOf(flash,backup),route(live,false))
            assertEquals(listOf(manual),route(manual,true))
            assertThrows(AccountFailure::class.java) { route("unknown",true) }
        }
    }
    @Test fun edgesOriginAndRounding() {
        for (size in listOf(1,2,1080,1920,3840)) {
            assertEquals(0,pixel(0,size))
            assertEquals(size-1,pixel(1000,size))
            assertEquals(size/2,pixel(500,size))
        }
        assertThrows(IllegalArgumentException::class.java) { pixel(-1,100) }
    }
    @Test fun missingTargetDoesNotSpendAnActionOrReplaySpeech() {
        val history=GeminiHistory()
        assertTrue(history.initial)
        history.missedTarget()
        assertFalse(history.initial)
        history.delivered("wait")
        history.missedTarget()
        assertEquals(0,history.total)
        assertThrows(AccountFailure::class.java) { history.missedTarget() }
        val next=GeminiHistory()
        next.missedTarget()
        assertTrue(next.allow("tap Library"))
        next.delivered("tap")
        repeat(2) { next.missedTarget() }
        assertEquals(1,next.total)
    }
    @Test fun automaticWaitPreservesTheNextInstruction() {
        val history=GeminiHistory()
        assertTrue(history.allow("wait"))
        history.delivered("wait","open Library")
        assertEquals(1,history.total)
        assertEquals(0,history.clauseIndex)
        history.delivered("tap","open Library")
        history.delivered("wait","please wait")
        assertEquals(2,history.clauseIndex)
    }
    @Test fun boundedMemoryAndRecovery() {
        val history = GeminiHistory()
        assertTrue(history.allow("tap Search"))
        assertTrue(history.allow("tap Search"))
        assertFalse(history.allow("tap Search"))
        repeat(8) { assertTrue(history.allow("step $it")); history.record("$it") }
        repeat(40) { assertTrue(history.allow("move $it")) }
        assertEquals(50,history.total)
        repeat(50) { history.observe(it) }
        repeat(5) { assertTrue(history.guidance(49).contains("different visible route")) }
        history.observe(49)
        history.observe(48)
        history.observe(50)
        history.observe(50)
        history.observe(50)
        assertThrows(AccountFailure::class.java) { history.observe(50) }
        assertEquals(listOf("3","4","5","6","7"),history.results)
    }
    @Test fun twentyLocalPolicyCases() {
        for (target in listOf("Send","Submit","Post","Delete","Overwrite","Buy","Pay","Install","Settings","Approve"))
            assertTrue(reviewRequired("tap",target,false))
        for (target in listOf("Search","Home","Next","Previous","Zoom","Play","Help","Back","Menu","View")) {
            assertFalse(reviewRequired("tap",target,false))
            assertTrue(reviewRequired("tap",target,true))
        }
    }
    @Test fun guideAndWakeNeverAuthorizeInput() {
        for (phrase in listOf("Hey, Sky Glide!", "okay skyglide", "tap Edit then hey Glide", "don't click Save", "stop"))
            assertFalse(validGeminiGoal(phrase,false))
        assertTrue(validGeminiGoal("guide me to Edit",true))
        assertFalse(validGeminiGoal("guide me to Edit",false))
        assertTrue(validGeminiGoal("tap Edit then type Hyderabad",false))
        assertTrue(validGeminiGoal(List(12){"tap Item $it"}.joinToString(" then "),false))
        assertFalse(validGeminiGoal("Scroll then scroll! then SCROLL",false))
    }
    @Test fun quotaPauseOnlyForShortThrottles() {
        assertEquals(4, Refused(429, "", "1").pauseSeconds())
        assertEquals(8, Refused(429, "", "7.5").pauseSeconds())
        assertNull(Refused(429, "QuotaPerDay", "2").pauseSeconds())
        assertNull(Refused(429, "", "20").pauseSeconds())
        assertNull(Refused(401).pauseSeconds())
    }
    @Test fun providerRetryAdvice() {
        assertEquals(8,Refused(429,"""{"retryDelay":"7.5s"}""").seconds)
        assertEquals(10,Refused(429,"""{"retryDelay":"1s"}""","10").seconds)
        assertTrue(Refused(429,"RequestsPerDay").daily)
        assertFalse(Refused(429,"RequestsPerMinute").daily)
    }
    @Test fun fallbackUsesTheFrameCheckedAtDispatch() {
        kotlinx.coroutines.runBlocking {
            var captured=0
            val take:suspend ()->ByteArray={ byteArrayOf((++captured).toByte()) }
            assertNull(currentImage(false,take))
            assertEquals(0,captured)
            assertArrayEquals(byteArrayOf(1),currentImage(true,take))
            assertArrayEquals(byteArrayOf(2),currentImage(true,take))
            assertTrue(runCatching { currentImage(true,null) }.exceptionOrNull() is AccountFailure)
            assertTrue(runCatching { currentImage(true) { byteArrayOf() } }.exceptionOrNull() is AccountFailure)
            assertTrue(runCatching { currentImage(true) { throw AccountFailure("revoked") } }.isFailure)
        }
    }
}
