package dev.glidecue

import org.junit.Assert.*
import org.junit.Test

class PlanDeviceTest {
    @Test fun planCommandsRequireSingleSupportedPreview() {
        val wifi = parseProposal("""{"command":"Open Wi-Fi"}""")
        assertEquals(Destination.WIFI, (wifi as PhoneResult.Preview).target)
        assertFalse(wifi.immediate(explicit = false))
        listOf(
            """{"answer":"Open camera"}""",
            """{"command":"Open camera","other":"Open settings"}""",
            """{"command":"Open camera\nOpen settings"}""",
            """{"command":"Open https://example.com"}""",
            """{"command":"Send a message"}""",
            """{"command":"Add contact Maya"}""",
            """{"command":"Open LiquidLilly"}""",
            """{"command":"Email user@example.com"}""",
            """{"command":"Play music"}""",
            "Open camera"
        ).forEach { assertTrue(parseProposal(it) is PhoneResult.Answer) }
    }
}
