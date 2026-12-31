package com.wlgh.hgtv.ui

import android.view.LayoutInflater
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.Player
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.wlgh.hgtv.R
import com.wlgh.hgtv.LocalApi
import com.wlgh.hgtv.data.Api
import com.wlgh.hgtv.data.Store
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)

enum class VideoResizeMode(val label: String) {
    FIT("适应"),
    FILL("铺满")
}

fun speedLabel(speed: Float): String = when {
    speed == 1f -> "1.0x"
    speed % 1f == 0f -> "${speed.toInt()}.0x"
    else -> "${speed}x"
}

@OptIn(UnstableApi::class)
internal class EpisodePlayer(context: android.content.Context, private val api: Api, private val id: String) {
    private val app = context.applicationContext
    var speed by mutableFloatStateOf(Store.speed(app).takeIf { it in SPEEDS } ?: 1f)
        private set
    var foreground by mutableStateOf(false)
        private set
    private var resumeOnReturn = false
    private var current = 0
    private var pending: MediaItem? = null
    private var playing: MediaItem? = null
    private val builder = if (Store.preload(context)) DefaultPreloadManager.Builder(context) { episode ->
        if (episode == current) null else DefaultPreloadManager.Status(
            DefaultPreloadManager.Status.STAGE_LOADED_FOR_DURATION_MS, 3000L
        )
    } else null
    val player = (builder?.buildExoPlayer() ?: ExoPlayer.Builder(context).build()).apply {
        setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true
        )
    }
    private val manager = builder?.build()

    private suspend fun source(episode: Int): MediaSource {
        val info = api.playback.resolve(id, episode)
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(Api.UA)
            .setDefaultRequestProperties(mapOf("Referer" to api.site.url + "/") + info.headers)
            .setAllowCrossProtocolRedirects(true)
        val item = MediaItem.Builder().setMediaId(episode.toString()).setUri(info.url).build()
        return DefaultMediaSourceFactory(http).createMediaSource(item)
    }

    fun usingPreload(episode: Int) = playing?.mediaId == episode.toString()

    suspend fun select(episode: Int) {
        val ready = pending?.takeIf { it.mediaId == episode.toString() }?.let { manager?.getMediaSource(it) }
        if (ready == null) pending?.let { manager?.remove(it) }
        pending = null
        current = episode
        manager?.setCurrentPlayingIndex(episode)
        val media = ready ?: source(episode)
        player.setMediaSource(media)
        playing?.let { manager?.remove(it) }
        playing = ready?.mediaItem
    }

    suspend fun preload(next: Int) {
        val queue = manager ?: return
        if (pending != null) return
        // 等当前集起播后才为下一集请求地址和片头，不创建第二个解码器。
        delay(1200)
        if (!player.isPlaying) return
        try {
            val media = source(next)
            queue.add(media, next)
            pending = media.mediaItem
            queue.invalidate()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // 预加载失败不打断本集，切集时正常解析。
        }
    }

    fun chooseSpeed(value: Float) {
        if (value !in SPEEDS || value == speed) return
        speed = value
        Store.setSpeed(app, value)
    }

    fun play() {
        if (foreground) player.play() else resumeOnReturn = true
    }

    fun pause() {
        resumeOnReturn = false
        player.pause()
    }

    fun onResume() {
        foreground = true
        if (resumeOnReturn) player.play()
        resumeOnReturn = false
    }

    fun onPause() {
        if (!foreground) return
        foreground = false
        resumeOnReturn = player.playWhenReady && player.playbackState != Player.STATE_ENDED
        player.pause()
        persistProgress()
    }

    fun persistProgress(flush: Boolean = true) {
        val ep = player.currentMediaItem?.mediaId?.toIntOrNull() ?: return
        val position = player.currentPosition
        if (position > 0L) api.store.updateHistoryPosition(app, id, ep, position, flush)
    }

    fun release() {
        persistProgress()
        player.release()
        manager?.release()
    }
}

@Composable
internal fun rememberEpisodePlayer(id: String): EpisodePlayer {
    val context = LocalContext.current
    val api = LocalApi.current
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val session = remember(api, id, lifecycle, view) { EpisodePlayer(context, api, id) }
    DisposableEffect(session) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> session.onResume()
                Lifecycle.Event.ON_PAUSE -> session.onPause()
                else -> Unit
            }
        }
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                view.keepScreenOn = isPlaying
            }
        }
        session.player.addListener(listener)
        lifecycle.addObserver(observer)
        com.wlgh.hgtv.Updates.playing = true
        onDispose {
            com.wlgh.hgtv.Updates.playing = false
            lifecycle.removeObserver(observer)
            session.player.removeListener(listener)
            view.keepScreenOn = false
            session.release()
        }
    }
    return session
}

@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(
    exoPlayer: ExoPlayer,
    showController: Boolean,
    resizeMode: VideoResizeMode = VideoResizeMode.FIT,
    modifier: Modifier = Modifier
) {
    AndroidView(
        factory = { context ->
            (LayoutInflater.from(context).inflate(R.layout.view_player, null) as PlayerView).apply {
                player = exoPlayer
                useController = showController
                this.resizeMode = when (resizeMode) {
                    VideoResizeMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    VideoResizeMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
                setBackgroundColor(android.graphics.Color.BLACK)
            }
        },
        update = { view ->
            if (view.player !== exoPlayer) view.player = exoPlayer
            view.useController = showController
            val targetMode = when (resizeMode) {
                VideoResizeMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                VideoResizeMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            }
            if (view.resizeMode != targetMode) view.resizeMode = targetMode
        },
        modifier = modifier
    )
}

/**
 * 紧凑自定义进度条：避免 Material3 Slider 过高的垂直占位，支持缓冲条、拖拽预览与松手精准跳转。
 */
@Composable
fun SlimSeekBar(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    onScrubbing: (Long) -> Unit,
    onSeekFinished: (Long) -> Unit,
    modifier: Modifier = Modifier,
    touchHeight: Dp = 26.dp,
    trackHeight: Dp = 3.dp,
    activeColor: Color = Amber
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val latestDuration by rememberUpdatedState(durationMs)
    val latestOnScrubbing by rememberUpdatedState(onScrubbing)
    val latestOnSeekFinished by rememberUpdatedState(onSeekFinished)

    val safeDuration = durationMs.coerceAtLeast(1L)
    val fraction = if (dragging) {
        dragFraction
    } else {
        (positionMs.toFloat() / safeDuration).coerceIn(0f, 1f)
    }
    val bufferedFraction = (bufferedMs.toFloat() / safeDuration).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .height(touchHeight)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val w = size.width.coerceAtLeast(1)
                    val f = (offset.x / w).coerceIn(0f, 1f)
                    val target = (f * latestDuration.coerceAtLeast(0L)).toLong()
                    latestOnSeekFinished(target)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        val w = size.width.coerceAtLeast(1)
                        dragFraction = (offset.x / w).coerceIn(0f, 1f)
                        latestOnScrubbing((dragFraction * latestDuration.coerceAtLeast(0L)).toLong())
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val w = size.width.coerceAtLeast(1)
                        dragFraction = (change.position.x / w).coerceIn(0f, 1f)
                        latestOnScrubbing((dragFraction * latestDuration.coerceAtLeast(0L)).toLong())
                    },
                    onDragEnd = {
                        val target = (dragFraction * latestDuration.coerceAtLeast(0L)).toLong()
                        dragging = false
                        latestOnSeekFinished(target)
                    },
                    onDragCancel = {
                        dragging = false
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(touchHeight)
        ) {
            val cy = size.height / 2f
            val h = if (dragging) (trackHeight + 1.5.dp).toPx() else trackHeight.toPx()
            val radius = CornerRadius(h / 2f, h / 2f)
            val thumbRadius = if (dragging) 7.dp.toPx() else 5.dp.toPx()
            val startX = thumbRadius
            val trackW = (size.width - thumbRadius * 2f).coerceAtLeast(1f)

            // 底轨
            drawRoundRect(
                color = Color.White.copy(alpha = 0.22f),
                topLeft = Offset(startX, cy - h / 2f),
                size = Size(trackW, h),
                cornerRadius = radius
            )
            // 缓冲轨
            if (bufferedFraction > 0f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.36f),
                    topLeft = Offset(startX, cy - h / 2f),
                    size = Size(trackW * bufferedFraction, h),
                    cornerRadius = radius
                )
            }
            // 进度轨
            val activeW = trackW * fraction
            if (activeW > 0f) {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(startX, cy - h / 2f),
                    size = Size(activeW, h),
                    cornerRadius = radius
                )
            }
            // 拖点光晕与圆点
            val thumbX = startX + activeW
            if (dragging) {
                drawCircle(
                    color = activeColor.copy(alpha = 0.28f),
                    radius = thumbRadius * 1.8f,
                    center = Offset(thumbX, cy)
                )
            }
            drawCircle(
                color = activeColor,
                radius = thumbRadius,
                center = Offset(thumbX, cy)
            )
        }
    }
}

fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = total % 3600 / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

fun formatCount(value: Long): String = when {
    value >= 100_000_000 -> "%.1f亿".format(value / 100_000_000.0)
    value >= 10_000 -> "%.1f万".format(value / 10_000.0)
    else -> value.toString()
}
