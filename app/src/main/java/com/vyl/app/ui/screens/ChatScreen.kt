package com.vyl.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vyl.app.R
import com.vyl.app.core.ChatMessage
import com.vyl.app.core.Contact
import com.vyl.app.core.MsgStatus
import com.vyl.app.core.Peer
import com.vyl.app.ui.Avatar
import com.vyl.app.ui.DayLabel
import com.vyl.app.ui.VylLogoMark
import com.vyl.app.ui.formatClock
import com.vyl.app.ui.isSameDay

@Composable
fun ChatScreen(
    peer: Peer?,
    contact: Contact?,
    messages: List<ChatMessage>,
    onBack: () -> Unit,
    onCall: () -> Unit,
    onSend: (String) -> Unit,
    onMarkRead: (Long) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val offlineText = stringResource(R.string.peer_offline)
    val title = contact?.name ?: peer?.name ?: stringResource(R.string.app_name)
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
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                    Avatar(
                        name = title,
                        seed = peer?.id ?: title,
                        size = 40.dp,
                        online = if (peer?.isOnline == true) true else null,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (peer?.isOnline == true) stringResource(R.string.online)
                            else stringResource(R.string.offline),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (peer?.isOnline == true) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    IconButton(
                        onClick = { if (peer?.isOnline == true) onCall() else onShowMessage(offlineText) },
                    ) {
                        Icon(
                            Icons.Filled.Call,
                            contentDescription = stringResource(R.string.calling),
                            tint = if (peer?.isOnline == true) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            },
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        if (messages.isEmpty()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                VylLogoMark(size = 56.dp)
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
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(messages, key = { _, m -> m.id }) { index, msg ->
                    val showHeader = index == 0 || !isSameDay(msg.ts, messages[index - 1].ts)
                    Column(Modifier.fillMaxWidth()) {
                        if (showHeader) DayLabel(msg.ts)
                        Box(
                            Modifier.fillMaxWidth().padding(vertical = 1.dp),
                            contentAlignment = if (msg.incoming) Alignment.CenterStart else Alignment.CenterEnd,
                        ) {
                            MessageBubble(msg)
                        }
                    }
                }
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = { Text(stringResource(R.string.message_hint)) },
                        shape = RoundedCornerShape(24.dp),
                        maxLines = 5,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { doSend() }),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledIconButton(
                        onClick = { doSend() },
                        enabled = input.isNotBlank(),
                        shape = CircleShape,
                        modifier = Modifier.size(48.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(msg: ChatMessage) {
    val shape = RoundedCornerShape(
        topStart = 16.dp,
        topEnd = 16.dp,
        bottomStart = if (msg.incoming) 4.dp else 16.dp,
        bottomEnd = if (msg.incoming) 16.dp else 4.dp,
    )
    Column(
        Modifier
            .fillMaxWidth(fraction = 0.78f)
            .background(
                color = if (msg.incoming) MaterialTheme.colorScheme.surfaceVariant
                else MaterialTheme.colorScheme.primary,
                shape = shape,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            msg.text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (msg.incoming) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary,
        )
        Spacer(Modifier.height(2.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.align(Alignment.End),
        ) {
            Text(
                formatClock(msg.ts),
                style = MaterialTheme.typography.labelSmall,
                color = (if (msg.incoming) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimary)
                    .copy(alpha = 0.75f),
            )
            if (!msg.incoming) {
                Spacer(Modifier.width(4.dp))
                StatusMark(msg.status)
            }
        }
    }
}

@Composable
private fun StatusMark(status: MsgStatus) {
    val tint = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
    when (status) {
        MsgStatus.SENDING -> Text(
            stringResource(R.string.sending),
            color = tint, style = MaterialTheme.typography.labelSmall,
        )
        MsgStatus.SENT -> Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.sent), tint = tint, modifier = Modifier.size(14.dp))
        MsgStatus.DELIVERED -> Icon(Icons.Filled.DoneAll, contentDescription = stringResource(R.string.delivered), tint = tint, modifier = Modifier.size(15.dp))
        MsgStatus.FAILED -> Text(
            stringResource(R.string.failed),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
