package com.vyl.app

import com.vyl.app.core.VylPorts
import com.vyl.app.core.WireMessage
import com.vyl.app.update.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ProtocolTest {

    @Test
    fun discoveryRoundTripWithUnicodeName() {
        val packet = WireMessage.discoveryPacket("dev-123", "José Müller 北京", VylPorts.TCP, VylPorts.VOICE)
        val parsed = WireMessage.parseDiscovery(packet)
        assertNotNull(parsed)
        assertEquals("dev-123", parsed!!.deviceId)
        assertEquals("José Müller 北京", parsed.name)
        assertEquals(VylPorts.TCP, parsed.tcpPort)
        assertEquals(VylPorts.VOICE, parsed.voicePort)
    }

    @Test
    fun discoveryRejectsMalformedPackets() {
        assertNull(WireMessage.parseDiscovery("hello world"))
        assertNull(WireMessage.parseDiscovery("VYL1|X|a|b|1|2"))
        assertNull(WireMessage.parseDiscovery("VYL1|D|a|!!!not-base64!!!|1|2"))
        assertNull(WireMessage.parseDiscovery(""))
    }

    @Test
    fun wireMessageJsonRoundTrip() {
        val original = WireMessage(
            type = "msg", mid = "m-1", from = "alice", to = "bob",
            name = "Alice", text = "hi | there\nline2", ts = 123456L,
        )
        val parsed = WireMessage.fromJson(original.toJson())
        assertNotNull(parsed)
        assertEquals(original, parsed)
    }

    @Test
    fun wireMessageRejectsInvalidJson() {
        assertNull(WireMessage.fromJson("not json"))
        assertNull(WireMessage.fromJson(""))
    }

    @Test
    fun phoneAdvertRoundTripAndTypeIsolation() {
        val packet = WireMessage.phonePacket("dev-9", "salt123", "fullHash", "shortHash")
        val parsed = WireMessage.parsePhone(packet)
        assertNotNull(parsed)
        assertEquals("dev-9", parsed!!.deviceId)
        assertEquals("salt123", parsed.salt)
        assertEquals("fullHash", parsed.fullHash)
        assertEquals("shortHash", parsed.shortHash)
        // Old-style discovery packets are never mistaken for phone adverts.
        assertNull(WireMessage.parsePhone(WireMessage.discoveryPacket("d", "n", 1, 2)))
        assertNull(WireMessage.parsePhone("VYL1|P|only|three"))
    }

    @Test
    fun updateTagParsing() {
        assertEquals(12, UpdateChecker.parseVersionCode("v12-1.4.0"))
        assertEquals(1, UpdateChecker.parseVersionCode("v1-1.0.0"))
        assertNull(UpdateChecker.parseVersionCode("1.4.0"))
        assertNull(UpdateChecker.parseVersionCode("release-12"))
        assertNull(UpdateChecker.parseVersionCode(""))
    }
}
