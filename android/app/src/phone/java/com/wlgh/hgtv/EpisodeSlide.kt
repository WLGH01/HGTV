package com.wlgh.hgtv

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wlgh.hgtv.data.Video
import com.wlgh.hgtv.ui.CoverImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/** 同一解码器持续播放当前画面，邻页在新一集首帧到达前用剧集封面承接。 */
internal class EpisodeSlide(private val scope: CoroutineScope) {
    var offset by mutableFloatStateOf(0f)
        private set
    var incoming by mutableStateOf<Int?>(null)
        private set
    var waitingFor by mutableStateOf<Int?>(null)
        private set
    private var animation: Job? = null

    fun reset() {
        animation?.cancel()
        offset = 0f
        incoming = null
        waitingFor = null
    }

    fun drag(distance: Float, height: Int, target: Int?) {
        animation?.cancel()
        incoming = target
        offset = if (target == null) (distance * 0.2f).coerceIn(-height * 0.1f, height * 0.1f)
                 else distance.coerceIn(-height.toFloat(), height.toFloat())
    }

    fun settle(height: Int, commit: Boolean, switch: (Int) -> Unit) {
        animation?.cancel()
        val target = incoming?.takeIf { commit }
        val end = when {
            target == null -> 0f
            offset < 0f -> -height.toFloat()
            else -> height.toFloat()
        }
        val remaining = abs(end - offset) / height.coerceAtLeast(1)
        animation = scope.launch {
            animate(offset, end, animationSpec = tween(
                durationMillis = (120 + 155 * remaining).toInt(),
                easing = FastOutSlowInEasing
            )) { value, _ -> offset = value }
            if (target != null) {
                waitingFor = target
                switch(target)
            }
            incoming = null
            offset = 0f
        }
    }

    fun firstFrame(mediaId: String?) {
        if (mediaId == waitingFor?.toString()) waitingFor = null
    }
}

@Composable
internal fun SlidingVideo(
    slide: EpisodeSlide,
    video: Video,
    episode: Int,
    content: @Composable () -> Unit
) {
    val opacity by animateFloatAsState(
        if (slide.waitingFor == episode) 1f else 0f,
        animationSpec = tween(if (slide.waitingFor == episode) 0 else 135),
        label = "episode-first-frame"
    )
    Box(Modifier.fillMaxSize().clipToBounds().background(Color.Black)) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = slide.offset }) {
            content()
            if (slide.waitingFor == episode || opacity > 0f) {
                EpisodePreview(video, episode, Modifier.graphicsLayer {
                    alpha = if (slide.waitingFor == episode) 1f else opacity
                })
            }
        }
        slide.incoming?.let { next ->
            EpisodePreview(video, next, Modifier.graphicsLayer {
                translationY = slide.offset + if (slide.offset < 0f) size.height else -size.height
            })
        }
    }
}

@Composable
private fun EpisodePreview(video: Video, episode: Int, modifier: Modifier) {
    Box(modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        CoverImage(video.cover, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            listOf(Color.Black.copy(alpha = 0.32f), Color.Black.copy(alpha = 0.72f))
        )))
        Text("第 $episode 集", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 100.dp))
    }
}
