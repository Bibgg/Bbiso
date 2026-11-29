package com.example.ui.screens

import android.app.Application
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.data.model.FeedPost
import com.example.data.model.PostFormat
import com.example.ui.components.UserAvatar
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.DarkBorder
import com.example.ui.theme.DarkSurfaceHigh
import com.example.ui.theme.DarkSurfaceMedium
import com.example.ui.theme.LikeMagenta
import com.example.ui.theme.OledBlack
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.UserProfileViewModel

/** Visiting another person's profile. Opened from a post author, a story or people search. */
@Composable
fun UserProfileScreen(
    uid: String,
    onBack: () -> Unit,
    onEditOwnProfile: () -> Unit,
    onOpenAuth: () -> Unit
) {
    val app = LocalContext.current.applicationContext as Application
    val viewModel: UserProfileViewModel = viewModel(key = "user_profile_$uid") { UserProfileViewModel(app, uid) }
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var showPhoto by remember { mutableStateOf(false) }

    BackHandler { onBack() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        val profile = state.profile
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(4.dp)) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("user_profile_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }
                Text(
                    text = profile?.let { "@${it.username}" } ?: "",
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (profile != null) {
                    IconButton(onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "Check out ${profile.getEffectiveDisplayName()} (@${profile.username}) on Bbiso")
                        }
                        context.startActivity(Intent.createChooser(send, "Share profile"))
                    }) {
                        Icon(Icons.Default.Share, contentDescription = "Share profile", tint = TextPrimary)
                    }
                }
            }

            when {
                state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = CyberCyan)
                }

                state.notFound || profile == null -> EmptyState(
                    icon = Icons.Default.PersonOff,
                    title = "This account isn't available",
                    subtitle = "The link may be broken or the profile may have been removed."
                )

                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item(span = { GridItemSpan(3) }) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                UserAvatar(
                                    imageUrl = profile.avatar_url,
                                    name = profile.getEffectiveDisplayName(),
                                    size = 88.dp,
                                    showBorder = true,
                                    modifier = Modifier.clickable(enabled = profile.avatar_url.isNotBlank()) { showPhoto = true }
                                )
                                Row(
                                    horizontalArrangement = Arrangement.SpaceAround,
                                    modifier = Modifier.weight(1f).padding(start = 16.dp)
                                ) {
                                    Stat(state.posts.size.toLong(), "Posts")
                                    Stat(state.counts.followers, "Followers")
                                    Stat(state.counts.following, "Following")
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(profile.getEffectiveDisplayName(), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            if (profile.bio.isNotBlank()) {
                                Text(profile.bio, color = TextSecondary, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 4.dp))
                            }
                            Spacer(Modifier.height(14.dp))

                            when {
                                state.isMe -> OutlinedButton(
                                    onClick = onEditOwnProfile,
                                    modifier = Modifier.fillMaxWidth().height(40.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder)
                                ) { Text("Edit profile", color = TextPrimary, fontWeight = FontWeight.SemiBold) }

                                !state.isSignedIn -> Button(
                                    onClick = onOpenAuth,
                                    modifier = Modifier.fillMaxWidth().height(40.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = CyberCyan, contentColor = OledBlack)
                                ) { Text("Log in to follow", fontWeight = FontWeight.Bold) }

                                state.isFollowing -> OutlinedButton(
                                    onClick = { viewModel.toggleFollow() },
                                    enabled = !state.followBusy,
                                    modifier = Modifier.fillMaxWidth().height(40.dp).testTag("unfollow_btn"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder)
                                ) { Text("Following", color = TextPrimary, fontWeight = FontWeight.SemiBold) }

                                else -> Button(
                                    onClick = { viewModel.toggleFollow() },
                                    enabled = !state.followBusy,
                                    modifier = Modifier.fillMaxWidth().height(40.dp).testTag("follow_btn"),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = CyberCyan, contentColor = OledBlack)
                                ) { Text("Follow", fontWeight = FontWeight.Bold) }
                            }
                            state.error?.let {
                                Text(it, color = LikeMagenta, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                            }
                            Spacer(Modifier.height(16.dp))
                            HorizontalDivider(color = DarkBorder)
                        }
                    }

                    if (!state.canSeePosts) {
                        item(span = { GridItemSpan(3) }) {
                            EmptyState(Icons.Default.Lock, "This account is private", "Follow to see their photos and videos.")
                        }
                    } else if (state.posts.isEmpty()) {
                        item(span = { GridItemSpan(3) }) {
                            EmptyState(Icons.Default.GridOn, "No posts yet", "When ${profile.getEffectiveDisplayName()} shares something, it'll show up here.")
                        }
                    } else {
                        items(state.posts, key = { it.id }) { post -> GridTile(post) }
                    }
                }
            }
        }

        if (showPhoto && profile != null) {
            Dialog(onDismissRequest = { showPhoto = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                Box(Modifier.fillMaxSize().background(Color.Black).clickable { showPhoto = false }, contentAlignment = Alignment.Center) {
                    AsyncImage(
                        model = profile.avatar_url,
                        contentDescription = "Profile photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth()
                    )
                    IconButton(onClick = { showPhoto = false }, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(count: Long, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(formatCount(count), color = TextPrimary, fontWeight = FontWeight.Black, fontSize = 17.sp)
        Text(label, color = TextSecondary, fontSize = 12.sp)
    }
}

/** 950 -> "950", 1200 -> "1.2K", 3400000 -> "3.4M" */
fun formatCount(count: Long): String = when {
    count >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", count / 1_000_000.0).replace(".0M", "M")
    count >= 10_000 -> "${count / 1000}K"
    count >= 1_000 -> String.format(java.util.Locale.US, "%.1fK", count / 1000.0).replace(".0K", "K")
    else -> count.toString()
}

@Composable
private fun GridTile(post: FeedPost) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .background(DarkSurfaceMedium)
    ) {
        AsyncImage(
            model = post.mediaUrls.firstOrNull(),
            contentDescription = post.title ?: post.body,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        if (post.format == PostFormat.TUBE) {
            Icon(
                Icons.Default.PlayArrow,
                contentDescription = "Video",
                tint = Color.White,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp)
            )
        }
        if (post.mediaUrls.isEmpty()) {
            Text(
                post.body.take(80),
                color = TextPrimary,
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.Center).padding(8.dp).background(DarkSurfaceHigh)
            )
        }
    }
}

@Composable
private fun EmptyState(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp)
    ) {
        Icon(icon, contentDescription = null, tint = TextMuted, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(subtitle, color = TextSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.width(1.dp))
    }
}
