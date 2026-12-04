package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Temporary minimal MessagesScreen so the project builds while the full UI is restored.
 * Call buttons and chat list are present so the call flow can be tested.
 */
@Composable
fun MessagesScreen(onClose: () -> Unit, modifier: Modifier = Modifier) {
    var selectedChat by remember { mutableStateOf<ChatUiModel?>(null) }
    var showCall by remember { mutableStateOf(false) }
    var isVideoCall by remember { mutableStateOf(false) }

    Box(modifier.fillMaxSize().background(Color(0xFF08080D))) {
        if (selectedChat == null) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary)
                    }
                    Text("Messages", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { /* new chat later */ }) {
                        Icon(Icons.Default.Search, "Search", tint = TextPrimary)
                    }
                }
                Text(
                    "Chat list is being restored. Open a chat to test voice / video call.",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(16.dp)
                )
                // Demo chat so call buttons can be tested
                val demo = ChatUiModel(
                    id = "demo-chat",
                    name = "Test User",
                    avatarUrl = "",
                    lastMessage = "Tap to open",
                    time = "Now",
                    unread = 0,
                    peerUserId = "demo-peer"
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF1A1A22))
                        .clickable { selectedChat = demo }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF7137A8)), contentAlignment = Alignment.Center) {
                        Text("T", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(demo.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(demo.lastMessage, color = TextMuted, fontSize = 12.sp)
                    }
                }
            }
        } else {
            val chat = selectedChat!!
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { selectedChat = null }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary)
                    }
                    Text(chat.name, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { isVideoCall = false; showCall = true }) {
                        Icon(Icons.Default.Call, "Audio call", tint = TextPrimary)
                    }
                    IconButton(onClick = { isVideoCall = true; showCall = true }) {
                        Icon(Icons.Default.Videocam, "Video call", tint = TextPrimary)
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("Chat messages will appear here.\nUse the call buttons above.", color = TextSecondary, fontSize = 14.sp)
                }
            }
        }

        if (showCall && selectedChat != null) {
            CallScreen(
                chatId = selectedChat!!.id,
                peerUserId = selectedChat!!.peerUserId.ifBlank { "demo-peer" },
                peerName = selectedChat!!.name,
                isVideo = isVideoCall,
                isIncoming = false,
                onEnd = { showCall = false }
            )
        }
    }
}

// Minimal model so this file compiles independently while full UI is restored
data class ChatUiModel(
    val id: String,
    val name: String,
    val avatarUrl: String = "",
    val lastMessage: String = "",
    val time: String = "",
    val unread: Int = 0,
    val isOnline: Boolean = false,
    val daysLeft: Int = 7,
    val peerUserId: String = ""
)
