package com.wlgh.hgtv

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import kotlin.math.abs
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.wlgh.hgtv.data.Episode
import com.wlgh.hgtv.data.adjacent
import com.wlgh.hgtv.data.Video
import com.wlgh.hgtv.ui.Amber
import com.wlgh.hgtv.ui.AmberSoft
import com.wlgh.hgtv.ui.AspectRatioIcon
import com.wlgh.hgtv.ui.BackChevronIcon
import com.wlgh.hgtv.ui.BorderSubtle
import com.wlgh.hgtv.ui.Danger
import com.wlgh.hgtv.ui.EpisodesGridIcon
import com.wlgh.hgtv.ui.FullscreenIcon
import com.wlgh.hgtv.ui.LockScreenIcon
import com.wlgh.hgtv.ui.Muted
import com.wlgh.hgtv.ui.Panel
import com.wlgh.hgtv.ui.PanelElevated
import com.wlgh.hgtv.ui.PlayPauseIcon
import com.wlgh.hgtv.ui.SPEEDS
import com.wlgh.hgtv.ui.SkipEpisodeIcon
import com.wlgh.hgtv.ui.SlimSeekBar
import com.wlgh.hgtv.ui.TextPrimary
import com.wlgh.hgtv.ui.VideoResizeMode
import com.wlgh.hgtv.ui.VideoSurface
import com.wlgh.hgtv.ui.formatTime
import com.wlgh.hgtv.ui.rememberEpisodePlayer
import com.wlgh.hgtv.ui.speedLabel
import kotlinx.coroutines.delay

private enum class PlayerSheet { NONE, SPEED, EPISODES }

@Composable
internal fun PhonePlayer(video: Video, initialEp: Int, onBack: () -> Unit) {
    val api = LocalApi.current
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val session = rememberEpisodePlayer(video.id)
    val player = session.player
    val slideScope = rememberCoroutineScope()
    val slide = remember { EpisodeSlide(slideScope) }
    val activity = remember(context) { context.findActivity() }

    val episodes = remember(video.episodes, video.episodeCount) {
        if (video.episodes.isNotEmpty()) {
            video.episodes.sortedBy { it.num }
        } else {
            (1..video.episodeCount.coerceAtLeast(1)).map { Episode(it) }
        }
    }
    val minEp = episodes.firstOrNull()?.num ?: 1
    val maxEp = episodes.lastOrNull()?.num ?: 1

    var ep by remember { mutableIntStateOf(episodes.firstOrNull { it.num == initialEp }?.num ?: minEp) }
    val nextEp = remember(episodes, ep) { episodes.adjacent(ep, true) }
    val speed = session.speed
    var tempSpeed by remember { mutableStateOf<Float?>(null) }
    var resizeMode by remember { mutableStateOf(VideoResizeMode.FIT) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(false) }

    var sheet by remember { mutableStateOf(PlayerSheet.NONE) }
    var landscape by remember {
        mutableStateOf(configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
    }
    var locked by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var lockButtonVisible by remember { mutableStateOf(false) }
    var interaction by remember { mutableIntStateOf(0) }

    var position by remember { mutableLongStateOf(0L) }
    var buffered by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubPos by remember { mutableLongStateOf(0L) }

    var pressed by remember { mutableStateOf(false) }
    var suppressNextTap by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragStartPos by remember { mutableLongStateOf(0L) }
    var dragCurrent by remember { mutableLongStateOf(0L) }

    var toastText by remember { mutableStateOf<String?>(null) }
    var toastSeq by remember { mutableIntStateOf(0) }
    var autoNextCountdown by remember { mutableStateOf<Int?>(null) }

    // 同步系统实际屏幕方向
    LaunchedEffect(configuration.orientation) {
        val isLand = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        landscape = isLand
        activity?.let { a ->
            if (isLand) hideSystemBars(a) else showSystemBars(a)
        }
        if (!isLand) {
            locked = false
        }
    }

    fun showToast(msg: String) {
        toastText = msg
        toastSeq += 1
    }

    fun applyOrientation(land: Boolean) {
        landscape = land
        sheet = PlayerSheet.NONE
        if (!land) locked = false
        val a = activity ?: return
        a.requestedOrientation = if (land) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        if (land) hideSystemBars(a) else showSystemBars(a)
    }

    fun poke() {
        controlsVisible = true
        interaction += 1
    }

    DisposableEffect(landscape, locked, sheet) {
        onDispose { slide.reset() }
    }

    fun switchEpisode(targetEp: Int) {
        val clamped = episodes.firstOrNull { it.num == targetEp }?.num ?: return
        if (clamped == ep) return
        if (slide.waitingFor != clamped) slide.reset()
        session.persistProgress()
        autoNextCountdown = null
        sheet = PlayerSheet.NONE
        ep = clamped
    }

    BackHandler {
        when {
            sheet != PlayerSheet.NONE -> sheet = PlayerSheet.NONE
            locked -> {
                lockButtonVisible = true
                interaction += 1
                showToast("屏幕已锁定，请先点击左侧解锁")
            }
            landscape -> applyOrientation(false)
            else -> {
                session.persistProgress()
                onBack()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.let { showSystemBars(it) }
        }
    }

    // 解析并播放当前集
    LaunchedEffect(ep, reloadNonce) {
        loading = true
        error = null
        autoNextCountdown = null
        session.pause()
        val savedHistory = api.store.historyFor(context, video.id)
        val resumeMs = if (savedHistory != null && savedHistory.ep == ep && savedHistory.positionMs > 5_000L) {
            savedHistory.positionMs
        } else {
            0L
        }
        runCatching { session.select(ep) }
            .onSuccess {
                player.setPlaybackSpeed(session.speed)
                player.prepare()
                if (resumeMs > 0L) {
                    player.seekTo(resumeMs)
                    showToast("已续播至 ${formatTime(resumeMs)}")
                }
                session.play()
                api.store.addHistory(context, video, ep, resumeMs)
            }
            .onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                error = it.message ?: "播放地址解析失败"
            }
        loading = false
        poke()
    }

    LaunchedEffect(ep, isPlaying, loading, reloadNonce) {
        if (isPlaying && !loading && player.currentMediaItem?.mediaId == ep.toString()) {
            nextEp?.let { session.preload(it) }
        }
    }

    LaunchedEffect(speed, tempSpeed) {
        player.setPlaybackSpeed(tempSpeed ?: speed)
    }

    // 自动连播下一集
    val latestEp by rememberUpdatedState(ep)
    val latestNextEp by rememberUpdatedState(nextEp)
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                slide.firstFrame(player.currentMediaItem?.mediaId)
            }

            override fun onPlayerError(failure: androidx.media3.common.PlaybackException) {
                if (player.currentMediaItem?.mediaId != latestEp.toString()) return
                // 预取地址过期时仅回退一次，重新从当前站点请求本集。
                if (session.usingPreload(latestEp)) reloadNonce++
                else error = "播放失败，请重试（" + failure.errorCodeName + "）"
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_ENDED && latestNextEp != null && player.currentMediaItem?.mediaId == latestEp.toString()) {
                    autoNextCountdown = 3
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(autoNextCountdown, session.foreground) {
        if (!session.foreground) return@LaunchedEffect
        val count = autoNextCountdown ?: return@LaunchedEffect
        if (count <= 0) {
            autoNextCountdown = null
            nextEp?.let { switchEpisode(it) }
        } else {
            delay(1000)
            if (autoNextCountdown == count) autoNextCountdown = count - 1
        }
    }

    // 进度轮询 + 定期记录观看位置
    LaunchedEffect(player, session.foreground) {
        if (!session.foreground) return@LaunchedEffect
        var tick = 0
        while (true) {
            position = player.currentPosition.coerceAtLeast(0L)
            buffered = player.bufferedPosition.coerceAtLeast(0L)
            duration = player.duration.coerceAtLeast(0L)
            tick += 1
            if (tick % 10 == 0 && player.isPlaying && position > 3_000L) {
                session.persistProgress(flush = tick % 30 == 0)
            }
            delay(500)
        }
    }

    // 横屏控制栏自动隐藏（打开面板、拖拽或暂停时不自动隐藏）
    LaunchedEffect(controlsVisible, interaction, isPlaying, sheet, dragging, scrubbing, landscape) {
        if (landscape && controlsVisible && isPlaying && sheet == PlayerSheet.NONE && !dragging && !scrubbing) {
            delay(3600)
            controlsVisible = false
        }
    }

    // 竖屏中控层（仅中间播放键）自动隐藏
    LaunchedEffect(controlsVisible, interaction, isPlaying, sheet, dragging, scrubbing, landscape) {
        if (!landscape && controlsVisible && isPlaying && sheet == PlayerSheet.NONE && !dragging && !scrubbing) {
            delay(3000)
            controlsVisible = false
        }
    }

    // 锁屏按钮自动隐藏
    LaunchedEffect(lockButtonVisible, interaction, locked) {
        if (locked && lockButtonVisible) {
            delay(2800)
            lockButtonVisible = false
        }
    }

    // Toast 自动消失
    LaunchedEffect(toastSeq) {
        if (toastText != null) {
            delay(1800)
            toastText = null
        }
    }

    // 长按临时 2 倍速，松手或切至后台恢复常用倍速
    LaunchedEffect(pressed, dragging, locked, session.foreground) {
        if (!session.foreground) {
            pressed = false
            tempSpeed = null
            return@LaunchedEffect
        }
        if (pressed && !dragging && !locked) {
            delay(360)
            if (pressed && !dragging && !locked) {
                tempSpeed = 2f
                suppressNextTap = true
            }
        }
    }

    val displayPos = when {
        dragging -> dragCurrent
        scrubbing -> scrubPos
        else -> position
    }

    val hasPrev = ep > minEp
    val hasNext = ep < maxEp

    val gestureOverlay: @Composable (Modifier) -> Unit = { mod ->
        Box(
            mod
                .pointerInput(locked, sheet) {
                    detectTapGestures(
                        onPress = {
                            if (!locked && sheet == PlayerSheet.NONE) {
                                pressed = true
                                try {
                                    tryAwaitRelease()
                                } finally {
                                    pressed = false
                                    tempSpeed = null
                                }
                            }
                        },
                        onTap = {
                            if (suppressNextTap) {
                                suppressNextTap = false
                                return@detectTapGestures
                            }
                            if (sheet != PlayerSheet.NONE) {
                                sheet = PlayerSheet.NONE
                            } else if (locked) {
                                lockButtonVisible = !lockButtonVisible
                                interaction += 1
                            } else {
                                controlsVisible = !controlsVisible
                                interaction += 1
                            }
                        },
                        onDoubleTap = { offset ->
                            if (locked || sheet != PlayerSheet.NONE) return@detectTapGestures
                            val ratio = offset.x / size.width.coerceAtLeast(1)
                            when {
                                ratio < 0.32f -> {
                                    val target = (player.currentPosition - 10_000L).coerceAtLeast(0L)
                                    player.seekTo(target)
                                    position = target
                                    showToast("快退 10 秒")
                                }
                                ratio > 0.68f -> {
                                    val dur = player.duration.coerceAtLeast(0L)
                                    val target = (player.currentPosition + 10_000L).coerceAtMost(dur)
                                    player.seekTo(target)
                                    position = target
                                    showToast("快进 10 秒")
                                }
                                else -> {
                                    if (player.isPlaying) {
                                        session.pause()
                                        controlsVisible = true
                                        interaction += 1
                                    } else {
                                        session.play()
                                        poke()
                                    }
                                }
                            }
                        }
                    )
                }
                .pointerInput(locked, sheet, ep, landscape) {
                    if (locked || sheet != PlayerSheet.NONE) return@pointerInput
                    val threshold = minOf(size.height * 0.18f, 88.dp.toPx())
                    val fling = 660.dp.toPx()
                    val velocity = VelocityTracker()
                    var vertical: Boolean? = null
                    var distance = 0f
                    detectDragGestures(
                        onDragStart = {
                            vertical = null
                            velocity.resetTracking()
                            distance = 0f
                            pressed = false
                            tempSpeed = null
                            suppressNextTap = false
                        },
                        onDrag = { change, amount ->
                            if (vertical == null) {
                                vertical = abs(amount.y) > abs(amount.x)
                                if (vertical == false) {
                                    dragging = true
                                    dragStartPos = player.currentPosition.coerceAtLeast(0L)
                                    dragCurrent = dragStartPos
                                }
                            }
                            change.consume()
                            if (vertical == true) {
                                distance += amount.y
                                velocity.addPosition(change.uptimeMillis, change.position)
                                slide.drag(distance, size.height, episodes.adjacent(ep, distance < 0))
                            } else {
                                val dur = player.duration.coerceAtLeast(0L)
                                val span = dur.coerceIn(30_000L, 180_000L)
                                val delta = (amount.x / size.width.coerceAtLeast(1) * span).toLong()
                                if (dur > 0L) dragCurrent = (dragCurrent + delta).coerceIn(0L, dur)
                            }
                        },
                        onDragEnd = {
                            if (dragging) {
                                player.seekTo(dragCurrent)
                                position = dragCurrent
                                dragging = false
                                interaction += 1
                            } else if (vertical == true) {
                                val speedY = velocity.calculateVelocity().y
                                val flick = abs(distance) >= 24.dp.toPx() && abs(speedY) > fling && speedY * distance > 0f
                                val commit = abs(distance) >= threshold || flick
                                if (commit && slide.incoming == null) {
                                    showToast(if (distance < 0) "已是最后一集" else "已是第一集")
                                }
                                if (commit && slide.incoming != null) autoNextCountdown = null
                                slide.settle(size.height, commit, ::switchEpisode)
                            }
                        },
                        onDragCancel = {
                            dragging = false
                            if (vertical == true) slide.settle(size.height, false, ::switchEpisode)
                        }
                    )
                }
        )
    }

    if (!landscape) {
        // ============================================================
        // 竖屏模式：顶部标题栏 + 中间纯净视频区 + 底部独立控制坞
        // 进度条完全位于视频区域之外，绝对不遮挡视频画面和字幕
        // ============================================================
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Column(Modifier.fillMaxSize()) {
                // 顶部独立导航栏（位于视频上方，不覆盖画面）
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0A0B0F))
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlayerIconButton(onClick = {
                        session.persistProgress()
                        onBack()
                    }) {
                        BackChevronIcon(tint = TextPrimary, size = 20.dp)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(
                            video.title,
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "第 $ep 集 · 共 ${episodes.size} 集",
                            color = Muted,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                    // 画面比例切换
                    PlayerPillChip(
                        text = resizeMode.label,
                        active = resizeMode == VideoResizeMode.FILL,
                        onClick = {
                            resizeMode = if (resizeMode == VideoResizeMode.FIT) VideoResizeMode.FILL else VideoResizeMode.FIT
                            showToast("画面：${resizeMode.label}")
                        }
                    )
                    Spacer(Modifier.width(4.dp))
                    PlayerIconButton(onClick = { applyOrientation(true) }) {
                        FullscreenIcon(isFullscreen = false, tint = TextPrimary, size = 19.dp)
                    }
                }

                // 中间纯净视频区（无进度条遮挡）
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color.Black)
                ) {
                    SlidingVideo(slide, video, ep) {
                        VideoSurface(player, showController = false, resizeMode, Modifier.fillMaxSize())
                    }

                    gestureOverlay(Modifier.fillMaxSize())

                    // 仅在点击画面或暂停时于中心浮现轻量化播放键
                    CenterPlayButton(
                        visible = slide.incoming == null && slide.waitingFor == null && (controlsVisible || !isPlaying) && !loading && !isBuffering && error == null && !dragging && sheet == PlayerSheet.NONE,
                        isPlaying = isPlaying,
                        onClick = {
                            if (isPlaying) session.pause() else session.play()
                            poke()
                        },
                        modifier = Modifier.align(Alignment.Center)
                    )

                    // 顶部悬浮状态提示（2x 倍速 / 滑动预览 / 轻提示），绝不挡底部字幕
                    PlayerStatusBadges(
                        tempSpeed = tempSpeed,
                        dragging = dragging,
                        dragCurrent = dragCurrent,
                        dragStartPos = dragStartPos,
                        duration = duration,
                        toastText = toastText,
                        autoNextCountdown = autoNextCountdown,
                        nextEp = nextEp,
                        onPlayNextNow = { episodes.adjacent(ep, true)?.let { switchEpisode(it) } },
                        onCancelAutoNext = { autoNextCountdown = null },
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
                    )

                    if (loading || isBuffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            color = Amber,
                            strokeWidth = 3.dp
                        )
                    }

                    error?.let { msg ->
                        PlayerErrorOverlay(
                            message = msg,
                            onRetry = { reloadNonce += 1 },
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }

                // 底部独立播放控制坞（位于视频下方，完全不遮挡画面）
                Box(Modifier.fillMaxWidth().height(0.5.dp).background(BorderSubtle))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0C0D12))
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    // 紧凑进度条行
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            formatTime(displayPos),
                            color = if (scrubbing || dragging) Amber else TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                        SlimSeekBar(
                            positionMs = displayPos,
                            bufferedMs = buffered,
                            durationMs = duration,
                            onScrubbing = { pos ->
                                scrubbing = true
                                scrubPos = pos
                            },
                            onSeekFinished = { pos ->
                                scrubbing = false
                                player.seekTo(pos)
                                position = pos
                                interaction += 1
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 10.dp)
                        )
                        Text(
                            formatTime(duration),
                            color = Muted,
                            fontSize = 11.sp
                        )
                    }

                    Spacer(Modifier.height(6.dp))

                    // 功能按钮行：左侧播控，右侧倍速/选集/横屏
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Amber)
                                .clickable {
                                    if (isPlaying) session.pause() else session.play()
                                    poke()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            PlayPauseIcon(isPlaying = isPlaying, tint = Color.Black, size = 18.dp)
                        }
                        Spacer(Modifier.width(6.dp))
                        PlayerIconButton(
                            enabled = hasPrev,
                            onClick = { episodes.adjacent(ep, false)?.let { switchEpisode(it) } }
                        ) {
                            SkipEpisodeIcon(
                                next = false,
                                tint = if (hasPrev) TextPrimary else Muted.copy(alpha = 0.35f),
                                size = 19.dp
                            )
                        }
                        PlayerIconButton(
                            enabled = hasNext,
                            onClick = { episodes.adjacent(ep, true)?.let { switchEpisode(it) } }
                        ) {
                            SkipEpisodeIcon(
                                next = true,
                                tint = if (hasNext) TextPrimary else Muted.copy(alpha = 0.35f),
                                size = 19.dp
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        PlayerPillChip(
                            text = if (speed == 1f) "倍速" else speedLabel(speed),
                            active = speed != 1f || sheet == PlayerSheet.SPEED,
                            onClick = { sheet = PlayerSheet.SPEED }
                        )
                        Spacer(Modifier.width(6.dp))
                        PlayerPillChip(
                            text = "选集",
                            active = sheet == PlayerSheet.EPISODES,
                            leadingIcon = {
                                EpisodesGridIcon(
                                    tint = if (sheet == PlayerSheet.EPISODES) Amber else TextPrimary,
                                    size = 13.dp
                                )
                            },
                            onClick = { sheet = PlayerSheet.EPISODES }
                        )
                        Spacer(Modifier.width(6.dp))
                        PlayerPillChip(
                            text = "横屏",
                            active = false,
                            leadingIcon = {
                                FullscreenIcon(isFullscreen = false, tint = TextPrimary, size = 13.dp)
                            },
                            onClick = { applyOrientation(true) }
                        )
                    }
                }
            }

            // 竖屏底部弹层遮罩（倍速 / 选集）
            AnimatedVisibility(
                visible = sheet != PlayerSheet.NONE,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { sheet = PlayerSheet.NONE }
                )
            }

            AnimatedVisibility(
                visible = sheet == PlayerSheet.SPEED,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                PortraitSpeedSheet(
                    currentSpeed = speed,
                    onSelect = {
                        session.chooseSpeed(it)
                        sheet = PlayerSheet.NONE
                        showToast("倍速 ${speedLabel(it)}")
                    },
                    onClose = { sheet = PlayerSheet.NONE }
                )
            }

            AnimatedVisibility(
                visible = sheet == PlayerSheet.EPISODES,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                PortraitEpisodeSheet(
                    episodes = episodes,
                    currentEp = ep,
                    onSelect = { switchEpisode(it) },
                    onClose = { sheet = PlayerSheet.NONE }
                )
            }
        }
    } else {
        // ============================================================
        // 横屏全屏模式：
        // - 正常播放 100% 纯净画面，无任何常驻进度条遮挡
        // - 轻触呼出极简贴边控制栏（约 60dp，比旧版缩小 70%）
        // - 倍速 / 选集采用右侧抽屉，呼出时自动隐藏底栏避免杂乱
        // - 支持屏幕锁定、挖孔屏安全区避让、双击快进退、长按 2x
        // ============================================================
        val safeInsets = WindowInsets.displayCutout.union(WindowInsets.navigationBars)
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            SlidingVideo(slide, video, ep) {
                VideoSurface(player, showController = false, resizeMode, Modifier.fillMaxSize())
            }

            gestureOverlay(Modifier.fillMaxSize())

            val showOverlay = controlsVisible && !locked && sheet == PlayerSheet.NONE && slide.incoming == null && slide.waitingFor == null

            // 横屏顶部贴边栏
            AnimatedVisibility(
                visible = showOverlay,
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut() + slideOutVertically { -it / 2 },
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                            )
                        )
                        .windowInsetsPadding(WindowInsets.displayCutout)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlayerIconButton(onClick = { applyOrientation(false) }) {
                        BackChevronIcon(tint = Color.White, size = 21.dp)
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "${video.title} · 第${ep}集",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    PlayerPillChip(
                        text = resizeMode.label,
                        active = resizeMode == VideoResizeMode.FILL,
                        leadingIcon = {
                            AspectRatioIcon(
                                filled = resizeMode == VideoResizeMode.FILL,
                                tint = if (resizeMode == VideoResizeMode.FILL) Amber else Color.White,
                                size = 14.dp
                            )
                        },
                        onClick = {
                            resizeMode = if (resizeMode == VideoResizeMode.FIT) VideoResizeMode.FILL else VideoResizeMode.FIT
                            showToast("画面：${resizeMode.label}")
                            poke()
                        }
                    )
                }
            }

            // 左侧锁屏按钮（控制栏显示或锁屏后轻触可见）
            AnimatedVisibility(
                visible = (showOverlay || (locked && lockButtonVisible)) && sheet == PlayerSheet.NONE,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(start = 16.dp)
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (locked) AmberSoft else Color.Black.copy(alpha = 0.52f))
                        .border(
                            1.dp,
                            if (locked) Amber else Color.White.copy(alpha = 0.22f),
                            CircleShape
                        )
                        .clickable {
                            locked = !locked
                            if (locked) {
                                controlsVisible = false
                                lockButtonVisible = true
                                showToast("已锁定屏幕")
                            } else {
                                lockButtonVisible = false
                                poke()
                                showToast("已解锁屏幕")
                            }
                            interaction += 1
                        },
                    contentAlignment = Alignment.Center
                ) {
                    LockScreenIcon(
                        locked = locked,
                        tint = if (locked) Amber else Color.White,
                        size = 18.dp
                    )
                }
            }

            // 横屏底部极简贴边控制栏（绝不堆叠选集条或下拉菜单）
            AnimatedVisibility(
                visible = showOverlay,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.84f))
                            )
                        )
                        .windowInsetsPadding(safeInsets)
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
                ) {
                    // 极细进度条（紧贴控制栏上方，仅 22dp 高度）
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            formatTime(displayPos),
                            color = if (scrubbing || dragging) Amber else Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                        SlimSeekBar(
                            positionMs = displayPos,
                            bufferedMs = buffered,
                            durationMs = duration,
                            touchHeight = 22.dp,
                            trackHeight = 3.dp,
                            onScrubbing = { pos ->
                                scrubbing = true
                                scrubPos = pos
                            },
                            onSeekFinished = { pos ->
                                scrubbing = false
                                player.seekTo(pos)
                                position = pos
                                poke()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 10.dp)
                        )
                        Text(
                            formatTime(duration),
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 11.sp
                        )
                    }

                    Spacer(Modifier.height(4.dp))

                    // 单行紧凑控制栏
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Amber)
                                .clickable {
                                    if (isPlaying) session.pause() else session.play()
                                    poke()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            PlayPauseIcon(isPlaying = isPlaying, tint = Color.Black, size = 17.dp)
                        }
                        Spacer(Modifier.width(4.dp))
                        PlayerIconButton(
                            enabled = hasPrev,
                            onClick = { episodes.adjacent(ep, false)?.let { switchEpisode(it) } }
                        ) {
                            SkipEpisodeIcon(
                                next = false,
                                tint = if (hasPrev) Color.White else Color.White.copy(alpha = 0.3f),
                                size = 19.dp
                            )
                        }
                        PlayerIconButton(
                            enabled = hasNext,
                            onClick = { episodes.adjacent(ep, true)?.let { switchEpisode(it) } }
                        ) {
                            SkipEpisodeIcon(
                                next = true,
                                tint = if (hasNext) Color.White else Color.White.copy(alpha = 0.3f),
                                size = 19.dp
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        // 倍速抽屉入口
                        PlayerPillChip(
                            text = if (speed == 1f) "倍速" else speedLabel(speed),
                            active = speed != 1f,
                            onClick = {
                                sheet = PlayerSheet.SPEED
                                controlsVisible = false
                            }
                        )
                        Spacer(Modifier.width(8.dp))
                        // 选集抽屉入口
                        PlayerPillChip(
                            text = "选集 $ep/${episodes.size}",
                            active = false,
                            leadingIcon = {
                                EpisodesGridIcon(tint = Color.White, size = 13.dp)
                            },
                            onClick = {
                                sheet = PlayerSheet.EPISODES
                                controlsVisible = false
                            }
                        )
                        Spacer(Modifier.width(6.dp))
                        // 退出横屏
                        PlayerIconButton(onClick = { applyOrientation(false) }) {
                            FullscreenIcon(isFullscreen = true, tint = Color.White, size = 19.dp)
                        }
                    }
                }
            }

            // 顶部悬浮状态提示（2x 倍速 / 拖拽进度 / Toast / 自动连播）
            PlayerStatusBadges(
                tempSpeed = tempSpeed,
                dragging = dragging,
                dragCurrent = dragCurrent,
                dragStartPos = dragStartPos,
                duration = duration,
                toastText = toastText,
                autoNextCountdown = autoNextCountdown,
                nextEp = nextEp,
                onPlayNextNow = { episodes.adjacent(ep, true)?.let { switchEpisode(it) } },
                onCancelAutoNext = { autoNextCountdown = null },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (showOverlay) 54.dp else 18.dp)
            )

            // 右侧抽屉点击外部关闭层
            AnimatedVisibility(
                visible = sheet != PlayerSheet.NONE,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.35f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { sheet = PlayerSheet.NONE }
                )
            }

            // 横屏右侧抽屉：倍速
            AnimatedVisibility(
                visible = sheet == PlayerSheet.SPEED,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut(),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                LandscapeSpeedDrawer(
                    currentSpeed = speed,
                    onSelect = {
                        session.chooseSpeed(it)
                        sheet = PlayerSheet.NONE
                        showToast("倍速 ${speedLabel(it)}")
                    }
                )
            }

            // 横屏右侧抽屉：选集
            AnimatedVisibility(
                visible = sheet == PlayerSheet.EPISODES,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut(),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                LandscapeEpisodeDrawer(
                    episodes = episodes,
                    currentEp = ep,
                    onSelect = { switchEpisode(it) }
                )
            }

            if (loading || isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = Amber,
                    strokeWidth = 3.dp
                )
            }

            error?.let { msg ->
                PlayerErrorOverlay(
                    message = msg,
                    onRetry = { reloadNonce += 1 },
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
    }
}

@Composable
private fun CenterPlayButton(
    visible: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.52f))
                .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            PlayPauseIcon(isPlaying = isPlaying, tint = Color.White, size = 24.dp)
        }
    }
}

@Composable
private fun PlayerIconButton(
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun PlayerPillChip(
    text: String,
    active: Boolean,
    leadingIcon: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (active) AmberSoft else Color.White.copy(alpha = 0.12f))
            .border(
                1.dp,
                if (active) Amber.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.14f),
                RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        leadingIcon?.invoke()
        Text(
            text = text,
            color = if (active) Amber else Color.White,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}

@Composable
private fun PlayerStatusBadges(
    tempSpeed: Float?,
    dragging: Boolean,
    dragCurrent: Long,
    dragStartPos: Long,
    duration: Long,
    toastText: String?,
    autoNextCountdown: Int?,
    nextEp: Int?,
    onPlayNextNow: () -> Unit,
    onCancelAutoNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (tempSpeed != null) {
            Text(
                "▶▶ ${speedLabel(tempSpeed)} 倍速中",
                color = Amber,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(20.dp))
                    .border(1.dp, Amber.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }
        if (dragging) {
            val deltaSec = ((dragCurrent - dragStartPos) / 1000L)
            val sign = if (deltaSec >= 0) "+" else ""
            Row(
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.76f), RoundedCornerShape(12.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "${formatTime(dragCurrent)} / ${formatTime(duration)}",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "${sign}${deltaSec}s",
                    color = Amber,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        if (autoNextCountdown != null && nextEp != null) {
            Row(
                modifier = Modifier
                    .background(Color(0xE614161D), RoundedCornerShape(22.dp))
                    .border(1.dp, Amber.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "${autoNextCountdown}s 后播放第 $nextEp 集",
                    color = TextPrimary,
                    fontSize = 12.sp
                )
                Text(
                    "立即播放",
                    color = Amber,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(onClick = onPlayNextNow)
                )
                Text(
                    "取消",
                    color = Muted,
                    fontSize = 12.sp,
                    modifier = Modifier.clickable(onClick = onCancelAutoNext)
                )
            }
        }
        if (toastText != null && !dragging) {
            Text(
                toastText,
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
private fun PlayerErrorOverlay(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(24.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xE614161D))
            .border(1.dp, Danger.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(message, color = Danger, fontSize = 13.sp)
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Color.Black),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)
        ) {
            Text("重新加载", fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun LandscapeSpeedDrawer(
    currentSpeed: Float,
    onSelect: (Float) -> Unit
) {
    Column(
        Modifier
            .fillMaxHeight()
            .width(220.dp)
            .background(Color(0xEB101218))
            .border(0.5.dp, BorderSubtle)
            .windowInsetsPadding(WindowInsets.displayCutout)
            .padding(horizontal = 16.dp, vertical = 16.dp)
    ) {
        Text("播放倍速", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text("长按屏幕可临时 2.0x", color = Muted, fontSize = 11.sp)
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(SPEEDS) { value ->
                val active = value == currentSpeed
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) AmberSoft else PanelElevated)
                        .border(
                            1.dp,
                            if (active) Amber else BorderSubtle,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelect(value) }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        speedLabel(value),
                        color = if (active) Amber else TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    if (active) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Amber)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LandscapeEpisodeDrawer(
    episodes: List<Episode>,
    currentEp: Int,
    onSelect: (Int) -> Unit
) {
    var reversed by remember { mutableStateOf(false) }
    val ordered = remember(episodes, reversed) { if (reversed) episodes.reversed() else episodes }
    val pageSize = 20
    val chunks = remember(ordered) { ordered.chunked(pageSize) }
    val initialChunk = remember(ordered, currentEp) {
        chunks.indexOfFirst { list -> list.any { it.num == currentEp } }.coerceAtLeast(0)
    }
    var selectedChunk by remember(ordered) { mutableIntStateOf(initialChunk) }
    val currentList = chunks.getOrElse(selectedChunk) { ordered }

    Column(
        Modifier
            .fillMaxHeight()
            .width(300.dp)
            .background(Color(0xEB101218))
            .border(0.5.dp, BorderSubtle)
            .windowInsetsPadding(WindowInsets.displayCutout)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "选集",
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.width(6.dp))
            Text("共 ${episodes.size} 集", color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(
                if (reversed) "倒序" else "正序",
                color = Amber,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(AmberSoft)
                    .clickable { reversed = !reversed }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }

        if (chunks.size > 1) {
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(chunks.indices.toList()) { idx ->
                    val first = chunks[idx].first().num
                    val last = chunks[idx].last().num
                    val active = idx == selectedChunk
                    Text(
                        "$first-$last",
                        color = if (active) Color.Black else Muted,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) Amber else PanelElevated)
                            .clickable { selectedChunk = idx }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            gridItems(currentList) { episode ->
                val active = episode.num == currentEp
                Box(
                    Modifier
                        .height(42.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (active) AmberSoft else PanelElevated)
                        .border(
                            1.dp,
                            if (active) Amber else BorderSubtle,
                            RoundedCornerShape(9.dp)
                        )
                        .clickable { onSelect(episode.num) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${episode.num}",
                        color = if (active) Amber else TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun PortraitSpeedSheet(
    currentSpeed: Float,
    onSelect: (Float) -> Unit,
    onClose: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(Panel)
            .border(0.5.dp, BorderSubtle, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("播放倍速", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                "关闭",
                color = Muted,
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        Spacer(Modifier.height(4.dp))
        Text("播放时长按画面可临时开启 2.0x 倍速", color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(14.dp))
        SPEEDS.chunked(3).forEach { rowItems ->
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { value ->
                    val active = value == currentSpeed
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (active) AmberSoft else PanelElevated)
                            .border(
                                1.dp,
                                if (active) Amber else BorderSubtle,
                                RoundedCornerShape(11.dp)
                            )
                            .clickable { onSelect(value) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            speedLabel(value),
                            color = if (active) Amber else TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
                repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun PortraitEpisodeSheet(
    episodes: List<Episode>,
    currentEp: Int,
    onSelect: (Int) -> Unit,
    onClose: () -> Unit
) {
    var reversed by remember { mutableStateOf(false) }
    val ordered = remember(episodes, reversed) { if (reversed) episodes.reversed() else episodes }
    val pageSize = 30
    val chunks = remember(ordered) { ordered.chunked(pageSize) }
    val initialChunk = remember(ordered, currentEp) {
        chunks.indexOfFirst { list -> list.any { it.num == currentEp } }.coerceAtLeast(0)
    }
    var selectedChunk by remember(ordered) { mutableIntStateOf(initialChunk) }
    val currentList = chunks.getOrElse(selectedChunk) { ordered }

    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 420.dp)
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(Panel)
            .border(0.5.dp, BorderSubtle, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "选集 · 共 ${episodes.size} 集",
                color = TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Text(
                if (reversed) "倒序" else "正序",
                color = Amber,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(AmberSoft)
                    .clickable { reversed = !reversed }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "关闭",
                color = Muted,
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }

        if (chunks.size > 1) {
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(chunks.indices.toList()) { idx ->
                    val first = chunks[idx].first().num
                    val last = chunks[idx].last().num
                    val active = idx == selectedChunk
                    Text(
                        "$first-$last",
                        color = if (active) Color.Black else Muted,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (active) Amber else PanelElevated)
                            .clickable { selectedChunk = idx }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyVerticalGrid(
            columns = GridCells.Fixed(5),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
        ) {
            gridItems(currentList) { episode ->
                val active = episode.num == currentEp
                Box(
                    Modifier
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) AmberSoft else PanelElevated)
                        .border(
                            1.dp,
                            if (active) Amber else BorderSubtle,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelect(episode.num) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${episode.num}",
                        color = if (active) Amber else TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx != null) {
        if (ctx is Activity) return ctx
        ctx = (ctx as? ContextWrapper)?.baseContext
    }
    return null
}

private fun hideSystemBars(activity: Activity) {
    val controller = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
    controller.hide(WindowInsetsCompat.Type.systemBars())
    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
}

private fun showSystemBars(activity: Activity) {
    WindowInsetsControllerCompat(activity.window, activity.window.decorView)
        .show(WindowInsetsCompat.Type.systemBars())
}
