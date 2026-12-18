package com.vyl.app.core

/** Fixed local ports. No server, no internet account: two phones talk directly. */
object VylPorts {
    const val DISCOVERY = 47474
    const val TCP = 47475
    const val VOICE = 47476
}

enum class MsgStatus { SENDING, SENT, DELIVERED, FAILED }

data class Peer(
    val id: String,
    val name: String,
    val ip: String,
    val voicePort: Int = VylPorts.VOICE,
    val lastSeenAt: Long = 0L,
    val transport: String = "lan", // "lan" | "wifidirect"
    val connected: Boolean = false,
) {
    val isOnline: Boolean get() = connected
}

data class ChatMessage(
    val id: String,
    val peerId: String,
    val incoming: Boolean,
    val text: String,
    val ts: Long,
    val status: MsgStatus,
)

/**
 * A person the user can message. Device contacts and manually entered
 * numbers share this shape; [deviceId] is filled in when a nearby Vyl
 * device proves it owns the number.
 */
data class Contact(
    val number: String,          // digits only, primary key
    val name: String,
    val deviceId: String? = null,
    val source: String = "manual", // "device" | "manual"
)

sealed interface CallState {
    data object Idle : CallState
    data class Incoming(val peerId: String, val peerName: String, val callId: String) : CallState
    data class Outgoing(val peerId: String, val peerName: String, val callId: String) : CallState
    data class Active(
        val peerId: String,
        val peerName: String,
        val callId: String,
        val startedAt: Long,
    ) : CallState
}

data class WifiDirectPeerInfo(
    val name: String,
    val address: String,
    val status: Int,
)
