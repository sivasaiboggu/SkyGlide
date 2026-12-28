package dev.glidecue

import org.junit.Assert.*
import org.junit.Test

class AccountProtocolTest {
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
    @Test fun repeatAndStepCap() {
        val history = GeminiHistory()
        assertTrue(history.allow("tap Search"))
        assertTrue(history.allow("tap Search"))
        assertFalse(history.allow("tap Search"))
        repeat(8) { assertTrue(history.allow("step $it")); history.record("$it") }
        assertFalse(history.allow("step 11"))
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
}
