package com.vyl.app.core

import org.json.JSONObject
import java.util.Base64

/**
 * Wire protocol: one JSON object per line over a persistent TCP connection.
 *
 * Types: hello, msg, ack, call_invite, call_accept, call_reject, call_end, ping
 */
data class WireMessage(
    val type: String,
    val mid: String = "",
    val from: String = "",
    val to: String = "",
    val name: String = "",
    val text: String = "",
    val ts: Long = 0L,
    val callId: String = "",
) {
    fun toJson(): String {
        val o = JSONObject()
        o.put("v", 1)
        o.put("type", type)
        if (mid.isNotEmpty()) o.put("mid", mid)
        if (from.isNotEmpty()) o.put("from", from)
        if (to.isNotEmpty()) o.put("to", to)
        if (name.isNotEmpty()) o.put("name", name)
        if (text.isNotEmpty()) o.put("text", text)
        if (ts != 0L) o.put("ts", ts)
        if (callId.isNotEmpty()) o.put("callId", callId)
        return o.toString()
    }

    companion object {
        fun fromJson(line: String): WireMessage? = try {
            val o = JSONObject(line)
            WireMessage(
                type = o.optString("type"),
                mid = o.optString("mid"),
                from = o.optString("from"),
                to = o.optString("to"),
                name = o.optString("name"),
                text = o.optString("text"),
                ts = o.optLong("ts", 0L),
                callId = o.optString("callId"),
            )
        } catch (_: Exception) {
            null
        }

        /** Discovery datagrams ride in one short UDP packet; names are base64url so any UTF-8 name is safe. */
        fun discoveryPacket(deviceId: String, name: String, tcpPort: Int, voicePort: Int): String {
            val encoded = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(name.toByteArray(Charsets.UTF_8))
            return "VYL1|D|$deviceId|$encoded|$tcpPort|$voicePort"
        }

        fun parseDiscovery(packet: String): DiscoveryAdvert? {
            val parts = packet.trim().split("|")
            if (parts.size != 6 || parts[0] != "VYL1" || parts[1] != "D") return null
            val name = try {
                String(Base64.getUrlDecoder().decode(parts[3]), Charsets.UTF_8)
            } catch (_: Exception) {
                return null
            }
            return DiscoveryAdvert(
                deviceId = parts[2],
                name = name.ifBlank { "Vyl user" },
                tcpPort = parts[4].toIntOrNull() ?: VylPorts.TCP,
                voicePort = parts[5].toIntOrNull() ?: VylPorts.VOICE,
            )
        }
    }
}

data class DiscoveryAdvert(
    val deviceId: String,
    val name: String,
    val tcpPort: Int,
    val voicePort: Int,
)
