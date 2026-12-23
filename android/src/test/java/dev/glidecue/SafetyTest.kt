package dev.glidecue

import org.junit.Assert.*
import org.junit.Test

class SafetyTest {
    @Test fun localNetworkOnly() {
        for (ip in listOf("127.0.0.1", "8.8.8.8", "10.0.0.256", "10.000.0.1", "172.32.0.1", "192.168.example.com"))
            assertFalse(ip, localAddress(ip))
        for (ip in listOf("192.168.0.2", "172.16.1.1", "10.42.1.2")) assertTrue(localAddress(ip))
    }

    @Test fun safetyIsIndependentOfProvider() {
        for (text in listOf("never submit", "don't send it", "Do not click send", "verify you're human", "hCaptcha"))
            assertNotNull(text, voiceStopReason(text))
        assertNull(voiceStopReason("Open Calculator"))
        assertTrue(Risk.SETTINGS.matches("Toggle Wi-Fi"))
        assertTrue(Risk.PAYMENT.matches("Pay"))
        assertTrue(Risk.DELETE.matches("Delete draft"))
        assertFalse(safeToInvoke("Pay"))
    }

    @Test fun smsIsARecipientFreeDraft() {
        val action = reviewedHandoff("Draft a message meet at noon") as PhoneResult.Preview
        assertEquals(Destination.SMS, action.target)
        assertEquals("meet at noon", action.value)
        assertFalse(action.immediate(explicit = true))
        assertEquals(listOf(Risk.SEND), action.risks())
        assertTrue(reviewedHandoff("Draft a message hello then send it") is PhoneResult.Answer)
    }
}