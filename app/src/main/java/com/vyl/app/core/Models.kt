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
