package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.CallMade
import androidx.compose.material.icons.filled.CallReceived
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.UserAvatar
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.DarkBorder
import com.example.ui.theme.DarkSurfaceHigh
import com.example.ui.theme.DarkSurfaceLow
import com.example.ui.theme.DarkSurfaceMedium
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.OledBlack
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

// —— Dummy data (UI only, no backend) ——

data class DummyChat(
    val id: String,
    val name: String,
    val avatarUrl: String? = null,
    val lastMessage: String,
    val timeLabel: String,
    val daysLeft: Int,
    val unread: Int = 0,
    val isOnline: Boolean = false
)

data class DummyMessage(
    val id: String,
    val text: String? = null,
    val isPhoto: Boolean = false,
    val isMine: Boolean,
    val time: String
)

data class DummyCall(
    val id: String,
    val name: String,
    val avatarUrl: String? = null,
    val type: String, // "audio" | "video"
    val direction: String, // "incoming" | "outgoing" | "missed"
    val timeLabel: String,
    val duration: String? = null,
    val daysLeft: Int
)

private val sampleChats = listOf(
    DummyChat("1", "Aarav Sharma", null, "Kal milte hain?", "2m", 6, unread = 2, isOnline = true),
    DummyChat("2", "Priya N.", null, "Photo bheji thi 📸", "18m", 5, unread = 0),
    DummyChat("3", "Rohan K.", null, "Call miss ho gaya tha", "1h", 4, unread = 1),
    DummyChat("4", "Meera", null, "Ok, noted 👍", "3h", 6),
    DummyChat("5", "Dev Studio", null, "Design ready hai", "Yesterday", 3),
    DummyChat("6", "Sneha", null, "Voice note suno", "Yesterday", 2, isOnline = true),
    DummyChat("7", "Kabir", null, "Location share kiya", "2d", 1)
)

private val sampleMessages = listOf(
    DummyMessage("m1", "Hey! Kaisa hai?", isMine = false, time = "10:12"),
    DummyMessage("m2", "Sab theek, tu bata", isMine = true, time = "10:13"),
    DummyMessage("m3", null, isPhoto = true, isMine = false, time = "10:15"),
    DummyMessage("m4", "Nice shot 🔥", isMine = true, time = "10:16"),
    DummyMessage("m5", "Kal milte hain?", isMine = false, time = "10:18"),
    DummyMessage("m6", "Haan, 6 baje cafe", isMine = true, time = "10:19")
)

private val sampleCalls = listOf(
    DummyCall("c1", "Aarav Sharma", null, "video", "outgoing", "12m", "4:22", 6),
    DummyCall("c2", "Priya N.", null, "audio", "incoming", "1h", "2:05", 5),
    DummyCall("c3", "Rohan K.", null, "audio", "missed", "3h", null, 4),
    DummyCall("c4", "Meera", null, "video", "outgoing", "Yesterday", "11:40", 6),
    DummyCall("c5", "Sneha", null, "audio", "incoming", "2d", "0:48", 2)
)

// Accent colors requested for this surface
private val PitchBlack = Color(0xFF0B0B0F)
private val CardCharcoal = Color(0xFF16161E)
private val AccentPurple = Color(0xFFA855F7)
private val AccentPurpleAlt = Color(0xFF9D4EDD)

enum class MessagesTab { CHATS, CALLS }

@Composable
fun MessagesScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableStateOf(MessagesTab.CHATS) }
    var searchQuery by remember { mutableStateOf("") }
    var openChat by remember { mutableStateOf<DummyChat?>(null) }
    var inCallWith by remember { mutableStateOf<DummyChat?>(null) }
    var isVideoCall by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PitchBlack)
    ) {
        when {
            inCallWith != null -> {
                ActiveCallScreen(
                    peer = inCallWith!!,
                    isVideo = isVideoCall,
                    onEnd = { inCallWith = null }
                )
            }
            openChat != null -> {
                ChatRoomScreen(
                    chat = openChat!!,
                    onBack = { openChat = null },
                    onAudioCall = {
                        isVideoCall = false
                        inCallWith = openChat
                    },
                    onVideoCall = {
                        isVideoCall = true
                        inCallWith = openChat
                    }
                )
            }
            else -> {
                MessagesInbox(
                    activeTab = activeTab,
                    onTabChange = { activeTab = it },
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    onClose = onClose,
                    onOpenChat = { openChat = it },
                    onStartCall = { chat, video ->
                        isVideoCall = video
                        inCallWith = chat
                    }
                )
            }
        }
    }
}

@Composable
private fun MessagesInbox(
    activeTab: MessagesTab,
    onTabChange: (MessagesTab) -> Unit,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onClose: () -> Unit,
    onOpenChat: (DummyChat) -> Unit,
    onStartCall: (DummyChat, Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = TextPrimary
                )
            }
            Text(
                text = "Messages",
                color = TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
        }

        // Search
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(CardCharcoal)
                .border(1.dp, DarkBorder, RoundedCornerShape(24.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                singleLine = true,
                textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp),
                cursorBrush = SolidColor(AccentPurple),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    if (searchQuery.isEmpty()) {
                        Text("Search chats or calls", color = TextMuted, fontSize = 14.sp)
                    }
                    inner()
                }
            )
        }

        Spacer(Modifier.height(12.dp))

        // Chats / Calls pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TabPill(
                label = "Chats",
                selected = activeTab == MessagesTab.CHATS,
                onClick = { onTabChange(MessagesTab.CHATS) }
            )
            TabPill(
                label = "Calls",
                selected = activeTab == MessagesTab.CALLS,
                onClick = { onTabChange(MessagesTab.CALLS) }
            )
        }

        Spacer(Modifier.height(12.dp))

        // 7-day auto-delete privacy banner
        PrivacyBanner(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        Spacer(Modifier.height(8.dp))

        AnimatedContent(
            targetState = activeTab,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "messagesTab"
        ) { tab ->
            when (tab) {
                MessagesTab.CHATS -> {
                    val filtered = sampleChats.filter {
                        searchQuery.isBlank() || it.name.contains(searchQuery, ignoreCase = true) ||
                            it.lastMessage.contains(searchQuery, ignoreCase = true)
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.id }) { chat ->
                            ChatListItem(
                                chat = chat,
                                onClick = { onOpenChat(chat) }
                            )
                        }
                    }
                }
                MessagesTab.CALLS -> {
                    val filtered = sampleCalls.filter {
                        searchQuery.isBlank() || it.name.contains(searchQuery, ignoreCase = true)
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.id }) { call ->
                            CallListItem(
                                call = call,
                                onClick = {
                                    val chat = sampleChats.find { it.name == call.name }
                                        ?: DummyChat(call.id, call.name, call.avatarUrl, "", "", call.daysLeft)
                                    onStartCall(chat, call.type == "video")
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) AccentPurple else CardCharcoal)
            .border(
                1.dp,
                if (selected) AccentPurple else DarkBorder,
                RoundedCornerShape(20.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            color = if (selected) OledBlack else TextSecondary,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun PrivacyBanner(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(CardCharcoal)
            .border(1.dp, AccentPurple.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(14.dp)
    ) {
        Text(
            text = "7-day auto-delete",
            color = AccentPurple,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Names & profiles stay. Chats, photos and call history auto-delete from servers after 7 days. You can still Save photos to your phone.",
            color = TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
    }
}

@Composable
private fun ChatListItem(chat: DummyChat, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            UserAvatar(imageUrl = chat.avatarUrl, name = chat.name, size = 52.dp)
            if (chat.isOnline) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(PitchBlack)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF22C55E))
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = chat.name,
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = chat.timeLabel,
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = chat.lastMessage,
                    color = TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (chat.unread > 0) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(AccentPurple)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = chat.unread.toString(),
                            color = OledBlack,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            DaysLeftChip(days = chat.daysLeft)
        }
    }
}

@Composable
private fun CallListItem(call: DummyCall, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        UserAvatar(imageUrl = call.avatarUrl, name = call.name, size = 48.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = call.name,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val dirIcon = when (call.direction) {
                    "missed" -> Icons.Default.CallEnd
                    "incoming" -> Icons.Default.CallReceived
                    else -> Icons.Default.CallMade
                }
                val dirColor = when (call.direction) {
                    "missed" -> Color(0xFFEF4444)
                    else -> TextMuted
                }
                Icon(
                    imageVector = dirIcon,
                    contentDescription = null,
                    tint = dirColor,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = buildString {
                        append(if (call.type == "video") "Video" else "Audio")
                        append(" · ")
                        append(call.timeLabel)
                        call.duration?.let { append(" · $it") }
                    },
                    color = if (call.direction == "missed") Color(0xFFEF4444) else TextSecondary,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.height(4.dp))
            DaysLeftChip(days = call.daysLeft)
        }
        IconButton(onClick = onClick) {
            Icon(
                imageVector = if (call.type == "video") Icons.Default.Videocam else Icons.Default.Call,
                contentDescription = "Call again",
                tint = AccentPurple
            )
        }
    }
}

@Composable
private fun DaysLeftChip(days: Int) {
    val label = when {
        days <= 0 -> "Expires soon"
        days == 1 -> "1d left"
        else -> "${days}d left"
    }
    Text(
        text = label,
        color = AccentPurpleAlt,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium
    )
}

@Composable
private fun ChatRoomScreen(
    chat: DummyChat,
    onBack: () -> Unit,
    onAudioCall: () -> Unit,
    onVideoCall: () -> Unit
) {
    var input by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CardCharcoal)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = TextPrimary
                )
            }
            UserAvatar(imageUrl = chat.avatarUrl, name = chat.name, size = 40.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = chat.name,
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (chat.isOnline) "Online · ${chat.daysLeft}d left" else "${chat.daysLeft}d left",
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
            IconButton(onClick = onAudioCall) {
                Icon(Icons.Default.Call, contentDescription = "Audio call", tint = TextPrimary)
            }
            IconButton(onClick = onVideoCall) {
                Icon(Icons.Default.Videocam, contentDescription = "Video call", tint = TextPrimary)
            }
        }

        // Messages
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
            reverseLayout = false
        ) {
            items(sampleMessages, key = { it.id }) { msg ->
                MessageBubble(msg)
                Spacer(Modifier.height(8.dp))
            }
        }

        // Input bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(CardCharcoal)
                    .border(1.dp, DarkBorder, CircleShape)
                    .clickable { /* UI only */ },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.PhotoCamera,
                    contentDescription = "Photo",
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(CardCharcoal)
                    .border(1.dp, DarkBorder, RoundedCornerShape(24.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(AccentPurple),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (input.isEmpty()) {
                            Text("Message…", color = TextMuted, fontSize = 14.sp)
                        }
                        inner()
                    }
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(listOf(AccentPurple, AccentPurpleAlt))
                    )
                    .clickable { input = "" /* UI only */ },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send",
                    tint = OledBlack,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun MessageBubble(msg: DummyMessage) {
    val align = if (msg.isMine) Alignment.CenterEnd else Alignment.CenterStart
    val bg = if (msg.isMine) AccentPurple.copy(alpha = 0.25f) else CardCharcoal
    val border = if (msg.isMine) AccentPurple.copy(alpha = 0.5f) else DarkBorder

    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = align) {
        Column(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(bg)
                .border(1.dp, border, RoundedCornerShape(16.dp))
                .padding(10.dp)
        ) {
            if (msg.isPhoto) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(DarkSurfaceHigh, DarkSurfaceMedium)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text("📷 Photo", color = TextSecondary, fontSize = 14.sp)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Save to Phone",
                    color = AccentPurple,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { /* UI only */ }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            } else {
                Text(
                    text = msg.text.orEmpty(),
                    color = TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 18.sp
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = msg.time,
                color = TextMuted,
                fontSize = 10.sp,
                modifier = Modifier.align(Alignment.End)
            )
        }
    }
}

@Composable
private fun ActiveCallScreen(
    peer: DummyChat,
    isVideo: Boolean,
    onEnd: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PitchBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Simulated video / avatar backdrop
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            UserAvatar(imageUrl = peer.avatarUrl, name = peer.name, size = 120.dp, showBorder = true)
            Spacer(Modifier.height(16.dp))
            Text(
                text = peer.name,
                color = TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (isVideo) "Video call · Connecting…" else "Audio call · Connecting…",
                color = TextSecondary,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Call history auto-deletes in ${peer.daysLeft}d",
                color = AccentPurpleAlt,
                fontSize = 12.sp
            )
        }

        // Controls
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CallControlButton(
                icon = Icons.Default.Mic,
                label = "Mute",
                onClick = {}
            )
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFEF4444))
                    .clickable(onClick = onEnd),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.CallEnd,
                    contentDescription = "End call",
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
            CallControlButton(
                icon = if (isVideo) Icons.Default.Videocam else Icons.Default.Call,
                label = if (isVideo) "Camera" else "Speaker",
                onClick = {}
            )
        }

        IconButton(
            onClick = onEnd,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
        ) {
            Icon(Icons.Default.Close, contentDescription = "Close", tint = TextPrimary)
        }
    }
}

@Composable
private fun CallControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(CardCharcoal)
                .border(1.dp, DarkBorder, CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = TextPrimary, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = TextMuted, fontSize = 11.sp)
    }
}
