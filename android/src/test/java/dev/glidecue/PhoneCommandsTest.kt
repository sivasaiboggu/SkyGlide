package dev.glidecue

import org.junit.Assert.*
import org.junit.Test

class PhoneCommandsTest {
    private fun parse(s: String, last: String? = null) = PhoneCommands.parse(s, listOf("Tide", "Reef"), last)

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
        for (s in listOf("email not-an-address", "email a@b", "add contact ", "play music by \u202e")) {
            assertEquals(PhoneResult.Unknown, parse(s))
        }
    }
    @Test fun quietTurnsBackOff() {
        assertTrue(silenceDelay(3) > silenceDelay(1))
        assertEquals(1500L, silenceDelay(5000))
        assertTrue(endConversation("Stop listening!"))
    }
}
