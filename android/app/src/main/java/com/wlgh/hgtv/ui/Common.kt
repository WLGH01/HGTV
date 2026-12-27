package com.wlgh.hgtv.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.wlgh.hgtv.BuildConfig
import com.wlgh.hgtv.data.CoverLoader

@Composable
fun CoverImage(
    url: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val site = com.wlgh.hgtv.LocalApi.current.site
    var bitmap by remember(url) { mutableStateOf(CoverLoader.peek(site, url)) }
    if (bitmap == null && url.isNotBlank()) {
        LaunchedEffect(url) { bitmap = CoverLoader.load(site, url) }
    }
    val imageModifier = if (BuildConfig.FLAVOR == "tv") {
        Modifier.fillMaxSize()
    } else {
        val alpha by animateFloatAsState(
            targetValue = if (bitmap != null) 1f else 0f,
            animationSpec = tween(durationMillis = 180),
            label = "cover-fade"
        )
        Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }
    }
    val placeholder = remember {
        Brush.linearGradient(listOf(Color(0xFF1A1D26), Color(0xFF12141B)))
    }
    Box(
        modifier.background(placeholder),
        contentAlignment = Alignment.Center
    ) {
        val b = bitmap
        if (b != null) {
            Image(
                bitmap = remember(b) { b.asImageBitmap() },
                contentDescription = null,
                modifier = imageModifier,
                contentScale = contentScale
            )
        } else {
            Text(
                site.code,
                color = Color(0xFF2B3040),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

fun stripHtml(html: String): String {
    var t = html
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</p>"), "\n\n")
        .replace(Regex("<[^>]+>"), "")
    t = t.replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
    return t.replace(Regex("\n{3,}"), "\n\n").trim()
}
