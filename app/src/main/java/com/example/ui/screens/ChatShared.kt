package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp

internal val PitchBlack = Color(0xFF0B0B0F)
internal val CardCharcoal = Color(0xFF16161E)
internal val AccentPurple = Color(0xFFA855F7)
internal val DarkBorder = Color(0xFF2C2C3D)

internal data class UserColorTheme(
    val nameColor: Color,
    val avatarStart: Color,
    val avatarEnd: Color
)

internal fun themeFor(name: String): UserColorTheme {
    val colors = listOf(
        UserColorTheme(Color(0xFF22D3EE), Color(0xFF06B6D4), Color(0xFF67E8F9)),
        UserColorTheme(Color(0xFFF472B6), Color(0xFFEC4899), Color(0xFFF9A8D4)),
        UserColorTheme(Color(0xFFFBBF24), Color(0xFFF59E0B), Color(0xFFFDE68A)),
        UserColorTheme(Color(0xFF34D399), Color(0xFF10B981), Color(0xFF6EE7B7)),
        UserColorTheme(Color(0xFFFB7185), Color(0xFFF43F5E), Color(0xFFFDA4AF)),
        UserColorTheme(Color(0xFFA78BFA), Color(0xFF8B5CF6), Color(0xFFC4B5FD)),
        UserColorTheme(Color(0xFF60A5FA), Color(0xFF3B82F6), Color(0xFF93C5FD))
    )
    return colors[(name.hashCode() and Int.MAX_VALUE) % colors.size]
}

enum class BgAnimType { RAINBOW_FLOW, AURORA_WAVE, SOFT_PULSE }
enum class BgPalette { AURORA, RAINBOW, SUNSET, MINT }

@Composable
internal fun AnimatedMessagesBackground(
    animType: BgAnimType,
    palette: BgPalette,
    modifier: Modifier = Modifier
) {
    Box(modifier.fillMaxSize().background(Color(0xFF08080D)))
}

@Composable
internal fun ColorfulAvatar(name: String, size: Dp, showOnline: Boolean = false) {
    val theme = themeFor(name)
    Box(
        Modifier.size(size).clip(CircleShape).background(theme.avatarStart),
        contentAlignment = Alignment.Center
    ) {
        Text(
            name.take(1).uppercase(),
            color = Color.White,
            fontSize = (size.value * 0.4f).sp,
            fontWeight = FontWeight.Bold
        )
    }
}
