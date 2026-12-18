package com.vyl.app.core

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.pm.PackageManager
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Wi-Fi Direct transport for when there is no router at all: two phones form
 * their own group, then chat/voice run over the same TCP/UDP engine above.
 * Requires the NEARBY_WIFI_DEVICES (Android 13+) or location (older Android)
 * permission, which the UI requests before discovery.
 */
class WifiDirectManager(
    private val context: Context,
    private val engine: VylEngine,
) {
    private val manager: WifiP2pManager? =
        context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private val channel: WifiP2pManager.Channel? = manager?.initialize(context, context.mainLooper, null)

    private val _peers = MutableStateFlow<List<WifiDirectPeerInfo>>(emptyList())
    val peers: StateFlow<List<WifiDirectPeerInfo>> = _peers.asStateFlow()

    private val _connecting = MutableStateFlow(false)
    val connecting: StateFlow<Boolean> = _connecting.asStateFlow()

    @Volatile private var ownAddress: String = ""
    private var registered = false


    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val enabled = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1) ==
                        WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    engine.setWifiDirectActive(false)
                    if (!enabled) _peers.value = emptyList()
                }
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> requestedPeers()
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> onConnectionChanged(intent)
                WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION -> {
                    val device = intent.getParcelableExtra<WifiP2pDevice>(
                        WifiP2pManager.EXTRA_WIFI_P2P_DEVICE
                    )
                    ownAddress = device?.deviceAddress.orEmpty()
                }
            }
        }
    }

    fun start() {
        if (registered || manager == null || channel == null) return
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(receiver, filter)
            }
            registered = true
        } catch (_: Exception) { }
    }

    fun stop() {
        if (registered) {
            runCatching { context.unregisterReceiver(receiver) }
            registered = false
        }
        val m = manager ?: return
        val ch = channel ?: return
        runCatching {
            m.stopPeerDiscovery(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { }
                override fun onFailure(reason: Int) { }
            })
        }
        runCatching { m.removeGroup(ch, null) }
        engine.setWifiDirectActive(false)
        _peers.value = emptyList()
    }

    /** Starts discovery. Returns false when Wi-Fi Direct is unavailable on this device. */
    fun discover(): Boolean {
        val m = manager ?: return false
        val ch = channel ?: return false
        val wifiPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (ContextCompat.checkSelfPermission(context, wifiPerm) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        engine.setWifiDirectActive(true)
        start()
        var ok = false
        try {
            m.discoverPeers(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { ok = true }
                override fun onFailure(reason: Int) { ok = false }
            })
        } catch (_: Exception) {
            ok = false
        }
        return ok
    }

    fun connect(info: WifiDirectPeerInfo) {
        val m = manager ?: return
        val ch = channel ?: return
        _connecting.value = true
        val wifiPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (ContextCompat.checkSelfPermission(context, wifiPerm) != PackageManager.PERMISSION_GRANTED) {
            _connecting.value = false
            return
        }
        val config = WifiP2pConfig().apply {
            deviceAddress = info.address
            wps = WpsInfo().apply { setup = WpsInfo.PBC }
            groupOwnerIntent = 7
        }
        try {
            m.connect(ch, config, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { engine.setWifiDirectActive(true) }
                override fun onFailure(reason: Int) { _connecting.value = false }
            })
        } catch (_: Exception) {
            _connecting.value = false
        }
    }

    private fun requestedPeers() {
        val m = manager ?: return
        val ch = channel ?: return
        val wifiPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (ContextCompat.checkSelfPermission(context, wifiPerm) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        try {
            m.requestPeers(ch, object : WifiP2pManager.PeerListListener {
                override fun onPeersAvailable(peerList: android.net.wifi.p2p.WifiP2pDeviceList) {
                    _peers.value = peerList.deviceList
                        .filter { it.deviceAddress != ownAddress }
                        .map {
                            WifiDirectPeerInfo(
                                it.deviceName ?: "Vyl device",
                                it.deviceAddress,
                                it.status,
                            )
                        }
                }
            })
        } catch (_: Exception) { }
    }

    private fun onConnectionChanged(intent: Intent) {
        val m = manager ?: return
        val ch = channel ?: return
        val networkInfo = intent.getParcelableExtra<android.net.NetworkInfo>(
            WifiP2pManager.EXTRA_NETWORK_INFO
        )
        if (networkInfo?.isConnected != true) {
            _connecting.value = false
            engine.setWifiDirectActive(false)
            return
        }
        try {
            m.requestConnectionInfo(ch, object : WifiP2pManager.ConnectionInfoListener {
                override fun onConnectionInfoAvailable(info: android.net.wifi.p2p.WifiP2pInfo?) {
                    if (info?.groupFormed == true) {
                        engine.setWifiDirectActive(true)
                        _connecting.value = false
                        if (!info.isGroupOwner) {
                            info.groupOwnerAddress?.hostAddress?.let { ip ->
                                engine.connectToWifiDirectHost(ip)
                            }
                        }
                        // If we are the group owner the other phone connects to our
                        // TCP server; its hello registers it as a peer automatically.
                    }
                }
            })
        } catch (_: Exception) { }
    }
}
