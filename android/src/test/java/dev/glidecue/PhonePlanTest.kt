package dev.glidecue

import org.junit.Assert.*
import org.junit.Test

class PhonePlanTest {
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

    @Test fun boundedNavigation() {
        assertEquals(listOf(Command("down"),Command("down")),
            phonePlan(scopedCommand("Open Settings and scroll down twice"))?.actions)
        assertEquals(3, phonePlan(scopedCommand("scroll up three times"))?.actions?.size)
        assertEquals(Command("seekDown","Battery"),phonePlan("Scroll until you see Battery")?.actions?.single())
        assertEquals(Command("seekUp","About"),phonePlan("Open Settings then scroll up to About")?.actions?.single())
        assertEquals(2,phonePlan("Open Photos then tap Library then scroll down")?.actions?.size)
        assertNull(phonePlan("Open Photos then tap Send then scroll down"))
        assertNull(phonePlan("Open Photos then tap Library then tap Search"))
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
