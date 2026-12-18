package com.vyl.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vyl.app.R
import com.vyl.app.core.ChatMessage
import com.vyl.app.core.Contact
import com.vyl.app.core.MsgStatus
import com.vyl.app.core.Peer
import com.vyl.app.ui.Avatar
import com.vyl.app.ui.EmptyState
import com.vyl.app.ui.VylLogoMark
import com.vyl.app.ui.formatListTime
import java.util.Locale

private data class Conversation(
    val peerId: String,
    val name: String,
    val last: ChatMessage?,
    val online: Boolean,
)

@Composable
fun HomeScreen(
    peers: Map<String, Peer>,
    messages: Map<String, List<ChatMessage>>,
    contacts: List<Contact>,
    unreadFor: (String) -> Int,
    onOpenPeer: (String) -> Unit,
    onNewChat: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var query by remember { mutableStateOf("") }

    val contactByDevice = remember(contacts) {
        contacts.mapNotNull { c -> c.deviceId?.let { it to c } }.toMap()
    }
    val conversations = remember(peers, messages, contactByDevice) {
        val ids = (messages.keys + contactByDevice.keys).toSet()
        ids.mapNotNull { id ->
            val peer = peers[id]
            val last = messages[id]?.maxByOrNull { it.ts }
            if (peer == null && last == null) return@mapNotNull null
            Conversation(
                peerId = id,
                name = contactByDevice[id]?.name ?: peer?.name ?: "Vyl user",
                last = last,
                online = peer?.isOnline == true,
            )
        }.sortedWith(
            compareByDescending<Conversation> { it.last?.ts ?: 0L }
                .thenByDescending { it.online }
                .thenBy { it.name.lowercase(Locale.getDefault()) }
        )
    }
    val visible = conversations.filter {
        query.isBlank() || it.name.contains(query, ignoreCase = true)
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VylLogoMark(size = 28.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings))
                }
            }

            if (conversations.isNotEmpty()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.search_hint)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
                Spacer(Modifier.height(8.dp))
            }

            if (visible.isEmpty()) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.Filled.Forum,
                        title = stringResource(R.string.no_conversations_title),
                        body = stringResource(R.string.no_conversations_body),
                        action = {
                            androidx.compose.material3.Button(onClick = onNewChat) {
                                Text(stringResource(R.string.start_chat))
                            }
                        },
                    )
                }
            } else {
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 96.dp),
                ) {
                    items(visible, key = { it.peerId }) { conversation ->
                        ConversationRow(
                            conversation = conversation,
                            unread = unreadFor(conversation.peerId),
                            onClick = { onOpenPeer(conversation.peerId) },
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 76.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onNewChat,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        ) {
            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.new_chat))
        }
    }
}

@Composable
private fun ConversationRow(
    conversation: Conversation,
    unread: Int,
    onClick: () -> Unit,
) {
    val last = conversation.last
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(
            name = conversation.name,
            seed = conversation.peerId,
            size = 48.dp,
            online = if (conversation.online) true else null,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                conversation.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            val preview = last?.text ?: stringResource(R.string.say_hello)
            Text(
                preview,
                style = MaterialTheme.typography.bodyMedium,
                color = if (unread > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (unread > 0) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            if (last != null) {
                Text(
                    formatListTime(last.ts),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (unread > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))
            when {
                unread > 0 -> Box(
                    Modifier
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (unread > 99) "99+" else "$unread",
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                last != null && !last.incoming -> Icon(
                    if (last.status == MsgStatus.DELIVERED) Icons.Filled.DoneAll else Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
