package com.vyl.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.vyl.app.core.DeviceContacts
import com.vyl.app.core.VylEngine
import com.vyl.app.core.WifiDirectManager
import com.vyl.app.core.WifiDirectPeerInfo
import com.vyl.app.ui.CallOverlay
import com.vyl.app.ui.ThemeMode
import com.vyl.app.ui.VylTheme
import com.vyl.app.ui.screens.ChatScreen
import com.vyl.app.ui.screens.HomeScreen
import com.vyl.app.ui.screens.OnboardingScreen
import com.vyl.app.ui.screens.PeopleScreen
import com.vyl.app.ui.screens.SettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Onboard : Screen
    data object Home : Screen
    data object People : Screen
    data object Settings : Screen
    data class Chat(val peerId: String) : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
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
    val systemDark = isSystemInDarkTheme()
    var themeMode by remember {
        mutableStateOf(
            runCatching {
                ThemeMode.valueOf(uiPrefs.getString("theme_mode", ThemeMode.SYSTEM.name)!!)
            }.getOrDefault(ThemeMode.SYSTEM)
        )
    }
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    // The status/navigation bar icons must match the in-app theme, which can
    // differ from the system theme when the user forces light or dark.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    var screen by remember {
        mutableStateOf<Screen>(if (engine.hasChosenName) Screen.Home else Screen.Onboard)
    }

    val peers by engine.peers.collectAsState()
    val messages by engine.messages.collectAsState()
    val contacts by engine.contacts.collectAsState()
    val callState by engine.callState.collectAsState()
    val muted by engine.muted.collectAsState()
    val speaker by engine.speaker.collectAsState()
    val wifiPeers by wifiDirect.peers.collectAsState()
    val wifiConnecting by wifiDirect.connecting.collectAsState()

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var permVersion by remember { mutableIntStateOf(0) }
    val missingPermissions = remember(permVersion) {
        requiredPermissions().filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
    }
    val contactsGranted = remember(permVersion) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permVersion++ }

    fun requestPermissions() {
        if (missingPermissions.isNotEmpty()) {
            permissionLauncher.launch(missingPermissions.toTypedArray())
        }
    }

    fun requestContacts() {
        permissionLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS))
    }

    // Import the address book once contacts access is available.
    LaunchedEffect(contactsGranted) {
        if (contactsGranted) {
            val entries = withContext(Dispatchers.IO) { DeviceContacts.read(context) }
            engine.syncDeviceContacts(entries)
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
                raw == "Trusted devices cleared" -> context.getString(R.string.trusted_cleared)
                raw.startsWith("Could not reach ") ->
                    context.getString(R.string.call_failed, raw.removePrefix("Could not reach "))
                raw.startsWith("Blocked ") -> context.getString(R.string.security_key_changed)
                raw.startsWith("This person is on an older Vyl") ->
                    context.getString(R.string.old_peer_plaintext)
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

    VylTheme(darkTheme = dark) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize()) {
                // System bars, cutouts and the keyboard live outside the content.
                Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                        AnimatedContent(
                            targetState = screen,
                            transitionSpec = {
                                (fadeIn(tween(180)) + slideInHorizontally(tween(220)) { it / 8 })
                                    .togetherWith(
                                        fadeOut(tween(140)) + slideOutHorizontally(tween(180)) { -it / 8 }
                                    )
                            },
                            label = "screen",
                        ) { target ->
                            when (target) {
                                Screen.Onboard -> OnboardingScreen(
                                    initialName = engine.displayName,
                                    initialPhone = engine.phoneNumber.value,
                                    missingPermissions = missingPermissions.isNotEmpty(),
                                    onGrantPermissions = { requestPermissions() },
                                    onContinue = { name, phone ->
                                        engine.saveDisplayName(name)
                                        engine.savePhoneNumber(phone)
                                        engine.start()
                                        engine.scanNow()
                                        requestPermissions()
                                        screen = Screen.Home
                                    },
                                )

                                Screen.Home -> HomeScreen(
                                    peers = peers,
                                    messages = messages,
                                    contacts = contacts,
                                    unreadFor = { unreadCount(it) },
                                    onOpenPeer = { screen = Screen.Chat(it) },
                                    onNewChat = { screen = Screen.People },
                                    onOpenSettings = { screen = Screen.Settings },
                                )

                                Screen.People -> {
                                    BackHandler { screen = Screen.Home }
                                    PeopleScreen(
                                        contacts = contacts,
                                        peers = peers,
                                        contactsPermissionGranted = contactsGranted,
                                        onRequestContacts = { requestContacts() },
                                        onAddContact = { name, number -> engine.addContact(name, number) },
                                        onOpenChat = { screen = Screen.Chat(it) },
                                        onShowMessage = { text -> scope.launch { snackbar.showSnackbar(text) } },
                                        onBack = { screen = Screen.Home },
                                        wifiPeers = wifiPeers,
                                        wifiConnecting = wifiConnecting,
                                        onWifiScan = {
                                            if (missingPermissions.isNotEmpty()) requestPermissions()
                                            else wifiDirect.discover()
                                        },
                                        onWifiConnect = { info: WifiDirectPeerInfo ->
                                            if (missingPermissions.isNotEmpty()) requestPermissions()
                                            else wifiDirect.connect(info)
                                        },
                                    )
                                }

                                Screen.Settings -> {
                                    BackHandler { screen = Screen.Home }
                                    SettingsScreen(
                                        engine = engine,
                                        themeMode = themeMode,
                                        onThemeModeChange = { value ->
                                            themeMode = value
                                            uiPrefs.edit().putString("theme_mode", value.name).apply()
                                        },
                                        missingPermissions = missingPermissions.isNotEmpty(),
                                        onRequestPermissions = { requestPermissions() },
                                        onShowMessage = { text -> scope.launch { snackbar.showSnackbar(text) } },
                                        onBack = { screen = Screen.Home },
                                    )
                                }

                                is Screen.Chat -> {
                                    BackHandler { screen = Screen.Home }
                                    ChatScreen(
                                        peer = peers[target.peerId],
                                        contact = contacts.firstOrNull { it.deviceId == target.peerId },
                                        messages = messages[target.peerId].orEmpty(),
                                        onBack = { screen = Screen.Home },
                                        onCall = { engine.initiateCall(target.peerId) },
                                        onSend = { engine.sendChat(target.peerId, it) },
                                        onMarkRead = { lastTs -> markRead(target.peerId, lastTs) },
                                        onShowMessage = { text -> scope.launch { snackbar.showSnackbar(text) } },
                                    )
                                }
                            }
                        }
                    }
                    SnackbarHost(
                        hostState = snackbar,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    )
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
