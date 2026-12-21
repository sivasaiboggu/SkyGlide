package dev.glidecue

import org.junit.Assert.*
import org.junit.Test

class PhonePlanTest {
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
        assertNull(phonePlan("Open Clock then tap Search then tap Home"))
        assertNull(phonePlan("Open Clock then type hello"))
        assertNull(phonePlan(List(9) { "scroll down" }.joinToString(" then ")))
    }
    @Test fun intentCannotBeGrantedByResponseText() {
        fun request(text: String) = PhoneCommands.parse(text, emptyList(), null) as PhoneResult.Preview
        assertTrue(request("Open Camera").immediate(explicit = true))
        assertFalse(request("Open Camera").immediate(explicit = false))
        assertTrue(request("Search for red pandas").immediate(explicit = true))
        assertFalse(request("Search for me@example.com").immediate(explicit = true))
        assertFalse(Command("type", "my password").canNavigate())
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
        val repeat = RepeatShortcut()
        assertFalse(repeat.accepts("Open Clock", 20))
        assertTrue(repeat.accepts("open clock.", 5000))
        assertFalse(repeat.accepts("tap Send", 6000))
        assertFalse(repeat.accepts("tap Send", 6500))
    }
}
