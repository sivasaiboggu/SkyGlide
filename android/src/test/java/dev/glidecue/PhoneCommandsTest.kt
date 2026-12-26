package dev.glidecue

import org.junit.Assert.*
import org.junit.Test

class PhoneCommandsTest {
    private fun parse(s: String, last: String? = null) = PhoneCommands.parse(s, listOf("Tide", "Reef"), last)

    @Test fun localPercentagesAreExactAndDoNotChain() {
        assertEquals(PhoneResult.Answer("18% of 2450 = 441"), parse("Calculate 18% of 2450 in Calculator"))
        assertEquals(PhoneResult.Answer("0.5% of 1.1 = 0.0055"), parse("0.5 percent of 1.1"))
        assertEquals(PhoneResult.Answer("18% of 100 = 18"), parse("eighteen per cent of 100"))
        assertFalse(parse("18% of 10 then pay") is PhoneResult.Preview)
    }

    @Test fun playRequiresASinglePublicUserRequest() {
        val game = parse("Play twenty forty eight.") as PhoneResult.Preview
        assertEquals(Destination.PLAY, game.target)
        assertTrue(game.immediate(explicit = true))
        assertFalse(game.immediate(explicit = false))
        val movie = parse("Play rain on YouTube") as PhoneResult.Preview
        assertEquals("video", movie.provider)
        assertEquals("rain", movie.value)
        assertFalse(parse("play video about my password") is PhoneResult.Preview)
        assertFalse(parse("play video rain then delete") is PhoneResult.Preview)
    }

    @Test fun diagramsAndReadingHaveExplicitBoundaries() {
        assertEquals("flowchart Plan then Review", diagramRequest("Draw a flowchart Plan then Review"))
        assertEquals("bar chart A 2, B 3", diagramRequest("bar chart A 2, B 3"))
        assertNull(diagramRequest("Search for a flowchart"))
        assertTrue(screenRead("Read this screen."))
        assertFalse(screenRead("Read this screen then send"))
    }

    @Test fun answersStayLocal() {
        assertEquals(PhoneResult.Answer("18 times 4 = 72"), parse("eighteen times four"))
        assertEquals(PhoneResult.Answer("0.1 + 0.2 = 0.3"), parse("0.1+0.2"))
        assertEquals(PhoneResult.Answer("5 miles = 8.047 km"), parse("5 miles to km"))
        assertTrue(parse("1 / 0") is PhoneResult.Answer)
        assertTrue(parse("0 seconds") is PhoneResult.Answer)
        assertTrue(parse("25 hours") is PhoneResult.Answer)
    }
    @Test fun handoffsArePreviewsAndNeverScripts() {
        assertEquals("300", (parse("set a timer for five minutes") as PhoneResult.Preview).value)
        assertEquals(Destination.CAMERA, (parse("Open Camera") as PhoneResult.Preview).target)
        assertEquals(Destination.WIFI, (parse("Open Wi-Fi settings") as PhoneResult.Preview).target)
        assertEquals(Destination.APP, (parse("Open intent://bad") as PhoneResult.Preview).target)
        for (s in listOf("don't open camera", "tap Pay", "Confirm", "1+2;open camera", "open\nSettings", "search for \u202ebad", "map \u2066private", "5 minutes then send")) {
            assertEquals(PhoneResult.Unknown, parse(s))
        }
    }
    @Test fun practiceIsScopedToVisibleCards() {
        assertEquals(PhoneResult.Practice("Tide", false), parse("Where is Tide?"))
        assertEquals(PhoneResult.Practice("Tide", true), parse("Open it", "Tide"))
        assertTrue(parse("Open it", "Cove") is PhoneResult.Answer)
        assertTrue(parse("Open it") is PhoneResult.Answer)
    }
    @Test fun draftsAndMusicAreReviewedHandoffs() {
        assertEquals(Destination.EMAIL, (parse("email hello@example.com") as PhoneResult.Preview).target)
        assertEquals("hello@example.com", (parse("compose an email to hello@example.com") as PhoneResult.Preview).value)
        assertEquals(Destination.CONTACT, (parse("add contact Ada Lovelace") as PhoneResult.Preview).target)
        assertEquals("Ada Lovelace", (parse("new contact Ada Lovelace") as PhoneResult.Preview).value)
        assertEquals(Destination.MUSIC, (parse("play music") as PhoneResult.Preview).target)
        assertEquals("Arijit Singh", (parse("play some music by Arijit Singh") as PhoneResult.Preview).value)
        for (s in listOf("email not-an-address", "email a@b", "add contact ", "play music by \u202e",
            "email a@example.com?bcc=b@bad.com", "email a%0d@example.org", "add contact Maya then delete")) {
            assertFalse(parse(s) is PhoneResult.Preview)
            assertNotNull(reviewedHandoff(s))
        }
        assertNull(apkDownload("../anything"))
        assertEquals("$releasePage/download/$releaseTag/SkyGlide-rc.apk", apkDownload(releaseTag))
        for (s in listOf("open Slack in browser", "open LiquidLilly", "add contact Maya", "email a@b.com", "play music")) {
            val item = parse(s) as PhoneResult.Preview
            assertFalse(item.immediate(explicit = true))
            assertFalse(item.immediate(explicit = false))
        }
    }
    @Test fun quietTurnsBackOff() {
        assertTrue(silenceDelay(3) > silenceDelay(1))
        assertEquals(1500L, silenceDelay(5000))
        assertTrue(endConversation("Stop listening!"))
    }
}
