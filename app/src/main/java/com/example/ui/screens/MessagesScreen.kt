package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OledBlack
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private val PitchBlack = Color(0xFF0B0B0F)
private val CardCharcoal = Color(0xFF16161E)
private val AccentPurple = Color(0xFFA855F7)
private val AccentPurpleAlt = Color(0xFF9D4EDD)
private val DarkBorder = Color(0xFF2C2C3D)

private data class UserColorTheme(
    val nameColor: Color,
    val avatarStart: Color,
    val avatarEnd: Color,
    val softTint: Color
)

private val themeCyan = UserColorTheme(Color(0xFF22D3EE), Color(0xFF06B6D4), Color(0xFF22D3EE), Color(0x3322D3EE))
private val themeMagenta = UserColorTheme(Color(0xFFF472B6), Color(0xFFEC4899), Color(0xFFF9A8D4), Color(0x33F472B6))
private val themeAmber = UserColorTheme(Color(0xFFFBBF24), Color(0xFFF59E0B), Color(0xFFFDE68A), Color(0x33FBBF24))
private val themeMint = UserColorTheme(Color(0xFF34D399), Color(0xFF10B981), Color(0xFF6EE7B7), Color(0x3334D399))
private val themeCoral = UserColorTheme(Color(0xFFFB7185), Color(0xFFF43F5E), Color(0xFFFDA4AF), Color(0x33FB7185))
private val themeViolet = UserColorTheme(Color(0xFFC084FC), Color(0xFFA855F7), Color(0xFFDDD6FE), Color(0x33C084FC))
private val themeSky = UserColorTheme(Color(0xFF38BDF8), Color(0xFF0EA5E9), Color(0xFF7DD3FC), Color(0x3338BDF8))

private val userThemes = mapOf(
    "Aarav Sharma" to themeCyan,
    "Priya N." to themeMagenta,
    "Rohan K." to themeAmber,
    "Meera" to themeMint,
    "Dev Studio" to themeCoral,
    "Sneha" to themeViolet,
    "Kabir" to themeSky
)

private fun themeFor(name: String) = userThemes[name] ?: themeViolet

data class DummyChat(
    val id: String, val name: String, val avatarUrl: String? = null,
    val lastMessage: String, val timeLabel: String, val daysLeft: Int,
    val unread: Int = 0, val isOnline: Boolean = false
)

data class DummyMessage(
    val id: String, val text: String? = null, val isPhoto: Boolean = false,
    val isMine: Boolean, val time: String
)

data class DummyCall(
    val id: String, val name: String, val avatarUrl: String? = null,
    val type: String, val direction: String, val timeLabel: String,
    val duration: String? = null, val daysLeft: Int
)

private val sampleChats = listOf(
    DummyChat("1", "Aarav Sharma", null, "Kal milte hain?", "2m", 6, unread = 2, isOnline = true),
    DummyChat("2", "Priya N.", null, "Photo bheji thi 📸", "18m", 5),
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

enum class MessagesTab { CHATS, CALLS }

@Composable
fun MessagesScreen(onClose: () -> Unit, modifier: Modifier = Modifier) {
    var activeTab by remember { mutableStateOf(MessagesTab.CHATS) }
    var searchQuery by remember { mutableStateOf("") }
    var openChat by remember { mutableStateOf<DummyChat?>(null) }
    var inCallWith by remember { mutableStateOf<DummyChat?>(null) }
    var isVideoCall by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        when {
            inCallWith != null -> ActiveCallScreen(inCallWith!!, isVideoCall) { inCallWith = null }
            openChat != null -> ChatRoomScreen(
                chat = openChat!!,
                onBack = { openChat = null },
                onAudioCall = { isVideoCall = false; inCallWith = openChat },
                onVideoCall = { isVideoCall = true; inCallWith = openChat }
            )
            else -> MessagesInbox(
                activeTab, { activeTab = it }, searchQuery, { searchQuery = it }, onClose,
                { openChat = it },
                { chat, video -> isVideoCall = video; inCallWith = chat }
            )
        }
    }
}

@Composable
private fun ColorfulAvatar(name: String, size: Dp, showOnline: Boolean = false) {
    val theme = themeFor(name)
    val initials = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }.ifBlank { "?" }
    Box {
        Box(
            modifier = Modifier.size(size).clip(CircleShape)
                .background(Brush.linearGradient(listOf(theme.avatarStart, theme.avatarEnd))),
            contentAlignment = Alignment.Center
        ) {
            Text(initials, color = Color.Black, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.36f).sp)
        }
        if (showOnline) {
            Box(
                modifier = Modifier.align(Alignment.BottomEnd).size(12.dp).clip(CircleShape)
                    .background(PitchBlack).padding(2.dp).clip(CircleShape).background(Color(0xFF22C55E))
            )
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
    Box(
        modifier = Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF1A0B2E), PitchBlack, Color(0xFF0B1520)))
        )
    ) {
        Box(Modifier.align(Alignment.TopEnd).size(180.dp).background(
            Brush.radialGradient(listOf(Color(0x44A855F7), Color.Transparent))
        ))
        Box(Modifier.align(Alignment.BottomStart).size(160.dp).background(
            Brush.radialGradient(listOf(Color(0x3322D3EE), Color.Transparent))
        ))

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary)
                }
                Text("Messages", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(24.dp))
                    .background(CardCharcoal.copy(alpha = 0.85f)).border(1.dp, Color(0x44A855F7), RoundedCornerShape(24.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Search, null, tint = TextMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = searchQuery, onValueChange = onSearchChange, singleLine = true,
                    textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(AccentPurple), modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (searchQuery.isEmpty()) Text("Search chats or calls", color = TextMuted, fontSize = 14.sp)
                        inner()
                    }
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TabPill("Chats", activeTab == MessagesTab.CHATS) { onTabChange(MessagesTab.CHATS) }
                TabPill("Calls", activeTab == MessagesTab.CALLS) { onTabChange(MessagesTab.CALLS) }
            }
            Spacer(Modifier.height(12.dp))
            PrivacyBanner(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            Spacer(Modifier.height(8.dp))

            AnimatedContent(activeTab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "messagesTab") { tab ->
                when (tab) {
                    MessagesTab.CHATS -> {
                        val filtered = sampleChats.filter {
                            searchQuery.isBlank() || it.name.contains(searchQuery, true) || it.lastMessage.contains(searchQuery, true)
                        }
                        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
                            items(filtered, key = { it.id }) { ChatListItem(it) { onOpenChat(it) } }
                        }
                    }
                    MessagesTab.CALLS -> {
                        val filtered = sampleCalls.filter { searchQuery.isBlank() || it.name.contains(searchQuery, true) }
                        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
                            items(filtered, key = { it.id }) { call ->
                                CallListItem(call) {
                                    val chat = sampleChats.find { it.name == call.name }
                                        ?: DummyChat(call.id, call.name, call.avatarUrl, "", "", call.daysLeft)
                                    onStartCall(chat, call.type == "video")
                                }
                            }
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
        Modifier.clip(RoundedCornerShape(20.dp))
            .background(if (selected) Brush.horizontalGradient(listOf(AccentPurple, AccentPurpleAlt))
            else Brush.horizontalGradient(listOf(CardCharcoal, CardCharcoal)))
            .border(1.dp, if (selected) AccentPurple else DarkBorder, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 8.dp)
    ) {
        Text(label, color = if (selected) OledBlack else TextSecondary, fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
private fun PrivacyBanner(modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(CardCharcoal.copy(alpha = 0.9f))
            .border(1.dp, AccentPurple.copy(alpha = 0.45f), RoundedCornerShape(14.dp)).padding(14.dp)
    ) {
        Text("7-day auto-delete", color = AccentPurple, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            "Names & profiles stay. Chats, photos and call history auto-delete from servers after 7 days. You can still Save photos to your phone.",
            color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp
        )
    }
}

@Composable
private fun ChatListItem(chat: DummyChat, onClick: () -> Unit) {
    val theme = themeFor(chat.name)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(14.dp))
            .background(theme.softTint).border(1.dp, theme.nameColor.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ColorfulAvatar(chat.name, 52.dp, chat.isOnline)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(chat.name, color = theme.nameColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(chat.timeLabel, color = TextMuted, fontSize = 11.sp)
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(chat.lastMessage, color = TextSecondary, fontSize = 13.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (chat.unread > 0) {
                    Box(Modifier.clip(CircleShape).background(theme.nameColor).padding(horizontal = 7.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center) {
                        Text(chat.unread.toString(), color = OledBlack, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            DaysLeftChip(chat.daysLeft)
        }
    }
}

@Composable
private fun CallListItem(call: DummyCall, onClick: () -> Unit) {
    val theme = themeFor(call.name)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(14.dp))
            .background(theme.softTint).border(1.dp, theme.nameColor.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ColorfulAvatar(call.name, 48.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(call.name, color = theme.nameColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val dirIcon = when (call.direction) {
                    "missed" -> Icons.Default.CallEnd
                    "incoming" -> Icons.Default.CallReceived
                    else -> Icons.Default.CallMade
                }
                val dirColor = if (call.direction == "missed") Color(0xFFEF4444) else TextMuted
                Icon(dirIcon, null, tint = dirColor, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    buildString {
                        append(if (call.type == "video") "Video" else "Audio")
                        append(" · "); append(call.timeLabel)
                        call.duration?.let { append(" · $it") }
                    },
                    color = if (call.direction == "missed") Color(0xFFEF4444) else TextSecondary, fontSize = 12.sp
                )
            }
            Spacer(Modifier.height(4.dp))
            DaysLeftChip(call.daysLeft)
        }
        IconButton(onClick = onClick) {
            Icon(if (call.type == "video") Icons.Default.Videocam else Icons.Default.Call, "Call again", tint = theme.nameColor)
        }
    }
}

@Composable
private fun DaysLeftChip(days: Int) {
    Text(when { days <= 0 -> "Expires soon"; days == 1 -> "1d left"; else -> "${days}d left" },
        color = AccentPurpleAlt, fontSize = 11.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun ChatRoomScreen(chat: DummyChat, onBack: () -> Unit, onAudioCall: () -> Unit, onVideoCall: () -> Unit) {
    var input by remember { mutableStateOf("") }
    val theme = themeFor(chat.name)

    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(theme.avatarStart.copy(alpha = 0.22f), PitchBlack, theme.avatarEnd.copy(alpha = 0.12f)))
        )
    ) {
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(200.dp).background(
            Brush.radialGradient(listOf(theme.softTint, Color.Transparent))
        ))

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().background(CardCharcoal.copy(alpha = 0.75f))
                    .border(1.dp, theme.nameColor.copy(alpha = 0.2f)).padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary) }
                ColorfulAvatar(chat.name, 40.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(chat.name, color = theme.nameColor, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (chat.isOnline) "Online · ${chat.daysLeft}d left" else "${chat.daysLeft}d left",
                        color = TextMuted, fontSize = 11.sp)
                }
                IconButton(onClick = onAudioCall) { Icon(Icons.Default.Call, "Audio call", tint = theme.nameColor) }
                IconButton(onClick = onVideoCall) { Icon(Icons.Default.Videocam, "Video call", tint = theme.nameColor) }
            }

            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                items(sampleMessages, key = { it.id }) { msg ->
                    MessageBubble(msg, theme)
                    Spacer(Modifier.height(8.dp))
                }
            }

            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(CardCharcoal)
                        .border(1.dp, theme.nameColor.copy(alpha = 0.35f), CircleShape).clickable { },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.PhotoCamera, "Photo", tint = theme.nameColor, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(CardCharcoal.copy(alpha = 0.9f))
                        .border(1.dp, theme.nameColor.copy(alpha = 0.3f), RoundedCornerShape(24.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = input, onValueChange = { input = it }, singleLine = true,
                        textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(theme.nameColor), modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (input.isEmpty()) Text("Message…", color = TextMuted, fontSize = 14.sp)
                            inner()
                        }
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.size(40.dp).clip(CircleShape)
                        .background(Brush.linearGradient(listOf(theme.avatarStart, theme.avatarEnd)))
                        .clickable { input = "" },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = OledBlack, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(msg: DummyMessage, peerTheme: UserColorTheme) {
    val align = if (msg.isMine) Alignment.CenterEnd else Alignment.CenterStart
    val bg = if (msg.isMine) AccentPurple.copy(alpha = 0.28f) else peerTheme.softTint.copy(alpha = 0.55f)
    val border = if (msg.isMine) AccentPurple.copy(alpha = 0.5f) else peerTheme.nameColor.copy(alpha = 0.35f)

    Box(Modifier.fillMaxWidth(), contentAlignment = align) {
        Column(
            Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(16.dp)).background(bg)
                .border(1.dp, border, RoundedCornerShape(16.dp)).padding(10.dp)
        ) {
            if (msg.isPhoto) {
                Box(
                    Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(12.dp))
                        .background(Brush.linearGradient(listOf(
                            peerTheme.avatarStart.copy(alpha = 0.4f), peerTheme.avatarEnd.copy(alpha = 0.25f)
                        ))),
                    contentAlignment = Alignment.Center
                ) { Text("📷 Photo", color = TextPrimary, fontSize = 14.sp) }
                Spacer(Modifier.height(6.dp))
                Text("Save to Phone", color = peerTheme.nameColor, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { }.padding(horizontal = 6.dp, vertical = 2.dp))
            } else {
                Text(msg.text.orEmpty(), color = TextPrimary, fontSize = 14.sp, lineHeight = 18.sp)
            }
            Spacer(Modifier.height(4.dp))
            Text(msg.time, color = TextMuted, fontSize = 10.sp, modifier = Modifier.align(Alignment.End))
        }
    }
}

@Composable
private fun ActiveCallScreen(peer: DummyChat, isVideo: Boolean, onEnd: () -> Unit) {
    val theme = themeFor(peer.name)
    val bgBrush = if (isVideo) {
        Brush.verticalGradient(listOf(Color(0xFF2E0A2E), Color(0xFF1A0520), Color(0xFF0B0B0F)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFF0A1F2E), Color(0xFF051820), Color(0xFF0B0B0F)))
    }
    val glowColor = if (isVideo) Color(0x55EC4899) else Color(0x4422D3EE)
    val accent = if (isVideo) Color(0xFFF472B6) else Color(0xFF22D3EE)

    Box(Modifier.fillMaxSize().background(bgBrush).statusBarsPadding().navigationBarsPadding()) {
        Box(Modifier.align(Alignment.Center).size(280.dp).background(
            Brush.radialGradient(listOf(glowColor, Color.Transparent))
        ))
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            ColorfulAvatar(peer.name, 120.dp)
            Spacer(Modifier.height(16.dp))
            Text(peer.name, color = theme.nameColor, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(if (isVideo) "Video call · Connecting…" else "Audio call · Connecting…", color = TextSecondary, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            Text("Call history auto-deletes in ${peer.daysLeft}d", color = theme.nameColor.copy(alpha = 0.85f), fontSize = 12.sp)
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
            CallControlButton(Icons.Default.Mic, "Mute", accent) {}
            Box(Modifier.size(64.dp).clip(CircleShape).background(Color(0xFFEF4444)).clickable(onClick = onEnd),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Default.CallEnd, "End call", tint = Color.White, modifier = Modifier.size(28.dp))
            }
            CallControlButton(if (isVideo) Icons.Default.Videocam else Icons.Default.Call,
                if (isVideo) "Camera" else "Speaker", accent) {}
        }
        IconButton(onClick = onEnd, modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
            Icon(Icons.Default.Close, "Close", tint = TextPrimary)
        }
    }
}

@Composable
private fun CallControlButton(icon: ImageVector, label: String, accent: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(CardCharcoal)
                .border(1.dp, accent.copy(alpha = 0.5f), CircleShape).clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) { Icon(icon, label, tint = accent, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.height(6.dp))
        Text(label, color = TextMuted, fontSize = 11.sp)
    }
}
