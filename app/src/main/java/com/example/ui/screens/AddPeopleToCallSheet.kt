package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.firebase.ChatSearchUser
import com.example.data.firebase.OmniBackendRepository
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.delay

/**
 * Bottom sheet used during a live call to pick one more person to bring in.
 * The caller of this composable decides what happens when someone is picked.
 */
@Composable
internal fun AddPeopleToCallSheet(
    repository: OmniBackendRepository,
    excludeIds: Set<String>,
    busy: Boolean,
    error: String,
    onPick: (ChatSearchUser) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<ChatSearchUser>()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf("") }
    val myUid = remember { FirebaseAuth.getInstance().currentUser?.uid.orEmpty() }

    LaunchedEffect(query) {
        val clean = query.trim()
        if (clean.isBlank()) {
            results = emptyList()
            searchError = ""
            searching = false
            return@LaunchedEffect
        }
        delay(350)
        searching = true
        repository.searchChatUsers(clean).fold(
            onSuccess = { found ->
                results = found.filter { it.id !in excludeIds && it.uid !in excludeIds && it.uid != myUid }
                searchError = if (results.isEmpty()) "No one found. Search by username." else ""
            },
            onFailure = {
                results = emptyList()
                searchError = it.message ?: "Could not search. Check your internet and try again."
            }
        )
        searching = false
    }

    val sheetShape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).clickable(enabled = !busy) { onDismiss() }
    ) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 520.dp)
                .clip(sheetShape).background(CardCharcoal)
                .border(1.dp, AccentPurple.copy(alpha = 0.4f), sheetShape)
                .clickable(enabled = false) {}
                .navigationBarsPadding().padding(16.dp)
        ) {
            Text("Add people to this call", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                "The call becomes a group call. Everyone stays connected and the new person's phone rings.",
                color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
            )
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(PitchBlack)
                    .border(1.dp, DarkBorder, RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Search, null, tint = TextMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { if (!busy) query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(AccentPurple),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (query.isEmpty()) Text("Search username (e.g. @bishal)", color = TextMuted, fontSize = 13.sp)
                        inner()
                    }
                )
            }
            Spacer(Modifier.height(10.dp))
            if (busy) Text("Adding to the call…", color = AccentPurple, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
            if (searching && !busy) Text("Searching…", color = AccentPurple, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
            if (error.isNotBlank()) Text(error, color = Color(0xFFFF8C8C), fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
            if (searchError.isNotBlank() && !searching) Text(searchError, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
            LazyColumn(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                items(results, key = { it.id }) { user ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(PitchBlack)
                            .clickable(enabled = !busy) { onPick(user) }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ColorfulAvatar(user.name, 42.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(user.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("@${user.handle}", color = TextSecondary, fontSize = 12.sp)
                        }
                        Text("Add", color = AccentPurple, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
