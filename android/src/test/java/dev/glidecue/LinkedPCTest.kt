package dev.glidecue

import org.junit.Assert.*
import org.junit.Test

class LinkedPCTest {
    @Test fun exactAppOnly() {
        assertEquals("calculator", desktopRequest("On my PC, open Calculator."))
        assertEquals("notepad", desktopRequest("On the computer launch Notepad"))
        assertEquals("paint", desktopRequest("on Windows start Paint!"))
        for (input in listOf("open Paint", "on my PC open cmd", "on my PC open Notepad then send",
            "on my PC open Paint /file", "on my PC open Settings", "don't send on my PC open Paint"))
            assertNull(desktopRequest(input))
    }

    @Test fun privateIpv4Only() {
        assertTrue(localAddress("172.31.2.10"))
        for (host in listOf("localhost","127.0.0.1","169.254.1.1","192.168.01.1","172.32.1.1","8.8.8.8","10.0.1.1/path"))
            assertFalse(localAddress(host))
    }
}

class PlaybackOverlapTest {
    @Test fun lateFinalCannotBecomeAnAction() {
        val gate = PlaybackOverlap()
        assertFalse(gate.consume(1))
        gate.begin()
        assertTrue(gate.onset(10))
        assertTrue(gate.consume(8000))
        assertFalse(gate.consume(8200))
        gate.begin()
        assertTrue(gate.consume(8300))
        gate.begin()
        gate.end(9000)
        assertTrue(gate.onset(9300))
        assertTrue(gate.consume(10000))
        gate.begin()
        gate.end(11000)
        assertFalse(gate.consume(11500))
    }
}
