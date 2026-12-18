package com.vyl.app.core

import org.json.JSONObject
import java.util.Base64

/**
 * Wire protocol: one JSON object per line over a persistent TCP connection.
 *
 * Types: hello, msg, ack, call_invite, call_accept, call_reject, call_end, ping
 *
 * After the two hello messages exchange public keys, every line is prefixed
 * with [SecureChannel.SEALED_PREFIX] and AES-GCM sealed.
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
    val key: String = "",
) {
    fun toJson(): String {
        val o = JSONObject()
        o.put("v", 2)
        o.put("type", type)
        if (mid.isNotEmpty()) o.put("mid", mid)
        if (from.isNotEmpty()) o.put("from", from)
        if (to.isNotEmpty()) o.put("to", to)
        if (name.isNotEmpty()) o.put("name", name)
        if (text.isNotEmpty()) o.put("text", text)
        if (ts != 0L) o.put("ts", ts)
        if (callId.isNotEmpty()) o.put("callId", callId)
        if (key.isNotEmpty()) o.put("key", key)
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
                key = o.optString("key"),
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

        /**
         * Second datagram type: proves a device owns a phone number without
         * sending the number. Old Vyl builds ignore it (unknown type).
         */
        fun phonePacket(deviceId: String, salt: String, fullHash: String, shortHash: String): String =
            "VYL1|P|$deviceId|$salt|$fullHash|$shortHash"

        fun parsePhone(packet: String): PhoneAdvert? {
            val parts = packet.trim().split("|")
            if (parts.size != 6 || parts[0] != "VYL1" || parts[1] != "P") return null
            if (parts[2].isBlank() || parts[3].isBlank()) return null
            return PhoneAdvert(
                deviceId = parts[2],
                salt = parts[3],
                fullHash = parts[4],
                shortHash = parts[5],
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

data class PhoneAdvert(
    val deviceId: String,
    val salt: String,
    val fullHash: String,
    val shortHash: String,
)
