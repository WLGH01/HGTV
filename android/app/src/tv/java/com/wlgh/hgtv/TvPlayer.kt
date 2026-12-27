@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.wlgh.hgtv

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
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.wlgh.hgtv.data.Episode
import com.wlgh.hgtv.data.adjacent
import com.wlgh.hgtv.data.Video
import com.wlgh.hgtv.ui.Amber
import com.wlgh.hgtv.ui.AmberSoft
import com.wlgh.hgtv.ui.BorderSubtle
import com.wlgh.hgtv.ui.Danger
import com.wlgh.hgtv.ui.Muted
import com.wlgh.hgtv.ui.Panel
import com.wlgh.hgtv.ui.PanelElevated
import com.wlgh.hgtv.ui.SPEEDS
import com.wlgh.hgtv.ui.TextPrimary
import com.wlgh.hgtv.ui.VideoResizeMode
import com.wlgh.hgtv.ui.VideoSurface
import com.wlgh.hgtv.ui.formatTime
import com.wlgh.hgtv.ui.rememberEpisodePlayer
import com.wlgh.hgtv.ui.speedLabel
import kotlinx.coroutines.delay

private enum class TvPlayerPanel { NONE, CONTROLS, SPEED, EPISODES }

@Composable
internal fun TvPlayer(video: Video, initialEp: Int, onBack: () -> Unit) {
    val api = LocalApi.current
    val context = LocalContext.current
    val session = rememberEpisodePlayer(video.id)
    val player = session.player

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
    var speed by remember { mutableFloatStateOf(1f) }
    var resizeMode by remember { mutableStateOf(VideoResizeMode.FIT) }
    var loading by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(false) }

    var panel by remember { mutableStateOf(TvPlayerPanel.NONE) }
    var drawerFromControls by remember { mutableStateOf(false) }
    var hintVisible by remember { mutableStateOf(true) }
    var seekOsd by remember { mutableStateOf(false) }
    var seekOsdSeq by remember { mutableIntStateOf(0) }
    var seekDeltaLabel by remember { mutableStateOf("") }
    var seekPosition by remember { mutableLongStateOf(0L) }
    var bufferedPosition by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }

    var toastText by remember { mutableStateOf<String?>(null) }
    var toastSeq by remember { mutableIntStateOf(0) }
    var autoNextCountdown by remember { mutableStateOf<Int?>(null) }

    val rootFocus = remember { FocusRequester() }
    val resumeFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }

    fun showToast(msg: String) {
        toastText = msg
        toastSeq += 1
    }

    fun persistProgress() {
        val pos = player.currentPosition.coerceAtLeast(0L)
        if (pos > 0L && player.currentMediaItem?.mediaId == ep.toString()) {
            api.store.updateHistoryPosition(context, video.id, ep, pos)
        }
    }

    fun switchEpisode(targetEp: Int) {
        val clamped = episodes.firstOrNull { it.num == targetEp }?.num ?: return
        if (clamped == ep) {
            panel = TvPlayerPanel.NONE
            return
        }
        persistProgress()
        autoNextCountdown = null
        panel = TvPlayerPanel.NONE
        ep = clamped
    }

    fun seekBy(deltaMs: Long) {
        val target = (player.currentPosition + deltaMs).coerceIn(0L, duration.coerceAtLeast(0L))
        player.seekTo(target)
        seekPosition = target
        val sec = (deltaMs / 1000L)
        seekDeltaLabel = if (sec >= 0) "+${sec}s" else "${sec}s"
        if (panel == TvPlayerPanel.NONE) {
            seekOsd = true
            seekOsdSeq += 1
        }
    }

    fun openDrawer(target: TvPlayerPanel) {
        drawerFromControls = panel == TvPlayerPanel.CONTROLS
        panel = target
    }

    fun openControls() {
        panel = TvPlayerPanel.CONTROLS
        player.pause()
    }

    fun closePanel(resumePlayback: Boolean) {
        panel = TvPlayerPanel.NONE
        if (resumePlayback) player.play()
        runCatching { rootFocus.requestFocus() }
    }

    BackHandler {
        when {
            autoNextCountdown != null -> {
                autoNextCountdown = null
                showToast("已取消自动连播")
            }
            panel == TvPlayerPanel.SPEED || panel == TvPlayerPanel.EPISODES -> {
                if (drawerFromControls) panel = TvPlayerPanel.CONTROLS else closePanel(false)
            }
            panel == TvPlayerPanel.CONTROLS -> closePanel(true)
            else -> {
                persistProgress()
                onBack()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { persistProgress() }
    }

    LaunchedEffect(ep, reloadNonce) {
        loading = true
        error = null
        autoNextCountdown = null
        panel = TvPlayerPanel.NONE
        player.pause()
        val saved = api.store.historyFor(context, video.id)
        val resumeMs = if (saved != null && saved.ep == ep && saved.positionMs > 5_000L) {
            saved.positionMs
        } else {
            0L
        }
        runCatching { session.select(ep) }
            .onSuccess {
                player.setPlaybackSpeed(speed)
                player.prepare()
                if (resumeMs > 0L) {
                    player.seekTo(resumeMs)
                    showToast("已续播至 ${formatTime(resumeMs)}")
                }
                player.play()
                api.store.addHistory(context, video, ep, resumeMs)
            }
            .onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                error = it.message ?: "播放地址解析失败"
            }
        loading = false
        withFrameNanos { }
        if (error != null) {
            runCatching { retryFocus.requestFocus() }
        } else {
            runCatching { rootFocus.requestFocus() }
        }
    }

    LaunchedEffect(ep, isPlaying, loading, reloadNonce) {
        if (isPlaying && !loading && player.currentMediaItem?.mediaId == ep.toString()) {
            episodes.firstOrNull { it.num > ep }?.let { session.preload(it.num) }
        }
    }

    LaunchedEffect(speed) {
        player.setPlaybackSpeed(speed)
    }

    val latestEp by rememberUpdatedState(ep)
    val latestMaxEp by rememberUpdatedState(maxEp)
    DisposableEffect(player) {
        val listener = object : Player.Listener {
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
                if (state == Player.STATE_ENDED && latestEp < latestMaxEp) {
                    autoNextCountdown = 3
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(autoNextCountdown) {
        val count = autoNextCountdown ?: return@LaunchedEffect
        if (count <= 0) {
            autoNextCountdown = null
            if (ep < maxEp) episodes.adjacent(ep, true)?.let { switchEpisode(it) }
        } else {
            delay(1000)
            if (autoNextCountdown == count) autoNextCountdown = count - 1
        }
    }

    LaunchedEffect(player) {
        var tick = 0
        while (true) {
            seekPosition = player.currentPosition.coerceAtLeast(0L)
            bufferedPosition = player.bufferedPosition.coerceAtLeast(0L)
            duration = player.duration.coerceAtLeast(0L)
            tick += 1
            if (tick % 10 == 0 && player.isPlaying && seekPosition > 3_000L) {
                api.store.updateHistoryPosition(context, video.id, ep, seekPosition)
            }
            delay(500)
        }
    }

    // 焦点协调：进入各面板时精确聚焦目标控件，收起时回到根节点
    LaunchedEffect(panel) {
        withFrameNanos { }
        when (panel) {
            TvPlayerPanel.NONE -> runCatching { rootFocus.requestFocus() }
            TvPlayerPanel.CONTROLS -> runCatching { resumeFocus.requestFocus() }
            TvPlayerPanel.SPEED, TvPlayerPanel.EPISODES -> Unit
        }
    }

    LaunchedEffect(panel, error) {
        if (panel == TvPlayerPanel.NONE && error == null) {
            while (true) {
                delay(1200)
                runCatching { rootFocus.requestFocus() }
            }
        }
    }

    LaunchedEffect(hintVisible) {
        if (hintVisible) {
            delay(4200)
            hintVisible = false
        }
    }

    LaunchedEffect(seekOsdSeq) {
        if (seekOsd) {
            delay(1500)
            seekOsd = false
        }
    }

    LaunchedEffect(toastSeq) {
        if (toastText != null) {
            delay(2000)
            toastText = null
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(rootFocus)
            .background(Color.Black)
            .onPreviewKeyEvent { event ->
                if (event.key == Key.Menu && error == null) {
                    if (event.type == KeyEventType.KeyUp) {
                        when (panel) {
                            TvPlayerPanel.SPEED -> panel = TvPlayerPanel.EPISODES
                            TvPlayerPanel.EPISODES -> panel = TvPlayerPanel.SPEED
                            else -> openDrawer(TvPlayerPanel.EPISODES)
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                val center = event.key == Key.DirectionCenter || event.key == Key.Enter ||
                    event.key == Key.NumPadEnter || event.key == Key.Spacebar
                if (event.type == KeyEventType.KeyUp) {
                    if (panel == TvPlayerPanel.NONE && error == null) {
                        when {
                            center -> {
                                openControls()
                                return@onPreviewKeyEvent true
                            }
                            event.key == Key.DirectionUp || event.key == Key.DirectionDown -> {
                                val next = event.key == Key.DirectionDown
                                val target = episodes.adjacent(ep, next)
                                if (target == null) {
                                    showToast(if (next) "已是最后一集" else "已是第一集")
                                } else {
                                    switchEpisode(target)
                                    showToast("第 $target 集")
                                }
                                return@onPreviewKeyEvent true
                            }
                        }
                    }
                    return@onPreviewKeyEvent false
                }
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (panel == TvPlayerPanel.NONE && error == null) {
                    when (event.key) {
                        Key.DirectionLeft -> {
                            seekBy(-10_000L)
                            true
                        }
                        Key.DirectionRight -> {
                            seekBy(10_000L)
                            true
                        }
                        Key.DirectionUp, Key.DirectionDown, Key.DirectionCenter, Key.Enter,
                        Key.NumPadEnter, Key.Spacebar -> true
                        else -> false
                    }
                } else {
                    false
                }
            }
            .focusable(enabled = panel == TvPlayerPanel.NONE)
    ) {
        VideoSurface(
            exoPlayer = player,
            showController = false,
            resizeMode = resizeMode,
            modifier = Modifier.fillMaxSize()
        )

        // ============================================================
        // 纯净播放态：顶部极简浮标提示，绝对不在画面下方遮挡字幕
        // ============================================================
        if (panel == TvPlayerPanel.NONE) {
            // 快进/快退微距 OSD（仅顶部胶囊 + 顶部 2dp 细线，完全不遮挡底部字幕）
            AnimatedVisibility(
                visible = seekOsd,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .background(Color.White.copy(alpha = 0.14f))
                    ) {
                        val fraction = if (duration > 0) (seekPosition.toFloat() / duration) else 0f
                        Box(
                            Modifier
                                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                                .height(2.5.dp)
                                .background(Amber)
                        )
                    }
                    Row(
                        Modifier
                            .align(Alignment.End)
                            .padding(top = 14.dp, end = 24.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "${formatTime(seekPosition)} / ${formatTime(duration)}",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (seekDeltaLabel.isNotBlank()) {
                            Text(seekDeltaLabel, color = Amber, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // 首次遥控提示（顶部左侧轻提示，4秒后自动消失）
            AnimatedVisibility(
                visible = hintVisible && !loading && error == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopStart).padding(start = 24.dp, top = 20.dp)
            ) {
                Text(
                    "↑ 上一集 · ↓ 下一集 · 左右 快进退 · 菜单 选集/倍速 · 确定 暂停",
                    color = TextPrimary.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(10.dp))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }

        // 顶部居中状态提示（续播 / 自动连播倒计时）
        Column(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (autoNextCountdown != null) {
                Text(
                    "${autoNextCountdown} 秒后自动播放第 ${ep + 1} 集（按返回键取消）",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .background(Color(0xE614161D), RoundedCornerShape(20.dp))
                        .border(1.dp, Amber.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 16.dp, vertical = 7.dp)
                )
            }
            toastText?.let { msg ->
                Text(
                    msg,
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        // ============================================================
        // 暂停 / 主播控面板（顶部轻标题 + 底部可滚动单行操作栏，适配 60%~150% UI 比例绝不溢屏）
        // ============================================================
        AnimatedVisibility(
            visible = panel == TvPlayerPanel.CONTROLS,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                        )
                    )
                    .padding(horizontal = 28.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${video.title} · 第 $ep 集",
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (speed != 1f) {
                    Text(
                        speedLabel(speed),
                        color = Amber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(AmberSoft)
                            .border(1.dp, Amber.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    "共 ${episodes.size} 集",
                    color = Muted,
                    fontSize = 12.sp
                )
            }
        }

        AnimatedVisibility(
            visible = panel == TvPlayerPanel.CONTROLS,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))
                        )
                    )
                    .padding(horizontal = 28.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 紧凑进度条 + 缓冲条
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(formatTime(seekPosition), color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(12.dp))
                    Box(
                        Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color.White.copy(alpha = 0.18f))
                    ) {
                        val safeDur = duration.coerceAtLeast(1L)
                        val bufFraction = (bufferedPosition.toFloat() / safeDur).coerceIn(0f, 1f)
                        val posFraction = (seekPosition.toFloat() / safeDur).coerceIn(0f, 1f)
                        Box(
                            Modifier
                                .fillMaxWidth(bufFraction)
                                .height(4.dp)
                                .background(Color.White.copy(alpha = 0.34f))
                        )
                        Box(
                            Modifier
                                .fillMaxWidth(posFraction)
                                .height(4.dp)
                                .background(Amber)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(formatTime(duration), color = Muted, fontSize = 12.sp)
                }

                // 可横向滚动的遥控器操作栏（150% UI 比例也不会裁切按钮）
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    item {
                        TvSmallButton(
                            text = "继续播放",
                            selected = true,
                            focusRequester = resumeFocus
                        ) { closePanel(true) }
                    }
                    item { TvSmallButton("快退 30s") { seekBy(-30_000L) } }
                    item { TvSmallButton("快进 30s") { seekBy(30_000L) } }
                    item {
                        TvSmallButton("上一集", enabled = ep > minEp) { episodes.adjacent(ep, false)?.let { switchEpisode(it) } }
                    }
                    item {
                        TvSmallButton("下一集", enabled = ep < maxEp) { episodes.adjacent(ep, true)?.let { switchEpisode(it) } }
                    }
                    item {
                        TvSmallButton("选集 $ep/${episodes.size}") {
                            openDrawer(TvPlayerPanel.EPISODES)
                        }
                    }
                    item {
                        TvSmallButton("倍速 ${speedLabel(speed)}") {
                            openDrawer(TvPlayerPanel.SPEED)
                        }
                    }
                    item {
                        TvSmallButton("画面 ${resizeMode.label}") {
                            resizeMode = if (resizeMode == VideoResizeMode.FIT) VideoResizeMode.FILL else VideoResizeMode.FIT
                            showToast("画面比例：${resizeMode.label}")
                        }
                    }
                }
            }
        }

        // ============================================================
        // 选集与倍速共用一个侧栏，切换时只保留当前页的焦点。
        val drawerOpen = panel == TvPlayerPanel.SPEED || panel == TvPlayerPanel.EPISODES
        AnimatedVisibility(
            visible = drawerOpen,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            val showSpeed = panel == TvPlayerPanel.SPEED
            Column(
                Modifier.fillMaxHeight().width(340.dp)
                    .background(Color(0xEE101218))
                    .border(1.dp, BorderSubtle)
                    .padding(horizontal = 18.dp, vertical = 16.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvSmallButton("选集 · 第 $ep 集", selected = !showSpeed) { panel = TvPlayerPanel.EPISODES }
                    TvSmallButton("倍速 · ${speedLabel(speed)}", selected = showSpeed) { panel = TvPlayerPanel.SPEED }
                }
                Spacer(Modifier.height(8.dp))
                Text("菜单键切换选集 / 倍速 · 返回关闭", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                when (panel) {
                    TvPlayerPanel.SPEED -> TvSpeedDrawer(speed) { value ->
                        speed = value
                        showToast("已切换倍速 ${speedLabel(value)}")
                        closePanel(true)
                    }
                    TvPlayerPanel.EPISODES -> TvEpisodeDrawer(episodes, ep) { target ->
                        if (target == ep) closePanel(true) else switchEpisode(target)
                    }
                    else -> Unit
                }
            }
        }

        if (loading || isBuffering) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = Amber,
                strokeWidth = 3.dp
            )
        }

        error?.let { msg ->
            Column(
                Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xEB14161D))
                    .border(1.dp, Danger.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(msg, color = Danger, fontSize = 15.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvSmallButton("重新加载", selected = true, focusRequester = retryFocus) {
                        reloadNonce += 1
                    }
                    TvSmallButton("返回详情") { onBack() }
                }
            }
        }
    }
}

@Composable
private fun TvSpeedDrawer(
    currentSpeed: Float,
    onSelect: (Float) -> Unit
) {
    val activeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        delay(60)
        runCatching { activeFocus.requestFocus() }
    }

    Column {
        LazyColumn(
            state = rememberLazyListState(SPEEDS.indexOf(currentSpeed).coerceAtLeast(0)),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            itemsIndexed(SPEEDS) { index, value ->
                val active = value == currentSpeed
                val isFocusTarget = active || (currentSpeed !in SPEEDS && index == 2)
                var focused by remember { mutableStateOf(false) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(if (isFocusTarget) Modifier.focusRequester(activeFocus) else Modifier)
                        .onFocusChanged { focused = it.isFocused }
                        .tvKey { onSelect(value) }
                        .focusable()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            when {
                                focused -> Amber
                                active -> AmberSoft
                                else -> PanelElevated
                            }
                        )
                        .border(
                            if (focused) 2.dp else 1.dp,
                            if (focused || active) Amber else BorderSubtle,
                            RoundedCornerShape(10.dp)
                        )
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        speedLabel(value),
                        color = when {
                            focused -> Color.Black
                            active -> Amber
                            else -> TextPrimary
                        },
                        fontSize = 15.sp,
                        fontWeight = if (focused || active) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    if (active) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (focused) Color.Black else Amber)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvEpisodeDrawer(
    episodes: List<Episode>,
    currentEp: Int,
    onSelect: (Int) -> Unit
) {
    val pageSize = 20
    val chunks = remember(episodes) { episodes.chunked(pageSize) }
    val initialChunk = remember(episodes, currentEp) {
        chunks.indexOfFirst { list -> list.any { it.num == currentEp } }.coerceAtLeast(0)
    }
    var selectedChunk by remember(episodes) { mutableIntStateOf(initialChunk) }
    val currentList = chunks.getOrElse(selectedChunk) { episodes }
    val targetFocus = remember { FocusRequester() }
    val targetIndex = currentList.indexOfFirst { it.num == currentEp }.coerceAtLeast(0)
    val grid = rememberLazyGridState(initialFirstVisibleItemIndex = targetIndex / 4 * 4)

    LaunchedEffect(selectedChunk) {
        grid.scrollToItem(targetIndex / 4 * 4)
        withFrameNanos { }
        delay(60)
        runCatching { targetFocus.requestFocus() }
    }

    Column {
        Text("共 ${episodes.size} 集", color = Muted, fontSize = 12.sp)
        if (chunks.size > 1) {
            Spacer(Modifier.height(10.dp))
            LazyRow(state = rememberLazyListState(initialChunk), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(chunks) { idx, list ->
                    val first = list.first().num
                    val last = list.last().num
                    TvSmallButton("$first-$last", selected = idx == selectedChunk) {
                        selectedChunk = idx
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyVerticalGrid(
            state = grid,
            columns = GridCells.Fixed(4),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            gridItemsIndexed(currentList) { idx, episode ->
                val active = episode.num == currentEp
                val isFirstTarget = idx == targetIndex
                var focused by remember { mutableStateOf(false) }
                Box(
                    Modifier
                        .height(46.dp)
                        .then(if (isFirstTarget) Modifier.focusRequester(targetFocus) else Modifier)
                        .onFocusChanged { focused = it.isFocused }
                        .tvKey { onSelect(episode.num) }
                        .focusable()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            when {
                                focused -> Amber
                                active -> AmberSoft
                                else -> PanelElevated
                            }
                        )
                        .border(
                            if (focused) 2.dp else 1.dp,
                            if (focused || active) Amber else BorderSubtle,
                            RoundedCornerShape(10.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${episode.num}",
                        color = when {
                            focused -> Color.Black
                            active -> Amber
                            else -> TextPrimary
                        },
                        fontSize = 14.sp,
                        fontWeight = if (focused || active) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}
