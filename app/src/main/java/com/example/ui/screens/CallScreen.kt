package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
internal fun CallScreen(
    peerName: String,
    isVideo: Boolean,
    animType: BgAnimType,
    palette: BgPalette,
    onEnd: () -> Unit
) {
    var muted by remember { mutableStateOf(false) }
    var cameraOn by remember { mutableStateOf(isVideo) }
    var frontCamera by remember { mutableStateOf(true) }
    var speaker by remember { mutableStateOf(false) }
    var showMiniBar by remember { mutableStateOf(false) }
    var screenShare by remember { mutableStateOf(false) }
    var captions by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }
    var reaction by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { while (true) { delay(1000); seconds++ } }
    val time = "%02d:%02d".format(seconds / 60, seconds % 60)
    val participants = listOf("You", peerName)
    Box(Modifier.fillMaxSize().background(Color(0xFF08080D))) {
        AnimatedMessagesBackground(animType, palette)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.36f)))
        if (isVideo && cameraOn) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(if (participants.size > 2) 2 else 1),
                modifier = Modifier.fillMaxSize().padding(18.dp).padding(top = 68.dp, bottom = 190.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(participants) { name ->
                    Box(
                        Modifier.fillMaxWidth().height(if (participants.size > 2) 190.dp else 360.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xFF171722))
                            .border(1.dp, if (name == peerName) Color(0xFF22D3EE) else Color(0xFF343447), RoundedCornerShape(24.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(76.dp).clip(CircleShape).background(Color(0xFF7137A8)), contentAlignment = Alignment.Center) {
                                Text(name.take(1).uppercase(), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(name, color = Color.White, fontWeight = FontWeight.SemiBold)
                            if (name == peerName) Text("Connecting…", color = Color(0xFFB9B9C8), fontSize = 12.sp)
                        }
                        if (name == peerName) Box(Modifier.align(Alignment.TopStart).padding(10.dp).clip(CircleShape).background(Color(0xFF22C55E)).padding(5.dp)) {
                            Icon(Icons.Default.GraphicEq, null, tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        } else {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(116.dp).clip(CircleShape).background(Color(0xFF7137A8)), contentAlignment = Alignment.Center) {
                    Text(peerName.take(1).uppercase(), color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(18.dp))
                Text(peerName, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text(if (isVideo) "Video call · Connecting…" else "Voice call · Connecting…", color = Color(0xFFD0C8DE), fontSize = 14.sp)
            }
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (isVideo) "VIDEO CALL" else "VOICE CALL", color = Color(0xFFBFA2FF), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Text(time, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        if (captions) Text("Live captions will appear here when speech recognition is connected.", Modifier.align(Alignment.BottomCenter).padding(bottom = 172.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = .72f)).padding(12.dp), color = Color.White, fontSize = 12.sp)
        reaction?.let { Text(it, Modifier.align(Alignment.Center).padding(bottom = 100.dp), fontSize = 42.sp) }
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CallAction(Icons.Default.EmojiEmotions, "React") { reaction = "❤️"; }
                CallAction(Icons.Default.ScreenShare, if (screenShare) "Stop share" else "Share") { screenShare = !screenShare }
                CallAction(Icons.Default.ClosedCaption, "Captions", captions) { captions = !captions }
                CallAction(Icons.Default.Minimize, "Mini bar") { showMiniBar = !showMiniBar }
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                CallAction(if (muted) Icons.Default.MicOff else Icons.Default.Mic, if (muted) "Unmute" else "Mute", muted) { muted = !muted }
                if (isVideo) {
                    CallAction(if (cameraOn) Icons.Default.Videocam else Icons.Default.VideocamOff, "Camera", !cameraOn) { cameraOn = !cameraOn }
                    CallAction(Icons.Default.FlipCameraAndroid, if (frontCamera) "Front" else "Back") { frontCamera = !frontCamera }
                }
                CallAction(if (speaker) Icons.Default.VolumeUp else Icons.Default.Hearing, if (speaker) "Speaker" else "Earpiece", speaker) { speaker = !speaker }
                Box(Modifier.size(62.dp).clip(CircleShape).background(Color(0xFFEF4444)).clickable(onClick = onEnd), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.CallEnd, "End call", tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
        }
        if (showMiniBar) Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 112.dp).clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF211B2D)).clickable { showMiniBar = false }.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Call, null, tint = Color(0xFF34D399))
            Spacer(Modifier.width(8.dp))
            Text("Call with $peerName · $time", color = Color.White, fontSize = 12.sp)
            Spacer(Modifier.width(10.dp))
            Text("Return", color = Color(0xFFC4A5FD), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun CallAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, selected: Boolean = false, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(62.dp)) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(if (selected) Color(0xFF6D3EA8) else Color(0xFF211F2B)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = Color.White, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.height(5.dp))
        Text(label, color = Color(0xFFD8D1E2), fontSize = 10.sp, maxLines = 1)
    }
}
