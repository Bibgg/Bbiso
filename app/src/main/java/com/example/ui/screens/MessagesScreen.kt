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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshots.SnapshotStateList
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal val PitchBlack = Color(0xFF0B0B0F)
internal val CardCharcoal = Color(0xFF16161E)
internal val AccentPurple = Color(0xFFA855F7)
internal val AccentPurpleAlt = Color(0xFF9D4EDD)
internal val DarkBorder = Color(0xFF2C2C3D)

internal data class UserColorTheme(val nameColor: Color, val avatarStart: Color, val avatarEnd: Color)
private val themeCyan = UserColorTheme(Color(0xFF22D3EE), Color(0xFF06B6D4), Color(0xFF67E8F9))
private val themeMagenta = UserColorTheme(Color(0xFFF472B6), Color(0xFFEC4899), Color(0xFFF9A8D4))
private val themeAmber = UserColorTheme(Color(0xFFFBBF24), Color(0xFFF59E0B), Color(0xFFFDE68A))
private val themeMint = UserColorTheme(Color(0xFF34D399), Color(0xFF10B981), Color(0xFF6EE7B7))
private val themeCoral = UserColorTheme(Color(0xFFFB7185), Color(0xFFF43F5E), Color(0xFFFDA4AF))
private val themeViolet = UserColorTheme(Color(0xFFC084FC), Color(0xFFA855F7), Color(0xFFDDD6FE))
private val themeSky = UserColorTheme(Color(0xFF38BDF8), Color(0xFF0EA5E9), Color(0xFF7DD3FC))
internal fun themeFor(name: String): UserColorTheme = when ((name.hashCode() and Int.MAX_VALUE) % 7) {
    0 -> themeCyan
    1 -> themeMagenta
    2 -> themeAmber
    3 -> themeMint
    4 -> themeCoral
    5 -> themeSky
    else -> themeViolet
}

enum class BgAnimType { RAINBOW_FLOW, AURORA_WAVE, SOFT_PULSE }
enum class BgPalette { AURORA, RAINBOW, SUNSET, MINT }
private fun paletteColors(p: BgPalette): List<Color> = when (p) {
    BgPalette.AURORA -> listOf(Color(0xFFA855F7), Color(0xFF22D3EE), Color(0xFF3B82F6), Color(0xFFF472B6))
    BgPalette.RAINBOW -> listOf(Color(0xFFF472B6), Color(0xFFFBBF24), Color(0xFF22D3EE), Color(0xFF3B82F6), Color(0xFFA855F7), Color(0xFF34D399))
    BgPalette.SUNSET -> listOf(Color(0xFFF43F5E), Color(0xFFFB7185), Color(0xFFF59E0B), Color(0xFFF472B6))
    BgPalette.MINT -> listOf(Color(0xFF10B981), Color(0xFF34D399), Color(0xFF22D3EE), Color(0xFF6EE7B7))
}

data class ChatUiModel(val id: String, val name: String, val avatarUrl: String? = null, val lastMessage: String, val timeLabel: String, val daysLeft: Int, val unread: Int = 0, val isOnline: Boolean = false, val peerUserId: String = "", val isGroup: Boolean = false, val groupVisibility: String = "private", val participantCount: Int = 0)
enum class MessagesTab { CHATS, CALLS }

@Composable
fun MessagesScreen(onClose: () -> Unit, modifier: Modifier = Modifier, incomingCallChatId: String? = null, incomingCallKind: String = "voice", onIncomingCallHandled: () -> Unit = {}) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val repository = remember(context) { com.example.data.firebase.OmniBackendRepository(context) }
    val chatPhotoUploader = remember(context) { com.example.data.firebase.CloudinaryUploadRepository(context) }
    val chatDocuments by repository.observeUserChats().collectAsState(initial = emptyList())
    val realChats = remember(chatDocuments) {
        chatDocuments.mapNotNull { document ->
            if (document.chatId.isBlank()) return@mapNotNull null
            if (document.chatType == "group") {
                ChatUiModel(
                    id = document.chatId,
                    name = document.groupName.ifBlank { "Bbiso group" },
                    lastMessage = document.lastMessage.ifBlank { "Group conversation" },
                    timeLabel = document.updatedAt?.let { java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(it) } ?: "",
                    daysLeft = 0, isGroup = true, groupVisibility = document.groupVisibility, participantCount = document.participantCount
                )
            } else {
                val peer = document.otherUser ?: return@mapNotNull null
                if (peer.uid.isBlank()) return@mapNotNull null
                ChatUiModel(
                    id = document.chatId,
                    name = peer.name.ifBlank { peer.handle.ifBlank { "Bbiso user" } },
                    avatarUrl = peer.avatarUrl, lastMessage = document.lastMessage,
                    timeLabel = document.updatedAt?.let { java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(it) } ?: "",
                    daysLeft = 0, peerUserId = peer.id
                )
            }
        }
    }
    var activeTab by remember { mutableStateOf(MessagesTab.CHATS) }
    var searchQuery by remember { mutableStateOf("") }
    var openChat by remember { mutableStateOf<ChatUiModel?>(null) }
    var inCallWith by remember { mutableStateOf<ChatUiModel?>(null) }
    var isVideoCall by remember { mutableStateOf(false) }
    var isIncomingCall by remember { mutableStateOf(false) }
    var animType by remember { mutableStateOf(BgAnimType.RAINBOW_FLOW) }
    var palette by remember { mutableStateOf(BgPalette.AURORA) }
    var showBgPicker by remember { mutableStateOf(false) }
    var showNewChat by remember { mutableStateOf(false) }
    var showGroupHub by remember { mutableStateOf(false) }
    val saveableStateHolder = rememberSaveableStateHolder()
    val messagesByChat = remember { mutableStateMapOf<String, SnapshotStateList<ChatMessageUiModel>>() }
    val mainScope = rememberCoroutineScope()

    LaunchedEffect(incomingCallChatId, realChats) {
        val requestedChatId = incomingCallChatId ?: return@LaunchedEffect
        val incomingChat = realChats.firstOrNull { it.id == requestedChatId } ?: return@LaunchedEffect
        openChat = null
        isIncomingCall = true
        isVideoCall = incomingCallKind == "video"
        inCallWith = incomingChat
        onIncomingCallHandled()
    }

    // Foreground MVP incoming-call monitor: each recent real chat has a short-lived,
    // authenticated signaling socket. This is not a substitute for FCM/background delivery.
    LaunchedEffect(chatDocuments.map { it.chatId }) {
        coroutineScope {
            chatDocuments.filter { it.chatType != "group" && it.chatId.matches(Regex("^[a-fA-F0-9]{24}$")) }
                .take(20)
                .forEach { document ->
                    launch {
                        while (isActive) {
                            val credentials = repository.createCallCredentials(document.chatId, "voice").getOrNull()
                            if (credentials == null) {
                                delay(5_000)
                                continue
                            }
                            val disconnected = CompletableDeferred<Unit>()
                            val monitor = com.example.call.CallSignalingClient()
                            monitor.connect(credentials.roomId, credentials.token, object : com.example.call.CallSignalingClient.Listener {
                                override fun onEvent(event: org.json.JSONObject) {
                                    if (event.optString("type") != "invite" || event.optString("userId") == credentials.userId) return
                                    val chat = realChats.firstOrNull { it.id == document.chatId } ?: return
                                    val kind = event.optString("kind", "voice")
                                    mainScope.launch {
                                        if (inCallWith == null) {
                                            isIncomingCall = true
                                            isVideoCall = kind == "video"
                                            inCallWith = chat
                                        }
                                    }
                                }
                                override fun onClosed(reason: String) { disconnected.complete(Unit) }
                                override fun onFailure(error: Throwable) { disconnected.complete(Unit) }
                            })
                            disconnected.await()
                            while (inCallWith != null && isActive) delay(1_000)
                            delay(1_500)
                        }
                    }
                }
        }
    }
    LaunchedEffect(chatDocuments.map { it.chatId }) {
        coroutineScope {
            chatDocuments.filter { it.chatId.isNotBlank() }.forEach { document ->
                launch {
                    repository.observeMessages(document.chatId).collect { serverMessages ->
                        val target = messagesByChat.getOrPut(document.chatId) { mutableStateListOf() }
                        val converted = serverMessages.map { message ->
                            ChatMessageUiModel(
                                id = message.messageId,
                                text = message.text,
                                isPhoto = message.mediaUrl.isNotBlank(),
                                photoUri = message.mediaUrl.takeIf { it.isNotBlank() },
                                isMine = message.senderUid == com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid,
                                time = message.createdAt?.let { java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(it) } ?: ""
                            )
                        }
                        target.clear()
                        target.addAll(converted)
                    }
                }
            }
        }
    }
    Box(modifier = modifier.fillMaxSize()) {
        when {
            inCallWith != null -> ActiveCallScreen(inCallWith!!, isVideoCall, isIncomingCall, animType, palette) { inCallWith = null; isIncomingCall = false }
            openChat != null -> {
                val chat = openChat!!
                saveableStateHolder.SaveableStateProvider("chat:${chat.id}") {
                    ChatRoomScreen(chat, messagesByChat.getOrPut(chat.id) { mutableStateListOf() }, animType, palette, { openChat = null },
                        { isVideoCall = false; isIncomingCall = false; inCallWith = chat }, { isVideoCall = true; isIncomingCall = false; inCallWith = chat }, { showBgPicker = true },
                        onSendText = { text -> repository.sendMessage(chat.id, text).getOrThrow() },
                        onSendPhoto = { localUri, caption ->
                            val uploaded = chatPhotoUploader.upload(android.net.Uri.parse(localUri), isVideo = false, purpose = "chat")
                            repository.sendMessage(chat.id, caption, uploaded.secureUrl).getOrThrow()
                        })
                }
            }
            else -> MessagesInbox(activeTab, { activeTab = it }, searchQuery, { searchQuery = it }, onClose,
                { openChat = it }, { chat, video -> isVideoCall = video; inCallWith = chat }, animType, palette, { showBgPicker = true }, realChats, { showNewChat = true }, { showGroupHub = true })
        }
        if (showNewChat) NewChatOverlay(
            repository = repository,
            onClose = { showNewChat = false },
            onOpenChat = { chat -> openChat = chat; showNewChat = false }
        )
        if (showGroupHub) GroupHubOverlay(repository, { showGroupHub = false }) { group -> openChat = group; showGroupHub = false }
        if (showBgPicker) BgStylePicker(animType, palette, { animType = it }, { palette = it }) { showBgPicker = false }
    }
}

@Composable
internal fun AnimatedMessagesBackground(animType: BgAnimType, palette: BgPalette, modifier: Modifier = Modifier) {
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
internal fun ColorfulAvatar(name: String, size: Dp, showOnline: Boolean = false) {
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
    onClose: () -> Unit, onOpenChat: (ChatUiModel) -> Unit, onStartCall: (ChatUiModel, Boolean) -> Unit,
    animType: BgAnimType, palette: BgPalette, onOpenBgPicker: () -> Unit,
    chats: List<ChatUiModel>, onStartNewChat: () -> Unit, onOpenGroups: () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        AnimatedMessagesBackground(animType, palette)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary) }
                Text("Messages", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("New chat", color = AccentPurple, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(18.dp)).clickable { onStartNewChat() }.padding(horizontal = 8.dp, vertical = 8.dp))
                Text("Groups", color = Color(0xFF22D3EE), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(18.dp)).clickable { onOpenGroups() }.padding(horizontal = 8.dp, vertical = 8.dp))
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
                        val filtered = chats.filter { searchQuery.isBlank() || it.name.contains(searchQuery, true) || it.lastMessage.contains(searchQuery, true) }
                        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
                            if (filtered.isEmpty()) {
                                item {
                                    Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(Icons.Default.ChatBubbleOutline, null, tint = AccentPurple, modifier = Modifier.size(42.dp))
                                        Spacer(Modifier.height(12.dp))
                                        Text(if (chats.isEmpty()) "No chats yet" else "No matching chats", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.height(6.dp))
                                        Text(if (chats.isEmpty()) "Start a real conversation. Search for the other person's username and send your first message." else "Try another chat name or message.", color = TextSecondary, fontSize = 13.sp)
                                        Spacer(Modifier.height(16.dp))
                                        Text("＋  Find people", color = OledBlack, fontWeight = FontWeight.Bold,
                                            modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(AccentPurple).clickable { onStartNewChat() }.padding(horizontal = 18.dp, vertical = 10.dp))
                                    }
                                }
                            } else items(filtered, key = { it.id }) { ChatListItem(it) { onOpenChat(it) } }
                        }
                    }
                    MessagesTab.CALLS -> {
                        Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text("No call history yet", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            Text("Calls made from your real chats will appear here.", color = TextSecondary, fontSize = 12.sp)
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
private fun ChatListItem(chat: ChatUiModel, onClick: () -> Unit) {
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
                Text(if (chat.isGroup) "${if (chat.groupVisibility == "public") "Public" else "Private"} group • ${chat.participantCount} members" else chat.lastMessage, color = TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (chat.unread > 0) Box(Modifier.clip(CircleShape).background(theme.nameColor).padding(horizontal = 7.dp, vertical = 2.dp), contentAlignment = Alignment.Center) {
                    Text(chat.unread.toString(), color = OledBlack, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun DaysLeftChip(days: Int) {
    Text(when { days <= 0 -> "Expires soon"; days == 1 -> "1d left"; else -> "${days}d left" }, color = AccentPurpleAlt, fontSize = 11.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun ActiveCallScreen(peer: ChatUiModel, isVideo: Boolean, isIncoming: Boolean, animType: BgAnimType, palette: BgPalette, onEnd: () -> Unit) {
    if (peer.isGroup) {
        GroupCallScreen(
            chatId = peer.id,
            groupName = peer.name,
            isVideo = isVideo,
            isIncoming = isIncoming,
            onEnd = onEnd
        )
    } else {
        CallScreen(
            chatId = peer.id,
            peerUserId = peer.peerUserId,
            peerName = peer.name,
            isVideo = isVideo,
            isIncoming = isIncoming,
            onEnd = onEnd
        )
    }
}



@Composable
private fun GroupHubOverlay(
    repository: com.example.data.firebase.OmniBackendRepository,
    onClose: () -> Unit,
    onOpenGroup: (ChatUiModel) -> Unit
) {
    var mode by remember { mutableStateOf("create") }
    var groupName by remember { mutableStateOf("") }
    var visibility by remember { mutableStateOf("public") }
    var query by remember { mutableStateOf("") }
    var inviteCode by remember { mutableStateOf("") }
    var users by remember { mutableStateOf(emptyList<com.example.data.firebase.ChatSearchUser>()) }
    var groups by remember { mutableStateOf(emptyList<com.example.data.firebase.GroupChatResult>()) }
    val selectedUsers = remember { mutableStateListOf<com.example.data.firebase.ChatSearchUser>() }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var createdInvite by remember { mutableStateOf("") }
    var createdGroup by remember { mutableStateOf<com.example.data.firebase.GroupChatResult?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(mode, query) {
        val term = query.trim()
        if (term.isBlank() && mode != "public") {
            users = emptyList()
            groups = emptyList()
            return@LaunchedEffect
        }
        delay(300)
        if (mode == "create" && term.isNotBlank()) {
            repository.searchChatUsers(term).fold({ users = it }, { error = it.message ?: "Could not search users" })
        } else if (mode == "public") {
            repository.discoverPublicGroups(term).fold({ groups = it }, { error = it.message ?: "Could not find groups" })
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xF90B0B0F))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Groups", color = TextPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("Close", color = TextSecondary, modifier = Modifier.clickable { onClose() }.padding(10.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TabPill("Create", mode == "create") { mode = "create"; query = ""; error = "" }
                TabPill("Explore", mode == "public") { mode = "public"; query = ""; error = "" }
                TabPill("Private invite", mode == "private") { mode = "private"; query = ""; error = "" }
            }
            Spacer(Modifier.height(14.dp))
            when (mode) {
                "create" -> {
                    Text("Create a group", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    GroupTextInput(groupName, { groupName = it }, "Group name")
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TabPill("Public", visibility == "public") { visibility = "public" }
                        TabPill("Private", visibility == "private") { visibility = "private" }
                    }
                    Text(if (visibility == "public") "Anyone can discover and join this group." else "Only people with your invite code can join.", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
                    GroupTextInput(query, { query = it; error = "" }, "Search friends to add (optional)")
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        items(users, key = { it.id }) { user ->
                            val selected = selectedUsers.any { it.id == user.id }
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardCharcoal).clickable {
                                if (selected) selectedUsers.removeAll { it.id == user.id }
                                else if (selectedUsers.size < 7) selectedUsers.add(user)
                            }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(user.name, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                    Text("@${user.handle}", color = TextSecondary, fontSize = 12.sp)
                                }
                                Text(if (selected) "Added ✓" else "＋ Add", color = AccentPurple, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    if (selectedUsers.isNotEmpty()) Text("${selectedUsers.size}/7 friends selected", color = TextSecondary, fontSize = 12.sp)
                    if (createdGroup != null) {
                        Text(if (createdInvite.isNotBlank()) "Private invite code (share only with invited people): $createdInvite" else "Public group created successfully.", color = Color(0xFF22D3EE), fontWeight = FontWeight.Bold)
                        GroupActionButton("Open group") {
                            val group = createdGroup!!
                            onOpenGroup(ChatUiModel(group.id, group.name, lastMessage = "Group created", timeLabel = "", daysLeft = 0, isGroup = true, groupVisibility = group.visibility, participantCount = group.participantCount))
                        }
                    }
                    GroupActionButton(if (busy) "Creating…" else "Create group") {
                        if (busy) return@GroupActionButton
                        if (groupName.trim().length !in 2..60) { error = "Enter a group name between 2 and 60 characters"; return@GroupActionButton }
                        if (selectedUsers.isEmpty()) { error = "Add at least one friend to create a group"; return@GroupActionButton }
                        busy = true; error = ""
                        scope.launch {
                            repository.createGroup(groupName, visibility, selectedUsers.map { it.uid }).fold(
                                onSuccess = { group ->
                                    createdInvite = group.inviteCode
                                    createdGroup = group
                                },
                                onFailure = { error = it.message ?: "Could not create group" }
                            )
                            busy = false
                        }
                    }
                }
                "public" -> {
                    Text("Discover public groups", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    GroupTextInput(query, { query = it; error = "" }, "Search public groups")
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        items(groups, key = { it.id }) { group ->
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(CardCharcoal).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(group.name, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                    Text("${group.participantCount} members • Public", color = TextSecondary, fontSize = 12.sp)
                                }
                                Text("Join", color = AccentPurple, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(enabled = !busy) {
                                    busy = true
                                    scope.launch {
                                        repository.joinPublicGroup(group.id).fold(
                                            onSuccess = { joined -> onOpenGroup(ChatUiModel(joined.id, joined.name, lastMessage = "Joined public group", timeLabel = "", daysLeft = 0, isGroup = true, groupVisibility = joined.visibility, participantCount = joined.participantCount)) },
                                            onFailure = { error = it.message ?: "Could not join group" }
                                        )
                                        busy = false
                                    }
                                }.padding(8.dp))
                            }
                        }
                    }
                }
                else -> {
                    Text("Join a private group", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text("Enter the invite code shared by a group member.", color = TextSecondary, fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))
                    GroupTextInput(inviteCode, { inviteCode = it; error = "" }, "Private group invite code")
                    GroupActionButton(if (busy) "Joining…" else "Join private group") {
                        if (busy) return@GroupActionButton
                        busy = true; error = ""
                        scope.launch {
                            repository.joinPrivateGroup(inviteCode).fold(
                                onSuccess = { joined -> onOpenGroup(ChatUiModel(joined.id, joined.name, lastMessage = "Joined private group", timeLabel = "", daysLeft = 0, isGroup = true, groupVisibility = joined.visibility, participantCount = joined.participantCount)) },
                                onFailure = { error = it.message ?: "Could not join private group" }
                            )
                            busy = false
                        }
                    }
                }
            }
            if (error.isNotBlank()) Text(error, color = Color(0xFFFF8C8C), fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
        }
    }
}

@Composable
private fun GroupTextInput(value: String, onValueChange: (String) -> Unit, hint: String) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(CardCharcoal).border(1.dp, DarkBorder, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(value = value, onValueChange = onValueChange, singleLine = true,
            textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp), cursorBrush = SolidColor(AccentPurple),
            modifier = Modifier.fillMaxWidth(), decorationBox = { inner -> if (value.isEmpty()) Text(hint, color = TextMuted, fontSize = 13.sp); inner() })
    }
}

@Composable
private fun GroupActionButton(label: String, onClick: () -> Unit) {
    Text(label, color = OledBlack, fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(AccentPurple).clickable { onClick() }.padding(horizontal = 18.dp, vertical = 13.dp))
}

@Composable
private fun NewChatOverlay(
    repository: com.example.data.firebase.OmniBackendRepository,
    onClose: () -> Unit,
    onOpenChat: (ChatUiModel) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<com.example.data.firebase.ChatSearchUser>()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var creatingId by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(query) {
        val clean = query.trim()
        if (clean.isBlank()) { results = emptyList(); error = ""; loading = false; return@LaunchedEffect }
        delay(350)
        loading = true
        repository.searchChatUsers(clean).fold(
            onSuccess = { results = it; error = if (it.isEmpty()) "No user found. Search by their exact or beginning username." else "" },
            onFailure = { results = emptyList(); error = it.message ?: "Could not search users. Check internet and try again." }
        )
        loading = false
    }
    Box(Modifier.fillMaxSize().background(Color(0xF90B0B0F))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary) }
                Text("Start a chat", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Close", tint = TextSecondary) }
            }
            Text("Search by username", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp, bottom = 10.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardCharcoal).border(1.dp, AccentPurple.copy(alpha = 0.5f), RoundedCornerShape(24.dp)).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Search, null, tint = TextMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                BasicTextField(value = query, onValueChange = { query = it; error = "" }, singleLine = true,
                    textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp), cursorBrush = SolidColor(AccentPurple),
                    modifier = Modifier.weight(1f), decorationBox = { inner -> if (query.isEmpty()) Text("Enter username (e.g. @bishal)", color = TextMuted, fontSize = 14.sp); inner() })
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear", tint = TextMuted) }
            }
            Spacer(Modifier.height(12.dp))
            if (loading) Text("Searching…", color = AccentPurple, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
            if (error.isNotBlank()) Text(error, color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(results, key = { it.id }) { user ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(CardCharcoal).clickable(enabled = creatingId.isBlank()) {
                        creatingId = user.id
                        scope.launch {
                            repository.createOrGetChat(user.uid).fold(
                                onSuccess = { chatId -> onOpenChat(ChatUiModel(chatId, user.name, user.avatarUrl, "", "", 0, peerUserId = user.id)) },
                                onFailure = { error = it.message ?: "Could not start chat" }
                            )
                            creatingId = ""
                        }
                    }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        ColorfulAvatar(user.name, 46.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(user.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("@${user.handle}", color = TextSecondary, fontSize = 12.sp)
                        }
                        Text(if (creatingId == user.id) "Opening…" else "Message", color = AccentPurple, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
