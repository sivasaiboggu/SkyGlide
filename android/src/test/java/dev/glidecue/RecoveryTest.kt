package dev.glidecue

import org.junit.Test
import org.junit.Assert.*

class RecoveryTest {
    @Test fun rawGeminiAudio() { BoundaryChecks.main(emptyArray()) }
    @Test fun repeatedFailuresBackOffThenRequireUserAction() {
        val recovery = SpeechRecovery()
        assertEquals(550L, recovery.retryDelay())
        assertEquals(1350L, recovery.retryDelay())
        assertNull(recovery.retryDelay())
        recovery.progress()
        assertEquals(550L, recovery.retryDelay())
    }
    @Test fun accountMessagesDistinguishTheRecoveryOptions() {
        assertTrue(accountNotice(401).contains("API key"))
        assertTrue(accountNotice(403).contains("region"))
        assertTrue(accountNotice(429).contains("limit"))
    }
}
