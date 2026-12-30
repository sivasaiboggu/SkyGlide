package dev.glidecue

import org.junit.Assert.*
import org.junit.Test

class VoiceDoctorTest {
    @Test fun detectSilentStuckAndOverloadedMicrophones() {
        assertNotNull(signalIssue(shortArrayOf()))
        assertNotNull(signalIssue(ShortArray(48000)))
        assertNotNull(signalIssue(ShortArray(48000) { 300 }))
        assertNull(signalIssue(shortArrayOf(-800, 1000)))
        assertNotNull(signalIssue(shortArrayOf(Short.MIN_VALUE, Short.MAX_VALUE)))
        assertNull(signalIssue(ShortArray(48000) { if (it % 2 == 0) 32 else -32 }))
    }

    @Test fun recognitionHasNoExecutionOrTranscriptRetention() {
        assertTrue(englishDoctorResult("Open Calculator.", .95f).contains("matched"))
        assertFalse(englishDoctorResult("Open Calculator", .25f).contains("matched"))
        assertFalse(englishDoctorResult("Open Calculator and send private memo", .99f).contains("private memo"))
        assertFalse(englishDoctorResult(null, null).contains("matched"))
    }

    @Test fun servicesAreIndependent() {
        val blocked = doctorReport(false, true, 1, false, false, true, true)
        for (term in listOf("request access", "Muted", "Unavailable", "Off.", "Restricted", "Skipped"))
            assertTrue(blocked.contains(term))
        assertTrue(doctorReport(true, false, 0, true, true, false, true).contains("Missing"))
    }
}
