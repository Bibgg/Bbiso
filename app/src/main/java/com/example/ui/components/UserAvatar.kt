package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.DarkBorder
import com.example.ui.theme.NeonPurple

/**
 * Round profile picture with an initials fallback (used when no photo is set or it fails to load),
 * the same pattern Instagram, WhatsApp and Gmail use.
 */
@Composable
fun UserAvatar(
    imageUrl: String?,
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    showBorder: Boolean = false
) {
    val base = modifier
        .size(size)
        .clip(CircleShape)
        .let { if (showBorder) it.border(2.dp, Brush.linearGradient(listOf(NeonPurple, CyberCyan)), CircleShape) else it }

    if (imageUrl.isNullOrBlank()) {
        Initials(name = name, size = size, modifier = base)
    } else {
        SubcomposeAsyncImage(
            model = imageUrl,
            contentDescription = "Profile photo of $name",
            contentScale = ContentScale.Crop,
            modifier = base.background(DarkBorder),
            error = { Initials(name = name, size = size, modifier = Modifier.size(size)) }
        )
    }
}

@Composable
private fun Initials(name: String, size: Dp, modifier: Modifier) {
    val initials = name.trim()
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }
        .ifBlank { "?" }
    Box(
        modifier = modifier.background(Brush.linearGradient(listOf(NeonPurple, CyberCyan))),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            color = Color.Black,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.38f).sp
        )
    }
}
