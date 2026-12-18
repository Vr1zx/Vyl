package com.vyl.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vyl.app.R
import com.vyl.app.core.CallState
import kotlinx.coroutines.delay

private val CallBackground = Color(0xFF0E1416)
private val CallSurface = Color(0xFF1B2325)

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
    AnimatedVisibility(
        visible = state != CallState.Idle,
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 4 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 4 }),
    ) {
        Box(Modifier.fillMaxSize().background(CallBackground)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 28.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val peerName = when (state) {
                    is CallState.Incoming -> state.peerName
                    is CallState.Outgoing -> state.peerName
                    is CallState.Active -> state.peerName
                    CallState.Idle -> ""
                }
                val statusText = when (state) {
                    is CallState.Incoming -> stringResource(R.string.incoming_call)
                    is CallState.Outgoing -> stringResource(R.string.calling)
                    is CallState.Active -> stringResource(R.string.connected)
                    CallState.Idle -> ""
                }
                val peerId = when (state) {
                    is CallState.Incoming -> state.peerId
                    is CallState.Outgoing -> state.peerId
                    is CallState.Active -> state.peerId
                    CallState.Idle -> peerName
                }

                Spacer(Modifier.height(24.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.65f),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = peerName,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(40.dp))
                Avatar(name = peerName, seed = peerId, size = 128.dp)
                Spacer(Modifier.height(28.dp))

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
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }

                Spacer(Modifier.weight(1f))

                if (state is CallState.Incoming) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CallButton(
                            background = VylColors.Danger,
                            onClick = onDecline,
                            description = stringResource(R.string.decline),
                        ) {
                            Icon(Icons.Filled.CallEnd, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                        }
                        CallButton(
                            background = VylColors.Success,
                            onClick = onAccept,
                            description = stringResource(R.string.accept),
                        ) {
                            Icon(Icons.Filled.Call, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                        }
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CallButton(
                            background = if (muted) Color.White else CallSurface,
                            onClick = onToggleMute,
                            description = stringResource(if (muted) R.string.unmute else R.string.mute),
                            size = 56.dp,
                        ) {
                            Icon(
                                if (muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                contentDescription = null,
                                tint = if (muted) CallBackground else Color.White,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        CallButton(
                            background = VylColors.Danger,
                            onClick = onEnd,
                            description = stringResource(R.string.end_call),
                            size = 68.dp,
                        ) {
                            Icon(Icons.Filled.CallEnd, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                        CallButton(
                            background = if (speaker) Color.White else CallSurface,
                            onClick = onToggleSpeaker,
                            description = stringResource(R.string.speaker),
                            size = 56.dp,
                        ) {
                            Icon(
                                if (speaker) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff,
                                contentDescription = null,
                                tint = if (speaker) CallBackground else Color.White,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun CallButton(
    background: Color,
    onClick: () -> Unit,
    description: String,
    size: androidx.compose.ui.unit.Dp = 72.dp,
    content: @Composable () -> Unit,
) {
    FilledIconButton(
        onClick = onClick,
        modifier = Modifier
            .size(size)
            .semantics { contentDescription = description },
        shape = CircleShape,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = background,
            contentColor = Color.White,
        ),
    ) {
        content()
    }
}
