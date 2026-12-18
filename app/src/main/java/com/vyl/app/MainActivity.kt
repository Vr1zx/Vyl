package com.vyl.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.vyl.app.core.CallState
import com.vyl.app.core.ChatMessage
import com.vyl.app.core.MsgStatus
import com.vyl.app.core.Peer
import com.vyl.app.core.VylEngine
import com.vyl.app.core.WifiDirectManager
import com.vyl.app.core.WifiDirectPeerInfo
import com.vyl.app.ui.Avatar
import com.vyl.app.ui.CallOverlay
import com.vyl.app.ui.PulsingRings
import com.vyl.app.ui.SoftChip
import com.vyl.app.ui.VylColors
import com.vyl.app.ui.VylLogoMark
import com.vyl.app.ui.VylTheme
import com.vyl.app.ui.formatClock
import com.vyl.app.ui.formatDayLabel
import com.vyl.app.ui.formatListTime
import com.vyl.app.ui.isSameDay
import com.vyl.app.update.UpdateChecker
import com.vyl.app.update.UpdateInfo
import kotlinx.coroutines.launch
import java.util.Locale

sealed interface Screen {
    data object Onboard : Screen
    data object Home : Screen
    data object Settings : Screen
    data class Chat(val peerId: String) : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { VylApp() }
    }
}

fun requiredPermissions(): List<String> = buildList {
    add(Manifest.permission.RECORD_AUDIO)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(Manifest.permission.POST_NOTIFICATIONS)
        add(Manifest.permission.NEARBY_WIFI_DEVICES)
    } else {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
    }
}

@Composable
fun VylApp() {
    val context = LocalContext.current
    val engine = remember { VylEngine(context) }
    val wifiDirect = remember { WifiDirectManager(context, engine) }
    val uiPrefs = remember { context.getSharedPreferences("vyl_ui", Context.MODE_PRIVATE) }
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    var dark by remember { mutableStateOf(uiPrefs.getBoolean("dark", systemDark)) }

    var screen by remember {
        mutableStateOf<Screen>(if (engine.hasChosenName) Screen.Home else Screen.Onboard)
    }

    val peers by engine.peers.collectAsState()
    val messages by engine.messages.collectAsState()
    val callState by engine.callState.collectAsState()
    val muted by engine.muted.collectAsState()
    val speaker by engine.speaker.collectAsState()
    val scanning by engine.scanning.collectAsState()
    val wifiPeers by wifiDirect.peers.collectAsState()
    val wifiConnecting by wifiDirect.connecting.collectAsState()

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun showMessage(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    var permVersion by remember { mutableIntStateOf(0) }
    val missingPermissions = remember(permVersion) {
        requiredPermissions().filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permVersion++ }

    fun requestPermissions() {
        if (missingPermissions.isNotEmpty()) {
            permissionLauncher.launch(missingPermissions.toTypedArray())
        }
    }

    // Read positions for unread badges (device-local, in SharedPreferences).
    var readMap by remember {
        mutableStateOf(
            uiPrefs.all.filterValues { it is Long }.mapValues { (it.value as Long) }
        )
    }
    fun markRead(peerId: String, lastTs: Long) {
        val current = readMap[peerId] ?: 0L
        if (lastTs > current) {
            uiPrefs.edit().putLong(peerId, lastTs).apply()
            readMap = readMap + (peerId to lastTs)
        }
    }
    fun unreadCount(peerId: String): Int {
        val readAt = readMap[peerId] ?: 0L
        return messages[peerId].orEmpty().count { it.incoming && it.ts > readAt }
    }

    LaunchedEffect(Unit) {
        engine.start()
        wifiDirect.start()
        engine.events.collect { raw ->
            val text = when {
                raw == "Call declined" -> context.getString(R.string.call_declined)
                raw == "Call ended" -> context.getString(R.string.call_ended)
                raw == "Peer not found" -> context.getString(R.string.peer_offline)
                raw.startsWith("Could not reach ") ->
                    context.getString(R.string.call_failed, raw.removePrefix("Could not reach "))
                else -> raw
            }
            snackbar.showSnackbar(text)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            wifiDirect.stop()
            engine.stop()
        }
    }

    fun startWifiDiscovery() {
        engine.scanNow()
        if (missingPermissions.any {
                it == Manifest.permission.NEARBY_WIFI_DEVICES ||
                    it == Manifest.permission.ACCESS_FINE_LOCATION
            }
        ) {
            requestPermissions()
        } else {
            wifiDirect.discover()
        }
    }

    VylTheme(darkTheme = dark) {
        Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { innerPadding ->
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(innerPadding)
            ) {
                AnimatedContent(
                    targetState = screen,
                    transitionSpec = {
                        (fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 5 })
                            .togetherWith(
                                fadeOut(tween(160)) + slideOutHorizontally(tween(200)) { -it / 5 }
                            )
                    },
                    label = "screen",
                ) { target ->
                    when (target) {
                        Screen.Onboard -> OnboardingScreen(
                            initialName = engine.displayName,
                            missingPermissions = missingPermissions.isNotEmpty(),
                            onGrantPermissions = { requestPermissions() },
                            onContinue = { name ->
                                engine.saveDisplayName(name)
                                engine.start()
                                engine.scanNow()
                                requestPermissions()
                                screen = Screen.Home
                            },
                        )

                        Screen.Home -> HomeScreen(
                            peers = peers.values.toList(),
                            messages = messages,
                            unreadFor = { unreadCount(it) },
                            scanning = scanning,
                            wifiPeers = wifiPeers,
                            wifiConnecting = wifiConnecting,
                            onScan = { startWifiDiscovery() },
                            onOpenPeer = { screen = Screen.Chat(it) },
                            onOpenSettings = { screen = Screen.Settings },
                            onConnectWifi = { info ->
                                if (missingPermissions.isNotEmpty()) requestPermissions()
                                else wifiDirect.connect(info)
                            },
                        )

                        Screen.Settings -> SettingsScreen(
                            engine = engine,
                            dark = dark,
                            onDarkChange = { value ->
                                dark = value
                                uiPrefs.edit().putBoolean("dark", value).apply()
                            },
                            missingPermissions = missingPermissions.isNotEmpty(),
                            onRequestPermissions = { requestPermissions() },
                            onShowMessage = { showMessage(it) },
                            onBack = { screen = Screen.Home },
                        )

                        is Screen.Chat -> {
                            val peer = peers[target.peerId]
                            BackHandler { screen = Screen.Home }
                            ChatScreen(
                                peer = peer,
                                messages = messages[target.peerId].orEmpty(),
                                onBack = { screen = Screen.Home },
                                onCall = { engine.initiateCall(target.peerId) },
                                onSend = { engine.sendChat(target.peerId, it) },
                                onMarkRead = { lastTs -> markRead(target.peerId, lastTs) },
                                onShowMessage = { showMessage(it) },
                            )
                        }
                    }
                }

                CallOverlay(
                    state = callState,
                    muted = muted,
                    speaker = speaker,
                    onAccept = { engine.acceptCall() },
                    onDecline = { engine.declineCall() },
                    onEnd = { engine.endCall() },
                    onToggleMute = { engine.setMuted(!muted) },
                    onToggleSpeaker = { engine.setSpeaker(!speaker) },
                )
            }
        }
    }
}

// ---------------------------------------------------------------- onboarding

@Composable
private fun OnboardingScreen(
    initialName: String,
    missingPermissions: Boolean,
    onGrantPermissions: () -> Unit,
    onContinue: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    Box(Modifier.fillMaxSize()) {
        // Soft brand blobs in the corners.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 70.dp, y = (-60).dp)
                .size(220.dp)
                .background(VylColors.Teal.copy(alpha = 0.16f), CircleShape)
        )
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .offset(x = (-70).dp, y = 60.dp)
                .size(220.dp)
                .background(VylColors.Violet.copy(alpha = 0.14f), CircleShape)
        )

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 26.dp, vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(190.dp)) {
                PulsingRings(diameter = 190.dp)
                VylLogoMark(size = 104.dp)
            }
            Spacer(Modifier.height(18.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall)
            Text(
                stringResource(R.string.tagline),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(30.dp))
            Text(
                stringResource(R.string.welcome_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.welcome_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(22.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.your_name)) },
                leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(18.dp))

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                shadowElevation = 1.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text(
                        stringResource(R.string.permissions_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.permissions_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Filled.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Icon(Icons.Filled.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Icon(Icons.Filled.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                    if (missingPermissions) {
                        Spacer(Modifier.height(14.dp))
                        TextButton(onClick = onGrantPermissions) {
                            Text(stringResource(R.string.grant_permissions))
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            GradientButton(
                text = stringResource(R.string.continue_label),
                enabled = name.isNotBlank(),
                onClick = { onContinue(name) },
            )
            Spacer(Modifier.height(16.dp))
            SoftChip(stringResource(R.string.local_only))
        }
    }
}

@Composable
private fun GradientButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val scale by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.97f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "btnScale",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(18.dp))
            .background(if (enabled) VylColors.BrandBrush else Brush.linearGradient(listOf(Color(0xFFB9C2C9), Color(0xFFB9C2C9))))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

// --------------------------------------------------------------------- home

@Composable
private fun HomeScreen(
    peers: List<Peer>,
    messages: Map<String, List<ChatMessage>>,
    unreadFor: (String) -> Int,
    scanning: Boolean,
    wifiPeers: List<WifiDirectPeerInfo>,
    wifiConnecting: Boolean,
    onScan: () -> Unit,
    onOpenPeer: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onConnectWifi: (WifiDirectPeerInfo) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val onlineCount = peers.count { it.isOnline }
    val sorted = peers
        .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
        .sortedWith(
            compareByDescending<Peer> { it.isOnline }
                .thenByDescending { messages[it.id]?.maxOfOrNull { m -> m.ts } ?: 0L }
                .thenBy { it.name.lowercase(Locale.getDefault()) }
        )

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VylLogoMark(size = 38.dp)
            Spacer(Modifier.width(10.dp))
            Text("Vyl", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onScan) {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.scan_now))
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings))
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 20.dp, end = 20.dp, top = 16.dp, bottom = 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color.Transparent,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        Modifier
                            .background(VylColors.BrandBrush, RoundedCornerShape(28.dp))
                            .padding(20.dp)
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(86.dp)) {
                                PulsingRings(diameter = 86.dp, color = Color.White)
                                Box(
                                    Modifier
                                        .size(52.dp)
                                        .background(Color.White.copy(alpha = 0.18f), CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Filled.Wifi, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.nearby_title),
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    stringResource(R.string.nearby_count, onlineCount),
                                    color = Color.White.copy(alpha = 0.9f),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    PulsingDot(color = Color.White)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (scanning) stringResource(R.string.scanning) else stringResource(R.string.local_only),
                                        color = Color.White.copy(alpha = 0.85f),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White.copy(alpha = 0.18f),
                            modifier = Modifier.fillMaxWidth().clickable(onClick = onScan),
                        ) {
                            Row(
                                Modifier.padding(vertical = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.scan_now), color = Color.White, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        }
                    }
                }
            }

            if (sorted.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .size(92.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Filled.Groups, contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp),
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(stringResource(R.string.no_one_title), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.no_one_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                }
            } else {
                items(sorted, key = { it.id }) { peer ->
                    PeerRow(
                        peer = peer,
                        lastMessage = messages[peer.id]?.maxByOrNull { it.ts },
                        unread = unreadFor(peer.id),
                        onClick = { onOpenPeer(peer.id) },
                    )
                }
            }

            item {
                Spacer(Modifier.height(6.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(24.dp),
                    shadowElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.wifi_direct_title), style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.wifi_direct_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (wifiConnecting) {
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(stringResource(R.string.connecting), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        wifiPeers.forEach { info ->
                            Spacer(Modifier.height(10.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Avatar(info.name, info.address, size = 40.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        info.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = { onConnectWifi(info) },
                                        enabled = !wifiConnecting,
                                    ) {
                                        Text(stringResource(R.string.connect))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    SoftChip(stringResource(R.string.local_only))
                }
            }
        }
    }
}

@Composable
private fun PulsingDot(color: Color) {
    val transition = rememberInfiniteTransition(label = "dot")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "dotAlpha",
    )
    Box(
        Modifier
            .size(8.dp)
            .alpha(alpha)
            .background(color, CircleShape)
    )
}

@Composable
private fun PeerRow(peer: Peer, lastMessage: ChatMessage?, unread: Int, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(peer.name, peer.id, size = 54.dp, online = peer.isOnline)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    peer.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                val preview = when {
                    lastMessage != null -> lastMessage.text
                    peer.isOnline -> stringResource(R.string.online)
                    else -> stringResource(R.string.offline)
                }
                Text(
                    preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (unread > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (unread > 0) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (lastMessage == null) {
                    Text(
                        if (peer.transport == "wifidirect") "Wi-Fi Direct" else "Wi-Fi",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                if (lastMessage != null) {
                    Text(
                        formatListTime(lastMessage.ts),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (unread > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (unread > 0) FontWeight.Bold else FontWeight.Normal,
                    )
                }
                if (unread > 0) {
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier
                            .background(VylColors.BrandBrush, CircleShape)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("$unread", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                } else if (lastMessage != null && !lastMessage.incoming) {
                    Spacer(Modifier.height(4.dp))
                    Icon(
                        if (lastMessage.status == MsgStatus.DELIVERED) Icons.Filled.DoneAll else Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}

// --------------------------------------------------------------------- chat

@Composable
private fun ChatScreen(
    peer: Peer?,
    messages: List<ChatMessage>,
    onBack: () -> Unit,
    onCall: () -> Unit,
    onSend: (String) -> Unit,
    onMarkRead: (Long) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val offlineText = stringResource(R.string.peer_offline)
    var input by remember(peer?.id) { mutableStateOf("") }
    val listState = rememberLazyListState()
    var firstScroll by remember(peer?.id) { mutableStateOf(true) }

    LaunchedEffect(messages.size) {
        onMarkRead(messages.lastOrNull()?.ts ?: 0L)
        if (messages.isNotEmpty()) {
            if (firstScroll) {
                listState.scrollToItem(messages.lastIndex)
                firstScroll = false
            } else {
                listState.animateScrollToItem(messages.lastIndex)
            }
        }
    }

    fun doSend() {
        if (input.isBlank()) return
        onSend(input)
        input = ""
    }

    Column(Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                }
                if (peer != null) {
                    Avatar(peer.name, peer.id, size = 44.dp, online = peer.isOnline)
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text(peer.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            (if (peer.isOnline) stringResource(R.string.online) else stringResource(R.string.offline)) +
                                " · " + if (peer.transport == "wifidirect") "Wi-Fi Direct" else "Wi-Fi",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (peer.isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = { if (peer.isOnline) onCall() else onShowMessage(offlineText) },
                    ) {
                        Icon(
                            Icons.Filled.Call,
                            contentDescription = stringResource(R.string.calling),
                            tint = if (peer.isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        )
                    }
                }
            }
        }

        if (messages.isEmpty()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                VylLogoMark(size = 64.dp, modifier = Modifier.alpha(0.8f))
                Spacer(Modifier.height(14.dp))
                Text(
                    stringResource(R.string.chat_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(messages, key = { _, m -> m.id }) { index, msg ->
                    val showHeader = index == 0 || !isSameDay(msg.ts, messages[index - 1].ts)
                    Column(Modifier.fillMaxWidth()) {
                        if (showHeader) {
                            Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
                                SoftChip(formatDayLabel(msg.ts))
                            }
                        }
                        Box(
                            Modifier.fillMaxWidth(),
                            contentAlignment = if (msg.incoming) Alignment.CenterStart else Alignment.CenterEnd,
                        ) {
                            MessageBubble(msg)
                        }
                    }
                }
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
            Row(
                Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text(stringResource(R.string.message_hint)) },
                    shape = RoundedCornerShape(24.dp),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { doSend() }),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                val enabled = input.isNotBlank()
                val scale by animateFloatAsState(
                    if (enabled) 1f else 0.88f,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                    label = "sendScale",
                )
                Box(
                    Modifier
                        .size(50.dp)
                        .graphicsLayer { scaleX = scale; scaleY = scale }
                        .clip(CircleShape)
                        .background(if (enabled) VylColors.BrandBrush else Brush.linearGradient(listOf(Color(0xFFC3CCD2), Color(0xFFC3CCD2))))
                        .clickable(enabled = enabled, onClick = { doSend() }),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Send, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(msg: ChatMessage) {
    var shown by remember(msg.id) { mutableStateOf(false) }
    LaunchedEffect(msg.id) { shown = true }
    val scale by animateFloatAsState(
        if (shown) 1f else 0.82f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "bubbleScale",
    )
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(180), label = "bubbleAlpha")

    val shape = RoundedCornerShape(
        topStart = 22.dp, topEnd = 22.dp,
        bottomStart = if (msg.incoming) 7.dp else 22.dp,
        bottomEnd = if (msg.incoming) 22.dp else 7.dp,
    )
    Column(
        Modifier
            .fillMaxWidth(fraction = 0.80f)
            .graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha }
            .clip(shape)
            .background(
                if (msg.incoming) Brush.linearGradient(listOf(
                    MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.surfaceVariant
                )) else VylColors.BrandBrush
            )
            .padding(horizontal = 15.dp, vertical = 10.dp),
        horizontalAlignment = if (msg.incoming) Alignment.Start else Alignment.End,
    ) {
        Text(
            msg.text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (msg.incoming) MaterialTheme.colorScheme.onSurface else Color.White,
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                formatClock(msg.ts),
                style = MaterialTheme.typography.labelSmall,
                color = (if (msg.incoming) MaterialTheme.colorScheme.onSurfaceVariant else Color.White).copy(alpha = 0.85f),
            )
            if (!msg.incoming) {
                Spacer(Modifier.width(6.dp))
                StatusMark(msg.status)
            }
        }
    }
}

@Composable
private fun StatusMark(status: MsgStatus) {
    val textColor = Color.White.copy(alpha = 0.9f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        when (status) {
            MsgStatus.SENDING -> {
                Text(stringResource(R.string.sending), color = textColor, style = MaterialTheme.typography.labelSmall)
            }
            MsgStatus.SENT -> {
                Icon(Icons.Filled.Check, contentDescription = null, tint = textColor, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(3.dp))
                Text(stringResource(R.string.sent), color = textColor, style = MaterialTheme.typography.labelSmall)
            }
            MsgStatus.DELIVERED -> {
                Icon(Icons.Filled.DoneAll, contentDescription = null, tint = textColor, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(3.dp))
                Text(stringResource(R.string.delivered), color = textColor, style = MaterialTheme.typography.labelSmall)
            }
            MsgStatus.FAILED -> {
                Text(
                    stringResource(R.string.failed),
                    color = Color(0xFFFFDAD6),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

// ----------------------------------------------------------------- settings

private enum class UpdateStatus { NONE, CHECKING, UP_TO_DATE, FAILED, NEEDS_PERMISSION }

@Composable
private fun SettingsScreen(
    engine: VylEngine,
    dark: Boolean,
    onDarkChange: (Boolean) -> Unit,
    missingPermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(engine.displayName) }
    var updateStatus by remember { mutableStateOf(UpdateStatus.NONE) }
    var availableInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var dialogDismissedFor by remember { mutableIntStateOf(-1) }
    var downloading by remember { mutableStateOf<Float?>(null) }
    val savedText = stringResource(R.string.saved)
    val failedText = stringResource(R.string.update_failed)

    fun checkUpdates() {
        updateStatus = UpdateStatus.CHECKING
        scope.launch {
            try {
                val info = UpdateChecker.checkForUpdate()
                if (info == null) {
                    updateStatus = UpdateStatus.UP_TO_DATE
                } else {
                    availableInfo = info
                    updateStatus = UpdateStatus.NONE
                }
            } catch (_: Exception) {
                updateStatus = UpdateStatus.FAILED
                onShowMessage(failedText)
            }
        }
    }

    fun downloadAndInstall(info: UpdateInfo) {
        if (!UpdateChecker.canInstallPackages(context)) {
            updateStatus = UpdateStatus.NEEDS_PERMISSION
            return
        }
        scope.launch {
            downloading = 0f
            try {
                val file = UpdateChecker.download(context, info) { downloading = it }
                downloading = null
                if (!UpdateChecker.installApk(context, file)) {
                    updateStatus = UpdateStatus.NEEDS_PERMISSION
                } else {
                    availableInfo = null
                    updateStatus = UpdateStatus.NONE
                }
            } catch (_: Exception) {
                downloading = null
                updateStatus = UpdateStatus.FAILED
                onShowMessage(failedText)
            }
        }
    }

    BackHandler { onBack() }

    val info = availableInfo
    if (info != null && dialogDismissedFor != info.versionCode && downloading == null) {
        AlertDialog(
            onDismissRequest = { dialogDismissedFor = info.versionCode },
            title = { Text(stringResource(R.string.update_available, info.versionName)) },
            text = {
                Text(
                    stringResource(R.string.version, info.versionName) +
                        " (${info.versionCode})"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    dialogDismissedFor = info.versionCode
                    downloadAndInstall(info)
                }) { Text(stringResource(R.string.download_update)) }
            },
            dismissButton = {
                TextButton(onClick = { dialogDismissedFor = info.versionCode }) {
                    Text(stringResource(R.string.decline))
                }
            },
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
            }
            Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineSmall)
        }

        SettingsCard {
            Text(stringResource(R.string.display_name), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    engine.saveDisplayName(name)
                    engine.scanNow()
                    onShowMessage(savedText)
                },
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(stringResource(R.string.save))
            }
        }

        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.dark_theme),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = dark, onCheckedChange = onDarkChange)
            }
        }

        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.language), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        Locale.getDefault().getDisplayLanguage(Locale.getDefault())
                            .replaceFirstChar { it.titlecase(Locale.getDefault()) },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.check_updates), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.version, BuildConfig.VERSION_NAME) +
                            " (${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            when {
                downloading != null -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stringResource(R.string.downloading, (((downloading ?: 0f) * 100).toInt())),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                updateStatus == UpdateStatus.CHECKING -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.checking), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                else -> {
                    Button(
                        onClick = { checkUpdates() },
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.check_updates))
                    }
                }
            }
            when (updateStatus) {
                UpdateStatus.UP_TO_DATE -> {
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.up_to_date), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                }
                UpdateStatus.FAILED -> {
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.update_failed), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                UpdateStatus.NEEDS_PERMISSION -> {
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.update_permission), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { UpdateChecker.openInstallPermissionSettings(context) }) {
                        Text(stringResource(R.string.allow_install))
                    }
                }
                else -> { /* nothing to show */ }
            }
            if (availableInfo != null && downloading == null && updateStatus != UpdateStatus.CHECKING) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.update_available, availableInfo!!.versionName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { downloadAndInstall(availableInfo!!) }) {
                        Text(stringResource(R.string.download_update))
                    }
                }
            }
        }

        if (missingPermissions) {
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Filled.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Filled.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        stringResource(R.string.permissions_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = onRequestPermissions) {
                    Text(stringResource(R.string.grant_permissions))
                }
            }
        }

        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.about_title), style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.about_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SettingsCard {
            Text(stringResource(R.string.how_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.how_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            SoftChip(stringResource(R.string.local_only))
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SettingsCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp), content = content)
    }
}
