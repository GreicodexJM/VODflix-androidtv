package com.lanvod.tv

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

val AppBg = Color(0xFF0B1018)
val AppPanel = Color(0xFF162131)
val AppPanelFocused = Color(0xFF26384F)
val AppAmber = Color(0xFFF5B841)
val AppText = Color(0xFFF2F5FA)
val AppMuted = Color(0xFFAAB7C9)
val AppDanger = Color(0xFFFF7B72)
val AppSuccess = Color(0xFF7EE2A8)

@Composable
fun LanVodTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = AppAmber,
            onPrimary = Color(0xFF101826),
            secondary = AppAmber,
            onSecondary = Color(0xFF101826),
            background = AppBg,
            onBackground = AppText,
            surface = AppPanel,
            onSurface = AppText,
            surfaceVariant = AppPanelFocused,
            onSurfaceVariant = AppText,
        ),
        content = content,
    )
}
