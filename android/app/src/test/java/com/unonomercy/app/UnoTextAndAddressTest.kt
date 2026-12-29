package com.unonomercy.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// Small functions without any screen: the UNO messages and the server address
class UnoTextAndAddressTest {

    @Test
    fun whoSaidUno() {
        val event = UnoEvent(playerId = "p1", name = "Elisa")
        assertEquals("YOU SAID UNO!", unoEventText(event, "p1"))
        assertEquals("ELISA SAID UNO!", unoEventText(event, "p2"))
        assertEquals("ELISA SAID UNO!", unoEventText(event, null))
    }

    @Test
    fun whoForgotUno() {
        val event = UnoEvent(playerId = "p1", name = "Elisa", penaltyCards = 2)
        assertEquals("YOU FORGOT UNO! +2 CARDS", unoEventText(event, "p1"))
        assertEquals("ELISA FORGOT UNO! +2 CARDS", unoEventText(event, "p2"))
        assertEquals("ELISA FORGOT UNO! +1 CARD", unoEventText(event.copy(penaltyCards = 1), "p2"))
    }

    @Test
    fun aPlainIpGetsHttpAndTheDefaultPort() {
        assertEquals("http://192.168.1.20:3000", normalizeServerUrl("192.168.1.20"))
        assertEquals("http://192.168.1.20:3000", normalizeServerUrl("  192.168.1.20/ "))
        assertEquals("http://192.168.1.20:4000", normalizeServerUrl("192.168.1.20:4000"))
    }

    @Test
    fun aFullAddressIsKept() {
        assertEquals("https://uno.example.com", normalizeServerUrl("https://uno.example.com/"))
        assertEquals("http://10.0.2.2:3000", normalizeServerUrl("http://10.0.2.2:3000"))
    }

    @Test
    fun wrongAddressesAreRefused() {
        assertNull(normalizeServerUrl(""))
        assertNull(normalizeServerUrl("   "))
        assertNull(normalizeServerUrl("not an address"))
    }
}
