package com.vyl.app.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.net.wifi.WifiManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPair
import java.util.Locale
import java.util.PriorityQueue
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

/**
 * Offline engine.
 *
 * Discovery: UDP broadcast on every local interface (no internet, no account).
 * Chat + call signalling: persistent TCP connection per peer, AES-GCM sealed
 * after an ECDH hello handshake.
 * Voice: 16 kHz mono PCM16 over UDP with sequence numbers, a jitter buffer and
 * direction-specific encryption keys.
 *
 * Everything runs while the app is open; there is deliberately no server.
 */
class VylEngine(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("vyl_identity", Context.MODE_PRIVATE)
    private val store = Store(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val deviceId: String = prefs.getString("device_id", null) ?: UUID.randomUUID().toString()
        .also { prefs.edit().putString("device_id", it).apply() }

    var displayName: String = prefs.getString("display_name", "").orEmpty()
        private set

    private val identity: KeyPair = loadIdentity()
    val identityPublicKey: String = SecureChannel.encodePublicKey(identity.public)

    private val _phoneNumber = MutableStateFlow(prefs.getString("phone_number", "").orEmpty())
    val phoneNumber: StateFlow<String> = _phoneNumber.asStateFlow()

    private val phoneSalt: String = prefs.getString("phone_salt", null)
        ?: PhoneNumbers.newSalt().also { prefs.edit().putString("phone_salt", it).apply() }

    private val _peers = MutableStateFlow<Map<String, Peer>>(
        store.loadPeers().associateBy { it.id }
    )
    val peers: StateFlow<Map<String, Peer>> = _peers.asStateFlow()

    private val _contacts = MutableStateFlow(store.loadContacts())
    val contacts: StateFlow<List<Contact>> = _contacts.asStateFlow()

    private val _messages = MutableStateFlow(store.loadMessages())
    val messages: StateFlow<Map<String, List<ChatMessage>>> = _messages.asStateFlow()

    private val _callState = MutableStateFlow<CallState>(CallState.Idle)
    val callState: StateFlow<CallState> = _callState.asStateFlow()

    private val _muted = MutableStateFlow(false)
    val muted: StateFlow<Boolean> = _muted.asStateFlow()

    private val _speaker = MutableStateFlow(false)
    val speaker: StateFlow<Boolean> = _speaker.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    /** One-shot, human-readable events for snackbars (kept in English; UI maps the common ones). */
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val started = AtomicBoolean(false)
    private val connections = ConcurrentHashMap<String, Conn>()
    @Volatile private var wifiDirectActive = false

    private var multicastLock: WifiManager.MulticastLock? = null

    // Per-peer session material, derived during the hello handshake.
    private val voiceTxKeys = ConcurrentHashMap<String, ByteArray>()
    private val voiceRxKeys = ConcurrentHashMap<String, ByteArray>()
    private val hashCache = ConcurrentHashMap<String, String>()
    private val lastMatchAt = ConcurrentHashMap<String, Long>()
    private var warnedPlaintext = false

    // Voice state
    private var captureJob: Job? = null
    private var playJob: Job? = null
    private var receiveJob: Job? = null
    private var recorder: AudioRecord? = null
    private var track: AudioTrack? = null
    private var txSocket: DatagramSocket? = null
    private var rxSocket: DatagramSocket? = null
    private val jitterLock = Object()
    private val jitterQueue = PriorityQueue<AudioFrame>(compareBy { it.seq })

    private var vibrator: Vibrator? = null
    private var callTimerJob: Job? = null

    private class Conn(
        val socket: Socket,
        val reader: BufferedReader,
        val writer: BufferedWriter,
        @Volatile var deviceId: String = "",
        @Volatile var chatKey: ByteArray? = null,
        val ready: CompletableDeferred<Unit> = CompletableDeferred(),
        @Volatile var helloDone: Boolean = false,
    )

    private data class AudioFrame(val seq: Long, val data: ByteArray)

    init {
        if (displayName.isBlank()) {
            displayName = defaultDeviceName()
        }
    }

    fun saveDisplayName(name: String) {
        displayName = name.trim().ifBlank { defaultDeviceName() }
        prefs.edit().putString("display_name", displayName).apply()
    }

    fun savePhoneNumber(raw: String) {
        val digits = PhoneNumbers.digits(raw)
        _phoneNumber.value = digits
        prefs.edit().putString("phone_number", digits).apply()
        scanNow()
    }

    val hasChosenName: Boolean get() = prefs.getString("display_name", null) != null

    private fun defaultDeviceName() =
        Build.MODEL?.takeIf { it.isNotBlank() } ?: "Vyl user"

    // ------------------------------------------------------------------ start

    fun start() {
        if (!started.compareAndSet(false, true)) return
        _scanning.value = true
        acquireMulticastLock()
        scope.launch { serverLoop() }
        scope.launch { discoveryReceiverLoop() }
        scope.launch { discoverySenderLoop() }
        scope.launch { pruneLoop() }
    }

    fun stop() {
        started.set(false)
        _scanning.value = false
        stopVoice()
        stopRinging()
        connections.values.forEach { runCatching { it.socket.close() } }
        connections.clear()
        runCatching { multicastLock?.release() }
        scope.cancel()
    }

    /** Manual rescan: emit a discovery burst and (from UI) Wi-Fi Direct discovery. */
    fun scanNow() {
        scope.launch { sendDiscoveryBurst(times = 3) }
    }

    fun setWifiDirectActive(active: Boolean) {
        wifiDirectActive = active
    }

    fun connectToWifiDirectHost(ip: String) {
        scope.launch {
            try {
                val socket = Socket()
                socket.connect(InetSocketAddress(ip, VylPorts.TCP), 6_000)
                val conn = newConn(socket)
                sendLine(conn, hello())
                launchReader(conn)
                scope.launch { sendDiscoveryBurst(times = 2) }
            } catch (e: Exception) {
                _events.tryEmit("Could not connect over Wi-Fi Direct: ${e.message ?: "error"}")
            }
        }
    }

    // ------------------------------------------------------------- identity

    private fun loadIdentity(): KeyPair {
        val priv = prefs.getString("identity_private", null)
        val pub = prefs.getString("identity_public", null)
        if (priv != null && pub != null) {
            try {
                val privateKey = java.security.KeyFactory.getInstance("EC").generatePrivate(
                    java.security.spec.PKCS8EncodedKeySpec(java.util.Base64.getDecoder().decode(priv))
                )
                val publicKey = SecureChannel.decodePublicKey(pub)
                return KeyPair(publicKey, privateKey)
            } catch (_: Exception) {
                // Fall through and generate a fresh identity.
            }
        }
        val pair = SecureChannel.newKeyPair()
        prefs.edit()
            .putString("identity_private", java.util.Base64.getEncoder().encodeToString(pair.private.encoded))
            .putString("identity_public", SecureChannel.encodePublicKey(pair.public))
            .apply()
        return pair
    }

    /**
     * Trust on first use: the first key seen for a device is pinned. A later
     * mismatch means either a reinstall or an impersonation, so refuse it.
     */
    private fun verifyPeerKey(peerId: String, key: String): Boolean {
        val stored = prefs.getString("peer_key_$peerId", null)
        if (stored == null) {
            prefs.edit().putString("peer_key_$peerId", key).apply()
            return true
        }
        return stored == key
    }

    fun resetTrustedDevices() {
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith("peer_key_") }.forEach { editor.remove(it) }
        editor.apply()
        _events.tryEmit("Trusted devices cleared")
    }

    // -------------------------------------------------------------- discovery

    private fun acquireMulticastLock() {
        try {
            val wm = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            multicastLock = wm.createMulticastLock("vyl-discovery").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) { /* discovery still works without the lock on most routers */ }
    }

    private fun discoverySenderLoop() {
        while (started.get()) {
            runCatching { sendDiscoveryBurst(times = 1) }
            Thread.sleep(2_000)
        }
    }

    private fun sendDiscoveryBurst(times: Int) {
        val dataPacket = WireMessage.discoveryPacket(deviceId, displayName, VylPorts.TCP, VylPorts.VOICE)
            .toByteArray(Charsets.UTF_8)
        val number = _phoneNumber.value
        val phonePacket = if (number.isNotBlank()) {
            WireMessage.phonePacket(
                deviceId = deviceId,
                salt = phoneSalt,
                fullHash = PhoneNumbers.fullHash(phoneSalt, number),
                shortHash = PhoneNumbers.shortHash(phoneSalt, number),
            ).toByteArray(Charsets.UTF_8)
        } else {
            null
        }
        val targets = broadcastAddresses()
        if (targets.isEmpty()) return
        val socket = DatagramSocket().apply { broadcast = true }
        try {
            repeat(times) {
                targets.forEach { target ->
                    runCatching {
                        socket.send(DatagramPacket(dataPacket, dataPacket.size, target, VylPorts.DISCOVERY))
                        if (phonePacket != null) {
                            socket.send(DatagramPacket(phonePacket, phonePacket.size, target, VylPorts.DISCOVERY))
                        }
                    }
                }
                Thread.sleep(120)
            }
        } finally {
            socket.close()
        }
    }

    /**
     * Every IPv4 broadcast address on the device: Wi-Fi, hotspot, Wi-Fi Direct
     * (p2p0) and Ethernet. The old code only asked Wi-Fi dhcpInfo, which is
     * wrong or zero when there is no router, so a Wi-Fi Direct-only link could
     * never discover the other phone.
     */
    private fun broadcastAddresses(): List<InetAddress> {
        val out = mutableListOf<InetAddress>()
        try {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().forEach { nif ->
                try {
                    if (!nif.isUp || nif.isLoopback) return@forEach
                    for (ia in nif.interfaceAddresses) {
                        val broadcast = ia.broadcast ?: continue
                        if (ia.address.address.size == 4) out += broadcast
                    }
                } catch (_: Exception) { /* interface went away */ }
            }
        } catch (_: Exception) { /* no interfaces readable */ }
        if (out.isEmpty()) {
            try {
                val wm = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                @Suppress("DEPRECATION")
                val dhcp = wm.dhcpInfo
                if (dhcp != null && dhcp.ipAddress != 0 && dhcp.netmask != 0) {
                    val ip = dhcp.ipAddress
                    val mask = dhcp.netmask
                    val broadcast = ip or mask.inv()
                    out += InetAddress.getByName(
                        String.format(
                            Locale.US, "%d.%d.%d.%d",
                            broadcast and 0xFF, (broadcast shr 8) and 0xFF,
                            (broadcast shr 16) and 0xFF, (broadcast shr 24) and 0xFF,
                        )
                    )
                }
            } catch (_: Exception) { }
        }
        if (out.isEmpty()) {
            runCatching { out += InetAddress.getByName("255.255.255.255") }
        }
        return out.distinct()
    }

    private fun discoveryReceiverLoop() {
        val socket = DatagramSocket(null).apply {
            reuseAddress = true
            broadcast = true
            bind(InetSocketAddress(VylPorts.DISCOVERY))
        }
        val buf = ByteArray(1024)
        while (started.get()) {
            try {
                val packet = DatagramPacket(buf, buf.size)
                socket.receive(packet)
                val text = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                val ip = packet.address.hostAddress ?: continue

                WireMessage.parseDiscovery(text)?.let { advert ->
                    if (advert.deviceId == deviceId) return@let
                    upsertPeer(
                        Peer(
                            id = advert.deviceId,
                            name = advert.name,
                            ip = ip,
                            voicePort = advert.voicePort,
                            lastSeenAt = System.currentTimeMillis(),
                            transport = if (wifiDirectActive) "wifidirect" else "lan",
                            connected = connections.containsKey(advert.deviceId),
                        )
                    )
                }

                WireMessage.parsePhone(text)?.let { advert ->
                    if (advert.deviceId != deviceId) {
                        scope.launch(Dispatchers.Default) { matchPhoneAdvert(advert) }
                    }
                }
            } catch (e: Exception) {
                if (started.get()) Thread.sleep(200) else break
            }
        }
        socket.close()
    }

    /**
     * Compares the advertised number hashes with every known contact number.
     * We only ever learn "device X belongs to contact Y"; the number stays local.
     */
    private fun matchPhoneAdvert(advert: PhoneAdvert) {
        // Every advert arrives every 2 s; hashing a whole address book is
        // expensive, so one attempt per device per 10 s is plenty.
        val now = System.currentTimeMillis()
        val last = lastMatchAt[advert.deviceId] ?: 0L
        if (now - last < 10_000) return
        lastMatchAt[advert.deviceId] = now
        val contacts = _contacts.value
        if (contacts.isEmpty()) return
        var changed = false
        contacts.forEach { contact ->
            if (contact.deviceId == advert.deviceId) return@forEach
            val full = cachedHash(advert.salt, contact.number, short = false)
            val short = cachedHash(advert.salt, contact.number, short = true)
            val matches = (full.isNotEmpty() && full == advert.fullHash) ||
                (short.isNotEmpty() && short == advert.shortHash)
            if (matches) {
                store.setContactDevice(contact.number, advert.deviceId)
                changed = true
            }
        }
        if (changed) refreshContacts()
    }

    private fun cachedHash(salt: String, number: String, short: Boolean): String {
        val key = "$salt|$number|$short"
        return hashCache.getOrPut(key) {
            if (short) PhoneNumbers.shortHash(salt, number) else PhoneNumbers.fullHash(salt, number)
        }.also {
            if (hashCache.size > 4_000) hashCache.clear()
        }
    }

    private fun pruneLoop() {
        while (started.get()) {
            val now = System.currentTimeMillis()
            _peers.value = _peers.value.mapValues { (_, peer) ->
                if (peer.transport == "lan" && now - peer.lastSeenAt > 15_000 && peer.connected) {
                    peer.copy(connected = false).also { store.upsertPeer(it) }
                } else peer
            }
            Thread.sleep(2_000)
        }
    }

    private fun upsertPeer(peer: Peer) {
        _peers.value = _peers.value + (peer.id to peer)
        store.upsertPeer(peer)
    }

    // --------------------------------------------------------------- contacts

    fun refreshContacts() {
        _contacts.value = store.loadContacts()
    }

    /** Called by the UI after READ_CONTACTS is granted. */
    fun syncDeviceContacts(entries: List<Pair<String, String>>) {
        scope.launch {
            entries.forEach { (name, rawNumber) ->
                val digits = PhoneNumbers.digits(rawNumber)
                if (digits.length >= 7 && name.isNotBlank()) {
                    store.upsertDeviceContact(digits, name.trim())
                }
            }
            val known = entries.mapNotNull { PhoneNumbers.digits(it.second).takeIf { d -> d.length >= 7 } }.toSet()
            store.loadContacts()
                .filter { it.source == "device" && it.number !in known }
                .forEach { store.deleteContact(it.number) }
            refreshContacts()
        }
    }

    fun addContact(name: String, rawNumber: String): Boolean {
        val digits = PhoneNumbers.digits(rawNumber)
        if (digits.length < 5) return false
        val label = name.trim().ifBlank { digits }
        store.upsertContact(Contact(digits, label, null, "manual"))
        refreshContacts()
        scanNow()
        return true
    }

    fun deleteContact(number: String) {
        store.deleteContact(number)
        refreshContacts()
    }

    // ------------------------------------------------------------------- TCP

    private fun hello() = WireMessage(
        type = "hello",
        from = deviceId,
        name = displayName,
        ts = System.currentTimeMillis(),
        key = identityPublicKey,
    )

    private fun newConn(socket: Socket): Conn = Conn(
        socket = socket,
        reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8)),
        writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)),
    )

    private fun serverLoop() {
        val server = ServerSocket(VylPorts.TCP)
        while (started.get()) {
            try {
                val socket = server.accept()
                val conn = newConn(socket)
                // Both sides greet immediately; no reply logic, no hello loop.
                runCatching { sendLine(conn, hello()) }
                launchReader(conn)
            } catch (e: Exception) {
                if (started.get()) Thread.sleep(200) else break
            }
        }
        runCatching { server.close() }
    }

    private fun launchReader(conn: Conn) {
        scope.launch { readLoop(conn) }
    }

    private fun readLoop(conn: Conn) {
        val remoteIp = conn.socket.inetAddress?.hostAddress.orEmpty()
        try {
            while (started.get() && !conn.socket.isClosed) {
                val line = conn.reader.readLine() ?: break
                val plain = if (line.startsWith(SecureChannel.SEALED_PREFIX)) {
                    val key = conn.chatKey ?: continue
                    val opened = SecureChannel.open(key, line.removePrefix(SecureChannel.SEALED_PREFIX))
                        ?: continue
                    String(opened, Charsets.UTF_8)
                } else {
                    line
                }
                val msg = WireMessage.fromJson(plain) ?: continue
                handleWire(msg, conn, remoteIp)
            }
        } catch (_: Exception) { /* peer went away */ } finally {
            conn.deviceId.takeIf { it.isNotEmpty() }?.let { id ->
                if (connections[id] === conn) connections.remove(id)
                _peers.value[id]?.let { peer ->
                    if (!connections.containsKey(id)) {
                        upsertPeer(peer.copy(connected = false))
                    }
                }
                val active = _callState.value
                val callPeer = when (active) {
                    is CallState.Incoming -> active.peerId
                    is CallState.Outgoing -> active.peerId
                    is CallState.Active -> active.peerId
                    CallState.Idle -> null
                }
                if (callPeer == id) {
                    stopVoice()
                    stopRinging()
                    _callState.value = CallState.Idle
                    scope.launch { _events.emit("Call ended") }
                }
            }
            runCatching { conn.socket.close() }
            conn.ready.complete(Unit)
        }
    }

    private fun sendLine(conn: Conn, msg: WireMessage) {
        synchronized(conn) {
            val json = msg.toJson()
            val line = conn.chatKey?.let { key ->
                SecureChannel.SEALED_PREFIX +
                    SecureChannel.seal(key, json.toByteArray(Charsets.UTF_8))
            } ?: json
            conn.writer.write(line)
            conn.writer.newLine()
            conn.writer.flush()
        }
    }

    private suspend fun ensureConn(peer: Peer): Conn {
        connections[peer.id]?.takeIf { !it.socket.isClosed }?.let { return it }
        return withContext(Dispatchers.IO) {
            connections[peer.id]?.takeIf { !it.socket.isClosed }?.let { return@withContext it }
            val socket = Socket()
            socket.connect(InetSocketAddress(peer.ip, VylPorts.TCP), 5_000)
            val conn = newConn(socket)
            conn.deviceId = peer.id
            connections[peer.id] = conn
            launchReader(conn)
            sendLine(conn, hello())
            // Wait for the peer's hello so the session key exists before the
            // first real message. Old Vyl builds never answer: fall back to
            // plaintext instead of failing the send.
            val handshaken = withTimeoutOrNull(2_000) { conn.ready.await() } != null &&
                conn.chatKey != null
            if (!handshaken && !warnedPlaintext) {
                warnedPlaintext = true
                _events.emit("This person is on an older Vyl: messages are not encrypted")
            }
            upsertPeer(peer.copy(connected = true, lastSeenAt = System.currentTimeMillis()))
            conn
        }
    }

    private fun handleWire(msg: WireMessage, conn: Conn, remoteIp: String) {
        when (msg.type) {
            "hello" -> {
                if (msg.from.isBlank() || msg.from == deviceId) return
                if (conn.helloDone && conn.deviceId == msg.from) return
                if (msg.key.isNotEmpty() && !verifyPeerKey(msg.from, msg.key)) {
                    _events.tryEmit("Blocked ${msg.name.ifBlank { "a device" }}: its security key changed")
                    runCatching { conn.socket.close() }
                    return
                }
                conn.deviceId = msg.from
                conn.helloDone = true
                if (msg.key.isNotEmpty()) {
                    try {
                        val peerPublic = SecureChannel.decodePublicKey(msg.key)
                        val secret = SecureChannel.sharedSecret(identity.private, peerPublic)
                        val pair = listOf(deviceId, msg.from).sorted().joinToString("|")
                        conn.chatKey = SecureChannel.deriveKey(secret, "vyl-chat-v1|$pair")
                        voiceTxKeys[msg.from] = SecureChannel.deriveKey(secret, "vyl-voice-v1|$deviceId>${msg.from}")
                        voiceRxKeys[msg.from] = SecureChannel.deriveKey(secret, "vyl-voice-v1|${msg.from}>$deviceId")
                    } catch (_: Exception) {
                        // Keep the connection usable in plaintext rather than crashing.
                    }
                }
                connections[msg.from] = conn
                conn.ready.complete(Unit)
                val existing = _peers.value[msg.from]
                upsertPeer(
                    Peer(
                        id = msg.from,
                        name = msg.name.ifBlank { existing?.name ?: "Vyl user" },
                        ip = remoteIp.ifBlank { existing?.ip.orEmpty() },
                        voicePort = existing?.voicePort ?: VylPorts.VOICE,
                        lastSeenAt = System.currentTimeMillis(),
                        transport = if (wifiDirectActive) "wifidirect" else existing?.transport ?: "lan",
                        connected = true,
                    )
                )
                retryFailed(msg.from)
            }

            "msg" -> {
                if (msg.from.isBlank() || msg.from == deviceId) return
                val incoming = ChatMessage(
                    id = msg.mid.ifBlank { UUID.randomUUID().toString() },
                    peerId = msg.from,
                    incoming = true,
                    text = msg.text,
                    ts = if (msg.ts > 0) msg.ts else System.currentTimeMillis(),
                    status = MsgStatus.DELIVERED,
                )
                store.insertMessage(incoming)
                _messages.value = store.loadMessages()
                runCatching {
                    sendLine(conn, WireMessage(type = "ack", mid = incoming.id, from = deviceId, to = msg.from))
                }
            }

            "ack" -> {
                store.updateMessageStatus(msg.mid, MsgStatus.DELIVERED)
                _messages.value = store.loadMessages()
            }

            "call_invite" -> onCallInvite(msg, conn)

            "call_accept" -> {
                val state = _callState.value
                if (state is CallState.Outgoing && state.callId == msg.callId) {
                    stopRinging()
                    _callState.value = CallState.Active(state.peerId, state.peerName, state.callId, System.currentTimeMillis())
                    _peers.value[state.peerId]?.let { startVoice(it) }
                }
            }

            "call_reject" -> {
                val state = _callState.value
                if (state is CallState.Outgoing && state.callId == msg.callId) {
                    stopRinging()
                    _callState.value = CallState.Idle
                    scope.launch { _events.emit("Call declined") }
                }
            }

            "call_end" -> {
                val state = _callState.value
                val peerId = when (state) {
                    is CallState.Incoming -> state.peerId
                    is CallState.Outgoing -> state.peerId
                    is CallState.Active -> state.peerId
                    else -> msg.from
                }
                if (peerId == msg.from || state is CallState.Active) {
                    stopVoice()
                    stopRinging()
                    _callState.value = CallState.Idle
                    scope.launch { _events.emit("Call ended") }
                }
            }

            "ping" -> runCatching {
                sendLine(conn, WireMessage(type = "ack", mid = msg.mid, from = deviceId, to = msg.from))
            }
        }
    }

    // ------------------------------------------------------------------- chat

    fun sendChat(peerId: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val peer = _peers.value[peerId] ?: run {
            scope.launch { _events.emit("Peer not found") }
            return
        }
        val msg = ChatMessage(
            id = UUID.randomUUID().toString(),
            peerId = peerId,
            incoming = false,
            text = trimmed,
            ts = System.currentTimeMillis(),
            status = MsgStatus.SENDING,
        )
        store.insertMessage(msg)
        _messages.value = store.loadMessages()
        scope.launch { deliver(msg, peer) }
    }

    private suspend fun deliver(msg: ChatMessage, peer: Peer) {
        try {
            val conn = ensureConn(peer)
            sendLine(
                conn,
                WireMessage(
                    type = "msg", mid = msg.id, from = deviceId, to = peer.id,
                    name = displayName, text = msg.text, ts = msg.ts,
                ),
            )
            store.updateMessageStatus(msg.id, MsgStatus.SENT)
            _messages.value = store.loadMessages()
        } catch (_: Exception) {
            store.updateMessageStatus(msg.id, MsgStatus.FAILED)
            _messages.value = store.loadMessages()
        }
    }

    private fun retryFailed(peerId: String) {
        val peer = _peers.value[peerId] ?: return
        store.failedMessages(peerId).forEach { failed ->
            scope.launch {
                store.updateMessageStatus(failed.id, MsgStatus.SENDING)
                _messages.value = store.loadMessages()
                deliver(failed, peer)
            }
        }
    }

    // ------------------------------------------------------------------- calls

    fun initiateCall(peerId: String) {
        val peer = _peers.value[peerId] ?: return
        if (_callState.value != CallState.Idle) return
        val callId = UUID.randomUUID().toString()
        _callState.value = CallState.Outgoing(peer.id, peer.name, callId)
        startCallTimeout(callId, incoming = false)
        scope.launch {
            try {
                val conn = ensureConn(peer)
                sendLine(
                    conn,
                    WireMessage(type = "call_invite", callId = callId, from = deviceId, name = displayName),
                )
            } catch (_: Exception) {
                stopRinging()
                _callState.value = CallState.Idle
                _events.emit("Could not reach ${peer.name}")
            }
        }
    }

    fun acceptCall() {
        val state = _callState.value as? CallState.Incoming ?: return
        stopRinging()
        _callState.value = CallState.Active(state.peerId, state.peerName, state.callId, System.currentTimeMillis())
        _peers.value[state.peerId]?.let { peer ->
            scope.launch {
                connections[state.peerId]?.let { conn ->
                    runCatching {
                        sendLine(conn, WireMessage(type = "call_accept", callId = state.callId, from = deviceId))
                    }
                }
                startVoice(peer)
            }
        }
    }

    fun declineCall() {
        val state = _callState.value as? CallState.Incoming ?: return
        stopRinging()
        _callState.value = CallState.Idle
        connections[state.peerId]?.let { conn ->
            runCatching { sendLine(conn, WireMessage(type = "call_reject", callId = state.callId, from = deviceId)) }
        }
    }

    fun endCall() {
        val state = _callState.value
        val (peerId, callId) = when (state) {
            is CallState.Incoming -> state.peerId to state.callId
            is CallState.Outgoing -> state.peerId to state.callId
            is CallState.Active -> state.peerId to state.callId
            is CallState.Idle -> return
        }
        connections[peerId]?.let { conn ->
            runCatching { sendLine(conn, WireMessage(type = "call_end", callId = callId, from = deviceId)) }
        }
        stopVoice()
        stopRinging()
        _callState.value = CallState.Idle
    }

    fun setMuted(value: Boolean) { _muted.value = value }

    fun setSpeaker(value: Boolean) {
        _speaker.value = value
        applyAudioRoute(speakerOn = value)
    }

    private fun onCallInvite(msg: WireMessage, conn: Conn) {
        val peerId = msg.from
        if (peerId.isBlank()) return
        if (_callState.value != CallState.Idle) {
            runCatching {
                sendLine(conn, WireMessage(type = "call_reject", callId = msg.callId, from = deviceId))
            }
            return
        }
        val peer = _peers.value[peerId]
        _callState.value = CallState.Incoming(peerId, msg.name.ifBlank { peer?.name ?: "Vyl user" }, msg.callId)
        vibrateForCall()
        startCallTimeout(msg.callId, incoming = true)
    }

    /** Stops a call that is never answered so it cannot ring (or vibrate) forever. */
    private fun startCallTimeout(callId: String, incoming: Boolean) {
        callTimerJob?.cancel()
        callTimerJob = scope.launch {
            delay(if (incoming) 45_000 else 60_000)
            val state = _callState.value
            val stillSame = when (state) {
                is CallState.Incoming -> incoming && state.callId == callId
                is CallState.Outgoing -> !incoming && state.callId == callId
                else -> false
            }
            if (stillSame) {
                if (incoming) {
                    declineCall()
                } else {
                    endCall()
                    _events.emit("Call ended")
                }
            }
        }
    }

    private fun vibrateForCall() {
        stopRinging()
        try {
            val v: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (v != null && v.hasVibrator()) {
                vibrator = v
                v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 350, 250, 350), 0))
            }
        } catch (_: Exception) { }
    }

    /** Cancels the repeating incoming-call vibration. Must run on every call exit path. */
    private fun stopRinging() {
        runCatching { vibrator?.cancel() }
        vibrator = null
        callTimerJob?.cancel()
        callTimerJob = null
    }

    // ------------------------------------------------------------------ voice

    private fun applyAudioRoute(speakerOn: Boolean) {
        try {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = speakerOn
        } catch (_: Exception) { }
    }

    private fun startVoice(peer: Peer) {
        if (ContextCompat.checkSelfPermission(
                appContext, Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            scope.launch { _events.emit("Microphone permission needed") }
            return
        }
        stopVoice()
        _muted.value = false
        applyAudioRoute(speakerOn = _speaker.value)

        val sampleRate = 16_000
        val frameSamples = 320 // 20 ms frames
        val minBuffer = max(
            AudioRecord.getMinBufferSize(
                sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            ),
            frameSamples * 2,
        )
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuffer * 2,
            )
        } catch (_: Exception) {
            scope.launch { _events.emit("Microphone unavailable") }
            return
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { rec.release() }
            scope.launch { _events.emit("Microphone unavailable") }
            return
        }
        recorder = rec

        val playback = try {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            AudioTrack(
                attributes,
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
                minBuffer * 2,
                AudioTrack.MODE_STREAM,
                AudioManager.AUDIO_SESSION_ID_GENERATE,
            )
        } catch (_: Exception) {
            null
        }
        track = playback
        playback?.play()

        val txKey = voiceTxKeys[peer.id]
        val rxKey = voiceRxKeys[peer.id]

        val tx = DatagramSocket()
        txSocket = tx
        val rx = DatagramSocket(null).apply {
            reuseAddress = true
            bind(InetSocketAddress(VylPorts.VOICE))
        }
        rxSocket = rx
        synchronized(jitterLock) { jitterQueue.clear() }

        // Receive -> decrypt -> jitter buffer
        receiveJob = scope.launch {
            val buf = ByteArray(8 + frameSamples * 2 + 32)
            while (isActive) {
                try {
                    val packet = DatagramPacket(buf, buf.size)
                    rx.receive(packet)
                    if (packet.length <= 8) continue
                    val header = ByteBuffer.wrap(packet.data, packet.offset, 8).order(ByteOrder.BIG_ENDIAN)
                    val seq = header.long
                    val sealed = packet.data.copyOfRange(packet.offset + 8, packet.offset + packet.length)
                    val data = if (rxKey != null) SecureChannel.openFrame(rxKey, seq, sealed) else sealed
                    if (data != null) {
                        synchronized(jitterLock) { jitterQueue.add(AudioFrame(seq, data)) }
                    }
                } catch (_: Exception) {
                    if (!isActive) break
                }
            }
        }

        // Playback with loss concealment (skip ahead when packets are missing)
        playJob = scope.launch(Dispatchers.Default) {
            var expected = -1L
            val silence = ByteArray(frameSamples * 2)
            while (isActive) {
                val frame: AudioFrame? = synchronized(jitterLock) {
                    val head = jitterQueue.peek()
                    when {
                        head == null -> null
                        expected == -1L -> { expected = head.seq; jitterQueue.poll() }
                        head.seq < expected -> { jitterQueue.poll(); null }
                        head.seq == expected -> { expected++; jitterQueue.poll() }
                        jitterQueue.size >= 4 || head.seq - expected > 10 -> { expected = head.seq + 1; jitterQueue.poll() }
                        else -> null
                    }
                }
                if (playback != null) {
                    if (frame != null) playback.write(frame.data, 0, frame.data.size)
                    else playback.write(silence, 0, silence.size)
                }
                delay(20)
            }
        }

        // Capture -> encrypt -> peer
        captureJob = scope.launch(Dispatchers.Default) {
            val shorts = ShortArray(frameSamples)
            val bytes = ByteArray(frameSamples * 2)
            var seq = 0L
            val destination = InetAddress.getByName(peer.ip)
            rec.startRecording()
            while (isActive) {
                val read = rec.read(shorts, 0, shorts.size)
                if (read <= 0) continue
                if (_muted.value) continue
                val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until read) buffer.putShort(i * 2, shorts[i])
                val pcm = bytes.copyOf(read * 2)
                val payload = if (txKey != null) SecureChannel.sealFrame(txKey, seq, pcm) else pcm
                val packetBytes = ByteArray(8 + payload.size)
                ByteBuffer.wrap(packetBytes).order(ByteOrder.BIG_ENDIAN).apply {
                    putLong(seq++)
                    put(payload)
                }
                try {
                    tx.send(DatagramPacket(packetBytes, packetBytes.size, destination, peer.voicePort))
                } catch (_: Exception) {
                    if (!isActive) break
                }
            }
            runCatching { rec.stop() }
        }
    }

    private fun stopVoice() {
        captureJob?.cancel(); captureJob = null
        playJob?.cancel(); playJob = null
        receiveJob?.cancel(); receiveJob = null
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        runCatching { track?.stop() }
        runCatching { track?.release() }
        track = null
        runCatching { txSocket?.close() }; txSocket = null
        runCatching { rxSocket?.close() }; rxSocket = null
        synchronized(jitterLock) { jitterQueue.clear() }
        try {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = false
            am.mode = AudioManager.MODE_NORMAL
        } catch (_: Exception) { }
    }
}
