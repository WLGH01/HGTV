package com.wlgh.hgtv.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.wlgh.hgtv.LocalApi
import com.wlgh.hgtv.data.Site

private data class Palette(val accent: Color, val bg: Color, val panel: Color, val elevated: Color)
private val fruit = Palette(Color(0xFFF5C518), Color(0xFF0B0C10), Color(0xFF14161D), Color(0xFF1D202A))
private val nine = Palette(Color(0xFFFF5360), Color(0xFF07080D), Color(0xFF12151F), Color(0xFF1B2030))
private val peach = Palette(Color(0xFFFFC452), Color(0xFF050505), Color(0xFF131313), Color(0xFF24201E))
private val palette @Composable get() = when (LocalApi.current.site) {
    Site.HG -> fruit
    Site.NINE -> nine
    Site.PEACH -> peach
}

val Amber @Composable get() = palette.accent
val AmberSoft @Composable get() = Amber.copy(alpha = 0.165f)
val Bg @Composable get() = palette.bg
val Panel @Composable get() = palette.panel
val PanelElevated @Composable get() = palette.elevated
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
