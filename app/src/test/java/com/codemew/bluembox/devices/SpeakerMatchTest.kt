package com.codemew.bluembox.devices

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakerMatchTest {
    private val fenda = PairedSpeaker("11:22:33:44:55:66", "Fenda F550X")
    private val jbl = PairedSpeaker("AA:BB:CC:DD:EE:FF", "JBL SB510")

    @Test fun matchesByAddressIgnoringCase() {
        assertTrue(SpeakerMatch.same("aa:bb:cc:dd:ee:ff", "x", "AA:BB:CC:DD:EE:FF", "y"))
    }

    @Test fun matchesAnonymisedAddressByLastOctets() {
        assertTrue(SpeakerMatch.same(jbl.address, jbl.name, "XX:XX:XX:XX:EE:FF", "Speaker"))
        assertFalse(SpeakerMatch.same(jbl.address, "Other", "XX:XX:XX:XX:55:66", "Speaker"))
    }

    @Test fun fallsBackToName() {
        assertTrue(SpeakerMatch.same(jbl.address, "JBL SB510", "", " jbl sb510 "))
        assertFalse(SpeakerMatch.same(jbl.address, "", "", ""))
    }

    @Test fun connectedSpeakerWithoutOutputIsStandby() {
        // The user's setup: both connected, Android exposes only the Fenda (plus the phone speaker).
        val outputs = listOf(fenda.address to "Fenda F550X", "" to "Phone speaker")
        assertEquals(listOf(jbl), SpeakerMatch.standby(listOf(fenda, jbl, jbl.copy(address = jbl.address.lowercase())), outputs))
    }

    @Test fun nothingOnStandbyWhenEveryConnectedSpeakerHasAnOutput() {
        val outputs = listOf("XX:XX:XX:XX:55:66" to "Fenda F550X", jbl.address to "JBL SB510")
        assertTrue(SpeakerMatch.standby(listOf(fenda, jbl), outputs).isEmpty())
    }
}
