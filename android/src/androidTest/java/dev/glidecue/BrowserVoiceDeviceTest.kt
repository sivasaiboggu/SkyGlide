package dev.glidecue

import android.speech.RecognizerIntent
import org.junit.Assert.*
import org.junit.Test

class BrowserVoiceDeviceTest {
    @Test fun languageAndConfidenceStayScopedToTheTurn() {
        for ((locale, request) in listOf("te-IN" to "కొత్త ట్యాబ్ తెరువు", "hi-IN" to "नया टैब खोलो",
            "en-IN" to "new tab open cheyi", "hi-IN" to "new tab kholo")) {
            val intent = localSpeechRequest(locale, true)
            assertEquals(locale, intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
            assertTrue(intent.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false))
            assertTrue(intent.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false))
            repeat(4) { assertNull(quickVoiceTap(listOf(request), .30f)) }
            assertEquals(Command("tap", "New tab"), quickVoiceTap(listOf(request), .91f))
            assertNull(quickVoiceTap(listOf(request, "stop"), .91f))
        }
        listOf("stop", "रुको", "ఆపు", "ruko", "hey skyglide stop").forEach { assertTrue(endConversation(it)) }
        assertFalse(endConversation("type stop"))
    }

    @Test fun onlyRecognizedNativeBrowserControlsQualify() {
        assertEquals("freehand", diagramRequest("Draw freehand"))
        assertNull(diagramRequest("Draw freehand then click Pay"))
        val chrome = "com.android.chrome"
        val plan = phoneStages("Open Chrome then open a new tab")!!.single()
        assertTrue(matchesHandoff(plan.app!!, chrome))
        val action = plan.actions.single()
        assertTrue(action.browserControl())
        fun eligible(id: String, vararg names: String) = toolbarTarget(chrome, action.label, "$chrome:id/$id", names.toList())
        assertTrue(eligible("new_tab_button", "New tab"))
        assertTrue(eligible("new_tab_button", "नया टैब"))
        assertFalse(eligible("web_page", "New tab"))
        assertFalse(eligible("new_tab_button", "New tab", "Pay"))
        assertFalse(eligible("new_tab_button", "New incognito tab"))
        assertFalse(toolbarTarget("com.example.other", action.label, null, listOf("New tab")))
        assertTrue(toolbarTarget("com.microsoft.emmx", "Show tabs", null, listOf("Switch tabs. 3 open tabs")))
        assertFalse(toolbarTarget(chrome, "Show tabs", null, listOf("Close all tabs")))
        assertEquals("Show tabs", panelCommand("Show tabs", 0)?.label)
    }
}
