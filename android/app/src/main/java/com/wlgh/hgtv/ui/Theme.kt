package com.wlgh.hgtv.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

val Amber = Color(0xFFF5C518)
val AmberSoft = Color(0x2AF5C518)
val Bg = Color(0xFF0B0C10)
val Panel = Color(0xFF14161D)
val PanelElevated = Color(0xFF1D202A)
val BorderSubtle = Color(0xFF282C38)
val TextPrimary = Color(0xFFF2F4F8)
val Muted = Color(0xFF98A0B2)
val Danger = Color(0xFFFF6B6B)

@Composable
fun HgTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Amber,
            onPrimary = Color.Black,
            background = Bg,
            surface = Panel,
            surfaceVariant = PanelElevated,
            onBackground = TextPrimary,
            onSurface = TextPrimary,
            onSurfaceVariant = Muted,
            outline = BorderSubtle,
            error = Danger
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Bg,
            contentColor = TextPrimary
        ) {
            content()
        }
    }
}
