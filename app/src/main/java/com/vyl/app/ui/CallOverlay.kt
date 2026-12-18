package com.vyl.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vyl.app.R
import com.vyl.app.core.CallState
import kotlinx.coroutines.delay

@Composable
fun CallOverlay(
    state: CallState,
    muted: Boolean,
    speaker: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onEnd: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
) {
    val visible = state != CallState.Idle
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 3 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 3 }),
    ) {
        val brush = Brush.verticalGradient(
            listOf(Color(0xFF04211D), Color(0xFF073B4C), Color(0xFF241B63))
        )
        Box(modifier = Modifier.fillMaxSize().background(brush)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp, vertical = 56.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // (peer name / status resolved below)
                val (peerName, statusText, isIncoming) = when (state) {
                    is CallState.Incoming -> Triple(state.peerName, stringResource(R.string.incoming_call), true)
                    is CallState.Outgoing -> Triple(state.peerName, stringResource(R.string.calling), false)
                    is CallState.Active -> Triple(state.peerName, stringResource(R.string.connected), false)
                    is CallState.Idle -> Triple("", "", false)
                }

                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.75f),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = peerName,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )

                Spacer(Modifier.height(42.dp))

                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(220.dp)) {
                    PulsingRings(diameter = 220.dp, color = Color.White)
                    Avatar(
                        name = peerName,
                        seed = (state as? CallState.Incoming)?.peerId
                            ?: (state as? CallState.Outgoing)?.peerId
                            ?: (state as? CallState.Active)?.peerId
                            ?: peerName,
                        size = 124.dp,
                    )
                }

                Spacer(Modifier.height(26.dp))

                if (state is CallState.Active) {
                    var now by remember(state.startedAt) { mutableLongStateOf(System.currentTimeMillis()) }
                    LaunchedEffect(state.startedAt) {
                        while (true) {
                            now = System.currentTimeMillis()
                            delay(250)
                        }
                    }
                    Text(
                        text = formatDuration(now - state.startedAt),
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(14.dp))
                    VoiceBars(active = true)
                } else if (isIncoming) {
                    VoiceBars(active = true)
                }

                Spacer(Modifier.weight(1f))

                if (isIncoming) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        modifier = Modifier.fillMaxSize(fraction = 0.9f),
                    ) {
                        CallCircleButton(
                            background = Color(0xFFD64541),
                            onClick = onDecline,
                            contentDescription = stringResource(R.string.decline),
                        ) {
                            Icon(Icons.Filled.CallEnd, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                        CallCircleButton(
                            background = Color(0xFF22C55E),
                            onClick = onAccept,
                            contentDescription = stringResource(R.string.accept),
                        ) {
                            Icon(Icons.Filled.Call, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                        CallCircleButton(
                            background = if (muted) Color.White else Color.White.copy(alpha = 0.18f),
                            onClick = onToggleMute,
                            contentDescription = stringResource(if (muted) R.string.unmute else R.string.mute),
                            size = 60.dp,
                        ) {
                            Icon(
                                if (muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                contentDescription = null,
                                tint = if (muted) Color(0xFF14181D) else Color.White,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        CallCircleButton(
                            background = Color(0xFFD64541),
                            onClick = onEnd,
                            contentDescription = stringResource(R.string.end_call),
                            size = 72.dp,
                        ) {
                            Icon(Icons.Filled.CallEnd, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                        CallCircleButton(
                            background = if (speaker) Color.White else Color.White.copy(alpha = 0.18f),
                            onClick = onToggleSpeaker,
                            contentDescription = stringResource(R.string.speaker),
                            size = 60.dp,
                        ) {
                            Icon(
                                if (speaker) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff,
                                contentDescription = null,
                                tint = if (speaker) Color(0xFF14181D) else Color.White,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun CallCircleButton(
    background: Color,
    onClick: () -> Unit,
    contentDescription: String,
    size: androidx.compose.ui.unit.Dp = 76.dp,
    icon: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        // contentDescription is consumed by the icon set inside icon{} via semantics above is visual only;
        // keep the parameter for call-site clarity and future a11y wiring.
        @Suppress("UNUSED_EXPRESSION") contentDescription
        icon()
    }
}

@Composable
private fun VoiceBars(active: Boolean) {
    val transition = rememberInfiniteTransition(label = "voiceBars")
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(36.dp),
    ) {
        val heights = listOf(0.45f, 0.8f, 1f, 0.65f, 0.9f, 0.5f, 0.75f)
        heights.forEachIndexed { index, base ->
            val animated by transition.animateFloat(
                initialValue = if (active) base * 0.4f else base,
                targetValue = if (active) base else base,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 420 + index * 70),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "bar$index",
            )
            Box(
                modifier = Modifier
                    .size(width = 5.dp, height = (36 * animated).dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.9f)),
            )
        }
    }
}
