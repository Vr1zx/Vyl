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
import androidx.core.content.ContextCompat
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.PriorityQueue
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

/**
 * Offline engine.
 *
 * Discovery: UDP broadcast on the local network (no internet, no account).
 * Chat + call signalling: persistent TCP connection per peer.
 * Voice: 16 kHz mono PCM16 over UDP with sequence numbers and a small jitter buffer.
 *
 * Everything runs while the app is open; there is deliberately no server and no tracking.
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

    private val _peers = MutableStateFlow<Map<String, Peer>>(
        store.loadPeers().associateBy { it.id }
    )
    val peers: StateFlow<Map<String, Peer>> = _peers.asStateFlow()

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

    private class Conn(
        val socket: Socket,
        val reader: BufferedReader,
        val writer: BufferedWriter,
        @Volatile var deviceId: String = "",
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
        val packet = WireMessage.discoveryPacket(deviceId, displayName, VylPorts.TCP, VylPorts.VOICE)
            .toByteArray(Charsets.UTF_8)
        val socket = DatagramSocket().apply { broadcast = true }
        try {
            val target = InetAddress.getByName(broadcastAddress())
            repeat(times) {
                socket.send(DatagramPacket(packet, packet.size, target, VylPorts.DISCOVERY))
                Thread.sleep(120)
            }
        } finally {
            socket.close()
        }
    }

    private fun broadcastAddress(): String {
        try {
            val wm = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val dhcp = wm.dhcpInfo ?: return "255.255.255.255"
            val ip = dhcp.ipAddress
            val mask = dhcp.netmask
            if (ip == 0 || mask == 0) return "255.255.255.255"
            val broadcast = ip or mask.inv()
            return String.format(
                Locale.US, "%d.%d.%d.%d",
                broadcast and 0xFF, (broadcast shr 8) and 0xFF,
                (broadcast shr 16) and 0xFF, (broadcast shr 24) and 0xFF,
            )
        } catch (_: Exception) {
            return "255.255.255.255"
        }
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
                val advert = WireMessage.parseDiscovery(text) ?: continue
                if (advert.deviceId == deviceId) continue
                val ip = packet.address.hostAddress ?: continue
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
            } catch (e: Exception) {
                if (started.get()) Thread.sleep(200) else break
            }
        }
        socket.close()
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

    // ------------------------------------------------------------------- TCP

    private fun hello() = WireMessage(
        type = "hello", from = deviceId, name = displayName, ts = System.currentTimeMillis(),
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
                val msg = WireMessage.fromJson(line) ?: continue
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
                if (active is CallState.Active && active.peerId == id) {
                    stopVoice()
                    _callState.value = CallState.Idle
                    scope.launch { _events.emit("Call ended") }
                }
            }
            runCatching { conn.socket.close() }
        }
    }

    private fun sendLine(conn: Conn, msg: WireMessage) {
        synchronized(conn) {
            conn.writer.write(msg.toJson())
            conn.writer.newLine()
            conn.writer.flush()
        }
    }

    private suspend fun ensureConn(peer: Peer): Conn {
        connections[peer.id]?.takeIf { !it.socket.isClosed }?.let { return it }
        return withContext(Dispatchers.IO) {
            val socket = Socket()
            socket.connect(InetSocketAddress(peer.ip, VylPorts.TCP), 5_000)
            val conn = newConn(socket)
            conn.deviceId = peer.id
            connections[peer.id] = conn
            launchReader(conn)
            sendLine(conn, hello())
            upsertPeer(peer.copy(connected = true, lastSeenAt = System.currentTimeMillis()))
            conn
        }
    }

    private fun handleWire(msg: WireMessage, conn: Conn, remoteIp: String) {
        when (msg.type) {
            "hello" -> {
                if (msg.from.isBlank() || msg.from == deviceId) return
                conn.deviceId = msg.from
                connections[msg.from] = conn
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
                    _callState.value = CallState.Active(state.peerId, state.peerName, state.callId, System.currentTimeMillis())
                    _peers.value[state.peerId]?.let { startVoice(it) }
                }
            }

            "call_reject" -> {
                val state = _callState.value
                if (state is CallState.Outgoing && state.callId == msg.callId) {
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
        scope.launch {
            try {
                val conn = ensureConn(peer)
                sendLine(
                    conn,
                    WireMessage(type = "call_invite", callId = callId, from = deviceId, name = displayName),
                )
            } catch (_: Exception) {
                _callState.value = CallState.Idle
                _events.emit("Could not reach ${peer.name}")
            }
        }
    }

    fun acceptCall() {
        val state = _callState.value as? CallState.Incoming ?: return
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
    }

    private fun vibrateForCall() {
        try {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 350, 250, 350), 0)
            )
        } catch (_: Exception) { }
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

        val tx = DatagramSocket()
        txSocket = tx
        val rx = DatagramSocket(null).apply {
            reuseAddress = true
            bind(InetSocketAddress(VylPorts.VOICE))
        }
        rxSocket = rx
        synchronized(jitterLock) { jitterQueue.clear() }

        // Receive -> jitter buffer
        receiveJob = scope.launch {
            val buf = ByteArray(12 + frameSamples * 2)
            while (isActive) {
                try {
                    val packet = DatagramPacket(buf, buf.size)
                    rx.receive(packet)
                    if (packet.length <= 12) continue
                    val header = ByteBuffer.wrap(packet.data, packet.offset, 12).order(ByteOrder.BIG_ENDIAN)
                    val seq = header.long
                    val data = packet.data.copyOfRange(packet.offset + 12, packet.offset + packet.length)
                    synchronized(jitterLock) { jitterQueue.add(AudioFrame(seq, data)) }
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

        // Capture -> peer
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
                val packetBytes = ByteArray(12 + read * 2)
                ByteBuffer.wrap(packetBytes).order(ByteOrder.BIG_ENDIAN).apply {
                    putLong(seq++)
                    put(bytes, 0, read * 2)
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
