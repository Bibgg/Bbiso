package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val PitchBlack = Color(0xFF0B0B0F)
private val CardCharcoal = Color(0xFF16161E)
private val AccentPurple = Color(0xFFA855F7)
private val AccentPurpleAlt = Color(0xFF9D4EDD)
private val DarkBorder = Color(0xFF2C2C3D)

private data class UserColorTheme(val nameColor: Color, val avatarStart: Color, val avatarEnd: Color)
private val themeCyan = UserColorTheme(Color(0xFF22D3EE), Color(0xFF06B6D4), Color(0xFF67E8F9))
private val themeMagenta = UserColorTheme(Color(0xFFF472B6), Color(0xFFEC4899), Color(0xFFF9A8D4))
private val themeAmber = UserColorTheme(Color(0xFFFBBF24), Color(0xFFF59E0B), Color(0xFFFDE68A))
private val themeMint = UserColorTheme(Color(0xFF34D399), Color(0xFF10B981), Color(0xFF6EE7B7))
private val themeCoral = UserColorTheme(Color(0xFFFB7185), Color(0xFFF43F5E), Color(0xFFFDA4AF))
private val themeViolet = UserColorTheme(Color(0xFFC084FC), Color(0xFFA855F7), Color(0xFFDDD6FE))
private val themeSky = UserColorTheme(Color(0xFF38BDF8), Color(0xFF0EA5E9), Color(0xFF7DD3FC))
private val userThemes = mapOf(
    "Aarav Sharma" to themeCyan, "Priya N." to themeMagenta, "Rohan K." to themeAmber,
    "Meera" to themeMint, "Dev Studio" to themeCoral, "Sneha" to themeViolet, "Kabir" to themeSky
)
private fun themeFor(name: String) = userThemes[name] ?: themeViolet

enum class BgAnimType { RAINBOW_FLOW, AURORA_WAVE, SOFT_PULSE }
enum class BgPalette { AURORA, RAINBOW, SUNSET, MINT }
private fun paletteColors(p: BgPalette): List<Color> = when (p) {
    BgPalette.AURORA -> listOf(Color(0xFFA855F7), Color(0xFF22D3EE), Color(0xFF3B82F6), Color(0xFFF472B6))
    BgPalette.RAINBOW -> listOf(Color(0xFFF472B6), Color(0xFFFBBF24), Color(0xFF22D3EE), Color(0xFF3B82F6), Color(0xFFA855F7), Color(0xFF34D399))
    BgPalette.SUNSET -> listOf(Color(0xFFF43F5E), Color(0xFFFB7185), Color(0xFFF59E0B), Color(0xFFF472B6))
    BgPalette.MINT -> listOf(Color(0xFF10B981), Color(0xFF34D399), Color(0xFF22D3EE), Color(0xFF6EE7B7))
}

data class DummyChat(val id: String, val name: String, val avatarUrl: String? = null, val lastMessage: String, val timeLabel: String, val daysLeft: Int, val unread: Int = 0, val isOnline: Boolean = false)
data class DummyMessage(val id: String, val text: String? = null, val isPhoto: Boolean = false, val isFile: Boolean = false, val fileName: String? = null, val fileSize: String? = null, val isMine: Boolean, val time: String)
data class DummyCall(val id: String, val name: String, val avatarUrl: String? = null, val type: String, val direction: String, val timeLabel: String, val duration: String? = null, val daysLeft: Int)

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
    DummyMessage("m5", null, isFile = true, fileName = "app-debug.apk", fileSize = "28.4 MB", isMine = true, time = "10:17"),
    DummyMessage("m6", "Kal milte hain?", isMine = false, time = "10:18"),
    DummyMessage("m7", "Haan, 6 baje cafe", isMine = true, time = "10:19")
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
    var animType by remember { mutableStateOf(BgAnimType.RAINBOW_FLOW) }
    var palette by remember { mutableStateOf(BgPalette.AURORA) }
    var showBgPicker by remember { mutableStateOf(false) }
    Box(modifier = modifier.fillMaxSize()) {
        when {
            inCallWith != null -> ActiveCallScreen(inCallWith!!, isVideoCall, animType, palette) { inCallWith = null }
            openChat != null -> ChatRoomScreen(openChat!!, animType, palette, { openChat = null },
                { isVideoCall = false; inCallWith = openChat }, { isVideoCall = true; inCallWith = openChat }, { showBgPicker = true })
            else -> MessagesInbox(activeTab, { activeTab = it }, searchQuery, { searchQuery = it }, onClose,
                { openChat = it }, { chat, video -> isVideoCall = video; inCallWith = chat }, animType, palette, { showBgPicker = true })
        }
        if (showBgPicker) BgStylePicker(animType, palette, { animType = it }, { palette = it }) { showBgPicker = false }
    }
}

@Composable
private fun AnimatedMessagesBackground(animType: BgAnimType, palette: BgPalette, modifier: Modifier = Modifier) {
    val infinite = rememberInfiniteTransition(label = "flowBg")
    val flow by infinite.animateFloat(0f, (2f * PI).toFloat(), infiniteRepeatable(tween(12000, easing = LinearEasing), RepeatMode.Restart), "flow")
    val drift by infinite.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse), "drift")
    val glow by infinite.animateFloat(0.45f, 0.95f, infiniteRepeatable(tween(3500, easing = LinearEasing), RepeatMode.Reverse), "glow")
    val colors = paletteColors(palette)
    Box(modifier.fillMaxSize().background(PitchBlack)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            when (animType) {
                BgAnimType.RAINBOW_FLOW -> {
                    val bands = minOf(6, colors.size)
                    for (i in 0 until bands) {
                        val c = colors[i % colors.size]
                        val baseY = h * (0.12f + i * 0.14f) + sin(flow + i * 0.9f) * h * 0.06f + (drift - 0.5f) * h * 0.08f
                        val amp = h * (0.04f + (i % 3) * 0.015f)
                        val path = Path(); val steps = 36
                        for (s in 0..steps) {
                            val x = w * s / steps.toFloat()
                            val y = baseY + sin(flow * 1.2f + s * 0.28f + i) * amp + cos(flow * 0.7f + s * 0.15f) * amp * 0.4f
                            if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        val a = (0.35f + glow * 0.4f) * (0.85f - i * 0.06f)
                        drawPath(path, c.copy(alpha = a.coerceIn(0.2f, 0.85f)), style = Stroke(width = 10f + i * 3f, cap = StrokeCap.Round))
                        drawPath(path, brush = Brush.verticalGradient(listOf(c.copy(alpha = a * 0.25f), Color.Transparent)), style = Stroke(width = 36f + i * 6f, cap = StrokeCap.Round))
                    }
                    drawRect(brush = Brush.verticalGradient(listOf(colors[0].copy(alpha = glow * 0.12f), Color.Transparent, colors[1 % colors.size].copy(alpha = glow * 0.1f))))
                }
                BgAnimType.AURORA_WAVE -> {
                    val layers = minOf(4, colors.size)
                    for (i in 0 until layers) {
                        val c = colors[i % colors.size]
                        val baseY = h * (0.2f + i * 0.18f) + sin(flow * 0.8f + i) * h * 0.1f + (drift - 0.5f) * h * 0.12f
                        val amp = h * (0.08f + i * 0.02f)
                        val path = Path(); val steps = 32
                        path.moveTo(-20f, baseY)
                        for (s in 0..steps) {
                            val x = w * s / steps.toFloat()
                            val y = baseY + sin(flow * 0.9f + s * 0.2f + i * 1.3f) * amp + cos(flow * 0.5f + s * 0.12f) * amp * 0.5f
                            path.lineTo(x, y)
                        }
                        path.lineTo(w + 20f, h); path.lineTo(-20f, h); path.close()
                        val a = (0.18f + glow * 0.28f) * (1f - i * 0.12f)
                        drawPath(path, brush = Brush.verticalGradient(listOf(c.copy(alpha = a), c.copy(alpha = a * 0.35f), Color.Transparent)))
                    }
                    for (i in 0 until 3) {
                        val cx = w * (0.2f + i * 0.3f) + cos(flow + i) * w * 0.08f
                        val cy = h * (0.3f + drift * 0.2f + i * 0.1f) + sin(flow * 0.7f + i) * h * 0.08f
                        val r = w * (0.18f + glow * 0.08f)
                        drawCircle(brush = Brush.radialGradient(listOf(colors[i % colors.size].copy(alpha = 0.22f + glow * 0.18f), Color.Transparent), center = Offset(cx, cy), radius = r), radius = r, center = Offset(cx, cy))
                    }
                }
                BgAnimType.SOFT_PULSE -> {
                    val streams = minOf(5, colors.size)
                    for (i in 0 until streams) {
                        val c = colors[i % colors.size]
                        val xCenter = w * (0.12f + i * 0.18f)
                        val path = Path(); val steps = 28
                        val yShift = (drift - 0.5f) * h * 0.25f + sin(flow + i) * h * 0.05f
                        for (s in 0..steps) {
                            val t = s / steps.toFloat()
                            val x = xCenter + sin(flow * 1.1f + t * 4f + i) * w * 0.06f
                            val y = h * t + yShift
                            if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        val a = 0.25f + glow * 0.5f
                        drawPath(path, c.copy(alpha = a * 0.7f), style = Stroke(width = 8f + glow * 10f, cap = StrokeCap.Round))
                        drawPath(path, c.copy(alpha = a * 0.25f), style = Stroke(width = 28f + glow * 16f, cap = StrokeCap.Round))
                    }
                    val cx = w * 0.5f; val cy = h * (0.45f + (drift - 0.5f) * 0.15f); val r = w * (0.35f + glow * 0.15f)
                    drawCircle(brush = Brush.radialGradient(listOf(colors[0].copy(alpha = glow * 0.28f), Color.Transparent), center = Offset(cx, cy), radius = r), radius = r, center = Offset(cx, cy))
                }
            }
        }
    }
}

@Composable
private fun BgStylePicker(animType: BgAnimType, palette: BgPalette, onAnimType: (BgAnimType) -> Unit, onPalette: (BgPalette) -> Unit, onDismiss: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable { onDismiss() }) {
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(CardCharcoal).border(1.dp, AccentPurple.copy(alpha = 0.4f), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .clickable(enabled = false) {}.padding(20.dp).navigationBarsPadding()) {
            Text("Background style", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text("Animation", color = TextSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf(BgAnimType.RAINBOW_FLOW to "Rainbow Flow", BgAnimType.AURORA_WAVE to "Aurora Wave", BgAnimType.SOFT_PULSE to "Soft Pulse").forEach { (type, label) ->
                    val sel = animType == type
                    Box(Modifier.clip(RoundedCornerShape(16.dp)).background(if (sel) AccentPurple else PitchBlack)
                        .border(1.dp, if (sel) AccentPurple else DarkBorder, RoundedCornerShape(16.dp))
                        .clickable { onAnimType(type) }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Text(label, color = if (sel) OledBlack else TextSecondary, fontSize = 12.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Colors", color = TextSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf(BgPalette.AURORA to "Aurora", BgPalette.RAINBOW to "Rainbow", BgPalette.SUNSET to "Sunset", BgPalette.MINT to "Mint").forEach { (p, label) ->
                    val sel = palette == p
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(Brush.linearGradient(paletteColors(p).take(3)))
                            .border(2.dp, if (sel) Color.White else DarkBorder, CircleShape).clickable { onPalette(p) })
                        Spacer(Modifier.height(4.dp))
                        Text(label, color = if (sel) TextPrimary else TextMuted, fontSize = 11.sp)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(AccentPurple).clickable { onDismiss() }.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                Text("Done", color = OledBlack, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun ColorfulAvatar(name: String, size: Dp, showOnline: Boolean = false) {
    val theme = themeFor(name)
    val initials = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercaseChar().toString() }.ifBlank { "?" }
    Box {
        Box(Modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(theme.avatarStart, theme.avatarEnd))), contentAlignment = Alignment.Center) {
            Text(initials, color = Color.Black, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.36f).sp)
        }
        if (showOnline) Box(Modifier.align(Alignment.BottomEnd).size(12.dp).clip(CircleShape).background(PitchBlack).padding(2.dp).clip(CircleShape).background(Color(0xFF22C55E)))
    }
}

@Composable
private fun MessagesInbox(
    activeTab: MessagesTab, onTabChange: (MessagesTab) -> Unit, searchQuery: String, onSearchChange: (String) -> Unit,
    onClose: () -> Unit, onOpenChat: (DummyChat) -> Unit, onStartCall: (DummyChat, Boolean) -> Unit,
    animType: BgAnimType, palette: BgPalette, onOpenBgPicker: () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        AnimatedMessagesBackground(animType, palette)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary) }
                Text("Messages", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = onOpenBgPicker) { Icon(Icons.Default.Palette, "Background style", tint = AccentPurple) }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(24.dp)).background(CardCharcoal.copy(alpha = 0.94f))
                .border(1.dp, Color(0x55A855F7), RoundedCornerShape(24.dp)).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Search, null, tint = TextMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                BasicTextField(value = searchQuery, onValueChange = onSearchChange, singleLine = true,
                    textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp), cursorBrush = SolidColor(AccentPurple),
                    modifier = Modifier.weight(1f), decorationBox = { inner -> if (searchQuery.isEmpty()) Text("Search chats or calls", color = TextMuted, fontSize = 14.sp); inner() })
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
                        val filtered = sampleChats.filter { searchQuery.isBlank() || it.name.contains(searchQuery, true) || it.lastMessage.contains(searchQuery, true) }
                        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
                            items(filtered, key = { it.id }) { ChatListItem(it) { onOpenChat(it) } }
                        }
                    }
                    MessagesTab.CALLS -> {
                        val filtered = sampleCalls.filter { searchQuery.isBlank() || it.name.contains(searchQuery, true) }
                        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
                            items(filtered, key = { it.id }) { call ->
                                CallListItem(call) {
                                    val chat = sampleChats.find { it.name == call.name } ?: DummyChat(call.id, call.name, call.avatarUrl, "", "", call.daysLeft)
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
    Box(Modifier.clip(RoundedCornerShape(20.dp))
        .background(if (selected) Brush.horizontalGradient(listOf(AccentPurple, AccentPurpleAlt)) else Brush.horizontalGradient(listOf(CardCharcoal.copy(alpha = 0.94f), CardCharcoal.copy(alpha = 0.94f))))
        .border(1.dp, if (selected) AccentPurple else DarkBorder, RoundedCornerShape(20.dp))
        .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 8.dp)) {
        Text(label, color = if (selected) OledBlack else TextSecondary, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
private fun PrivacyBanner(modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(CardCharcoal.copy(alpha = 0.95f))
        .border(1.dp, AccentPurple.copy(alpha = 0.5f), RoundedCornerShape(14.dp)).padding(14.dp)) {
        Text("7-day auto-delete", color = AccentPurple, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text("Names stay. Chats, photos & calls auto-delete after 7 days. Save photos to phone anytime.", color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun ChatListItem(chat: DummyChat, onClick: () -> Unit) {
    val theme = themeFor(chat.name)
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(14.dp))
        .background(CardCharcoal.copy(alpha = 0.92f)).border(1.dp, theme.nameColor.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
        .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        ColorfulAvatar(chat.name, 52.dp, chat.isOnline)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(chat.name, color = theme.nameColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(chat.timeLabel, color = TextMuted, fontSize = 11.sp)
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(chat.lastMessage, color = TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (chat.unread > 0) Box(Modifier.clip(CircleShape).background(theme.nameColor).padding(horizontal = 7.dp, vertical = 2.dp), contentAlignment = Alignment.Center) {
                    Text(chat.unread.toString(), color = OledBlack, fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(14.dp))
        .background(CardCharcoal.copy(alpha = 0.92f)).border(1.dp, theme.nameColor.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
        .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        ColorfulAvatar(call.name, 48.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(call.name, color = theme.nameColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val dirIcon = when (call.direction) { "missed" -> Icons.Default.CallEnd; "incoming" -> Icons.Default.CallReceived; else -> Icons.Default.CallMade }
                val dirColor = if (call.direction == "missed") Color(0xFFEF4444) else TextMuted
                Icon(dirIcon, null, tint = dirColor, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(buildString { append(if (call.type == "video") "Video" else "Audio"); append(" · "); append(call.timeLabel); call.duration?.let { append(" · $it") } },
                    color = if (call.direction == "missed") Color(0xFFEF4444) else TextSecondary, fontSize = 12.sp)
            }
            Spacer(Modifier.height(4.dp))
            DaysLeftChip(call.daysLeft)
        }
        IconButton(onClick = onClick) { Icon(if (call.type == "video") Icons.Default.Videocam else Icons.Default.Call, "Call again", tint = theme.nameColor) }
    }
}

@Composable
private fun DaysLeftChip(days: Int) {
    Text(when { days <= 0 -> "Expires soon"; days == 1 -> "1d left"; else -> "${days}d left" }, color = AccentPurpleAlt, fontSize = 11.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun ChatRoomScreen(
    chat: DummyChat, animType: BgAnimType, palette: BgPalette,
    onBack: () -> Unit, onAudioCall: () -> Unit, onVideoCall: () -> Unit, onOpenBgPicker: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    var showAttach by remember { mutableStateOf(false) }
    var isRecording by remember { mutableStateOf(false) }
    val theme = themeFor(chat.name)
    val messages = remember { mutableStateListOf<DummyMessage>().also { it.addAll(sampleMessages) } }
    Box(Modifier.fillMaxSize()) {
        AnimatedMessagesBackground(animType, palette)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().background(CardCharcoal.copy(alpha = 0.94f)).border(1.dp, theme.nameColor.copy(alpha = 0.3f)).padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary) }
                ColorfulAvatar(chat.name, 40.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(chat.name, color = theme.nameColor, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (chat.isOnline) "Online · ${chat.daysLeft}d left" else "${chat.daysLeft}d left", color = TextMuted, fontSize = 11.sp)
                }
                IconButton(onClick = onOpenBgPicker) { Icon(Icons.Default.Palette, "Background", tint = theme.nameColor) }
                IconButton(onClick = onAudioCall) { Icon(Icons.Default.Call, "Audio call", tint = theme.nameColor) }
                IconButton(onClick = onVideoCall) { Icon(Icons.Default.Videocam, "Video call", tint = theme.nameColor) }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                items(messages, key = { it.id }) { msg -> MessageBubble(msg, theme); Spacer(Modifier.height(8.dp)) }
            }
            Column(Modifier.fillMaxWidth().background(CardCharcoal.copy(alpha = 0.96f)).border(1.dp, theme.nameColor.copy(alpha = 0.2f)).padding(horizontal = 8.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(if (showAttach) theme.nameColor.copy(alpha = 0.25f) else PitchBlack)
                        .border(1.dp, theme.nameColor.copy(alpha = 0.45f), CircleShape).clickable { showAttach = !showAttach }, contentAlignment = Alignment.Center) {
                        Icon(if (showAttach) Icons.Default.Close else Icons.Default.Add, "Attach", tint = theme.nameColor, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.size(36.dp).clip(CircleShape).background(PitchBlack).border(1.dp, DarkBorder, CircleShape).clickable {
                        messages.add(DummyMessage(id = "p${messages.size}", isPhoto = true, isMine = true, time = "Now"))
                    }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Image, "Gallery", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.size(36.dp).clip(CircleShape).background(PitchBlack).border(1.dp, DarkBorder, CircleShape).clickable {
                        messages.add(DummyMessage(id = "c${messages.size}", isPhoto = true, isMine = true, time = "Now"))
                    }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.PhotoCamera, "Camera", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Row(Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(PitchBlack).border(1.dp, theme.nameColor.copy(alpha = 0.35f), RoundedCornerShape(22.dp)).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicTextField(value = input, onValueChange = { input = it }, singleLine = true, textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp),
                            cursorBrush = SolidColor(theme.nameColor), modifier = Modifier.weight(1f),
                            decorationBox = { inner -> if (input.isEmpty()) Text("Message…", color = TextMuted, fontSize = 14.sp); inner() })
                    }
                    Spacer(Modifier.width(6.dp))
                    val canSend = input.isNotBlank()
                    Box(Modifier.size(40.dp).clip(CircleShape).background(if (canSend || isRecording) Brush.linearGradient(listOf(theme.avatarStart, theme.avatarEnd)) else Brush.linearGradient(listOf(CardCharcoal, CardCharcoal)))
                        .border(1.dp, theme.nameColor.copy(alpha = 0.4f), CircleShape).clickable {
                            if (canSend) { messages.add(DummyMessage(id = "t${messages.size}", text = input, isMine = true, time = "Now")); input = "" }
                            else isRecording = !isRecording
                        }, contentAlignment = Alignment.Center) {
                        Icon(when { canSend -> Icons.AutoMirrored.Filled.Send; isRecording -> Icons.Default.Stop; else -> Icons.Default.Mic },
                            if (canSend) "Send" else "Voice", tint = if (canSend || isRecording) OledBlack else TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
                if (isRecording) { Spacer(Modifier.height(6.dp)); Text("● Recording… tap stop", color = Color(0xFFEF4444), fontSize = 12.sp) }
            }
        }
        if (showAttach) {
            AttachmentSheet(theme = theme, onDismiss = { showAttach = false }, onPick = { kind ->
                showAttach = false
                when (kind) {
                    "gallery", "camera" -> messages.add(DummyMessage(id = "a${messages.size}", isPhoto = true, isMine = true, time = "Now"))
                    "file" -> messages.add(DummyMessage(id = "f${messages.size}", isFile = true, fileName = "app-debug.apk", fileSize = "28.4 MB", isMine = true, time = "Now"))
                    "audio" -> isRecording = true
                    "location" -> messages.add(DummyMessage(id = "l${messages.size}", text = "📍 Location shared", isMine = true, time = "Now"))
                    "contacts" -> messages.add(DummyMessage(id = "ct${messages.size}", text = "👤 Contact shared", isMine = true, time = "Now"))
                    "translate" -> { }
                }
            })
        }
    }
}

@Composable
private fun AttachmentSheet(theme: UserColorTheme, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val items = listOf(
        Triple("gallery", "Gallery", Icons.Default.Image),
        Triple("camera", "Camera", Icons.Default.PhotoCamera),
        Triple("file", "File", Icons.Default.InsertDriveFile),
        Triple("audio", "Audio", Icons.Default.Mic),
        Triple("location", "Location", Icons.Default.LocationOn),
        Triple("contacts", "Contacts", Icons.Default.Person),
        Triple("translate", "Translate", Icons.Default.Language)
    )
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable { onDismiss() }) {
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(CardCharcoal).border(1.dp, theme.nameColor.copy(alpha = 0.35f), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .clickable(enabled = false) {}.padding(20.dp).navigationBarsPadding()) {
            Text("Attach", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("Photos & files auto-delete after 7 days", color = TextMuted, fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))
            items.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { (id, label, icon) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(72.dp).clip(RoundedCornerShape(14.dp)).clickable { onPick(id) }.padding(vertical = 8.dp)) {
                            Box(Modifier.size(52.dp).clip(CircleShape).background(PitchBlack).border(1.dp, theme.nameColor.copy(alpha = 0.4f), CircleShape), contentAlignment = Alignment.Center) {
                                Icon(icon, label, tint = theme.nameColor, modifier = Modifier.size(24.dp))
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(label, color = TextSecondary, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.width(72.dp)) }
                }
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(PitchBlack).border(1.dp, DarkBorder, RoundedCornerShape(14.dp)).clickable { onDismiss() }.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                Text("Cancel", color = TextSecondary, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun MessageBubble(msg: DummyMessage, peerTheme: UserColorTheme) {
    val align = if (msg.isMine) Alignment.CenterEnd else Alignment.CenterStart
    val bg = if (msg.isMine) AccentPurple.copy(alpha = 0.42f) else CardCharcoal.copy(alpha = 0.94f)
    val border = if (msg.isMine) AccentPurple.copy(alpha = 0.6f) else peerTheme.nameColor.copy(alpha = 0.45f)
    Box(Modifier.fillMaxWidth(), contentAlignment = align) {
        Column(Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(16.dp)).background(bg).border(1.dp, border, RoundedCornerShape(16.dp)).padding(10.dp)) {
            when {
                msg.isPhoto -> {
                    Box(Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(peerTheme.avatarStart.copy(alpha = 0.55f), peerTheme.avatarEnd.copy(alpha = 0.35f)))), contentAlignment = Alignment.Center) {
                        Text("📷 Photo", color = TextPrimary, fontSize = 14.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Save to Phone", color = peerTheme.nameColor, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { }.padding(horizontal = 6.dp, vertical = 2.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("· 7d auto-delete", color = TextMuted, fontSize = 11.sp)
                    }
                }
                msg.isFile -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(PitchBlack).border(1.dp, peerTheme.nameColor.copy(alpha = 0.4f), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.InsertDriveFile, null, tint = peerTheme.nameColor, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(msg.fileName ?: "File", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${msg.fileSize ?: "—"} · 7d auto-delete", color = TextMuted, fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.clip(RoundedCornerShape(8.dp)).background(peerTheme.nameColor.copy(alpha = 0.2f)).border(1.dp, peerTheme.nameColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp)).clickable { }.padding(horizontal = 10.dp, vertical = 5.dp)) {
                            Text("Open", color = peerTheme.nameColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                        Box(Modifier.clip(RoundedCornerShape(8.dp)).background(PitchBlack).border(1.dp, DarkBorder, RoundedCornerShape(8.dp)).clickable { }.padding(horizontal = 10.dp, vertical = 5.dp)) {
                            Text("Save", color = TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
                else -> Text(msg.text.orEmpty(), color = TextPrimary, fontSize = 14.sp, lineHeight = 18.sp)
            }
            Spacer(Modifier.height(4.dp))
            Text(msg.time, color = TextMuted, fontSize = 10.sp, modifier = Modifier.align(Alignment.End))
        }
    }
}

@Composable
private fun ActiveCallScreen(peer: DummyChat, isVideo: Boolean, animType: BgAnimType, palette: BgPalette, onEnd: () -> Unit) {
    val theme = themeFor(peer.name)
    val accent = if (isVideo) Color(0xFFF472B6) else Color(0xFF22D3EE)
    Box(Modifier.fillMaxSize()) {
        AnimatedMessagesBackground(animType, palette)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f)))
        Column(Modifier.align(Alignment.Center).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            ColorfulAvatar(peer.name, 120.dp)
            Spacer(Modifier.height(16.dp))
            Text(peer.name, color = theme.nameColor, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(if (isVideo) "Video call · Connecting…" else "Audio call · Connecting…", color = TextSecondary, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            Text("Call history auto-deletes in ${peer.daysLeft}d", color = theme.nameColor.copy(alpha = 0.95f), fontSize = 12.sp)
        }
        Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 48.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
            CallControlButton(Icons.Default.Mic, "Mute", accent) {}
            Box(Modifier.size(64.dp).clip(CircleShape).background(Color(0xFFEF4444)).clickable(onClick = onEnd), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.CallEnd, "End call", tint = Color.White, modifier = Modifier.size(28.dp))
            }
            CallControlButton(if (isVideo) Icons.Default.Videocam else Icons.Default.Call, if (isVideo) "Camera" else "Speaker", accent) {}
        }
        IconButton(onClick = onEnd, modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp)) {
            Icon(Icons.Default.Close, "Close", tint = TextPrimary)
        }
    }
}

@Composable
private fun CallControlButton(icon: ImageVector, label: String, accent: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(CardCharcoal.copy(alpha = 0.96f)).border(1.dp, accent.copy(alpha = 0.55f), CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = accent, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = TextMuted, fontSize = 11.sp)
    }
}
