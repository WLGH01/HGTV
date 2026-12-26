@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.wlgh.hgtv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed as rowItemsIndexed
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wlgh.hgtv.data.Api
import com.wlgh.hgtv.data.Episode
import com.wlgh.hgtv.data.Store
import com.wlgh.hgtv.data.Tag
import com.wlgh.hgtv.data.Topic
import com.wlgh.hgtv.data.Video
import com.wlgh.hgtv.ui.Amber
import com.wlgh.hgtv.ui.AmberSoft
import com.wlgh.hgtv.ui.Bg
import com.wlgh.hgtv.ui.BorderSubtle
import com.wlgh.hgtv.ui.CoverImage
import com.wlgh.hgtv.ui.Danger
import com.wlgh.hgtv.ui.Muted
import com.wlgh.hgtv.ui.Panel
import com.wlgh.hgtv.ui.PanelElevated
import com.wlgh.hgtv.ui.TextPrimary
import com.wlgh.hgtv.ui.formatCount
import com.wlgh.hgtv.ui.formatTime
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

private sealed interface TvRoute {
    data object Home : TvRoute
    data class Detail(val id: String, val title: String) : TvRoute
    data class Player(val video: Video, val ep: Int) : TvRoute
    data class Topic(val slug: String, val title: String) : TvRoute
    data class Tag(val slug: String, val title: String) : TvRoute
    data class SearchList(val keyword: String) : TvRoute
}

private data class TvNavItem(val label: String, val icon: ImageVector)

/** 大屏基础缩放：TV 版原始设计偏大，统一缩到约 78%，用户比例设置在此基础上再乘。 */
private const val TV_BASE_SCALE = 0.78f

private val TV_NAV = listOf(
    TvNavItem("首页", Icons.Filled.Home),
    TvNavItem("短剧", Icons.Filled.PlayArrow),
    TvNavItem("漫剧", Icons.Filled.PlayArrow),
    TvNavItem("原创", Icons.Filled.Star),
    TvNavItem("排行榜", Icons.Filled.Star),
    TvNavItem("专题", Icons.Filled.List),
    TvNavItem("搜索", Icons.Filled.Search),
    TvNavItem("我的", Icons.Filled.Person),
    TvNavItem("设置", Icons.Filled.Settings)
)

@Composable
fun AppRoot() {
    val context = LocalContext.current
    var scale by remember { mutableStateOf(Store.uiScale(context)) }
    val base = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(base.density * TV_BASE_SCALE * scale, base.fontScale)
    ) {
        TvRoot(
            scale = scale,
            onScaleChange = { value ->
                scale = value
                Store.setUiScale(context, value)
            }
        )
    }
}

@Composable
private fun TvRoot(scale: Float, onScaleChange: (Float) -> Unit) {
    val backStack = remember { mutableStateListOf<TvRoute>(TvRoute.Home) }
    var homeNav by remember { mutableIntStateOf(0) }

    fun push(route: TvRoute) {
        backStack.add(route)
    }

    fun pop() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    when (val current = backStack.last()) {
        TvRoute.Home -> TvHome(
            nav = homeNav,
            onNav = { homeNav = it },
            scale = scale,
            onScaleChange = onScaleChange,
            onVideo = { push(TvRoute.Detail(it.id, it.title)) },
            onTopic = { slug, title -> push(TvRoute.Topic(slug, title)) },
            onTag = { slug, title -> push(TvRoute.Tag(slug, title)) }
        )
        is TvRoute.Detail -> TvDetail(
            id = current.id,
            title = current.title,
            onBack = ::pop,
            onPlay = { video, ep -> push(TvRoute.Player(video, ep)) },
            onOpen = { push(TvRoute.Detail(it.id, it.title)) },
            onTag = { keyword -> push(TvRoute.SearchList(keyword)) }
        )
        is TvRoute.Player -> TvPlayer(
            video = current.video,
            initialEp = current.ep,
            onBack = ::pop
        )
        is TvRoute.Topic -> TvTopic(
            slug = current.slug,
            title = current.title,
            onBack = ::pop,
            onVideo = { push(TvRoute.Detail(it.id, it.title)) }
        )
        is TvRoute.Tag -> TvTopic(
            slug = current.slug,
            title = "# ${current.title}",
            onBack = ::pop,
            onVideo = { push(TvRoute.Detail(it.id, it.title)) },
            isTag = true
        )
        is TvRoute.SearchList -> TvTopic(
            slug = current.keyword,
            title = "# ${current.keyword}",
            onBack = ::pop,
            onVideo = { push(TvRoute.Detail(it.id, it.title)) },
            isSearch = true
        )
    }
}

internal fun Modifier.tvKey(onClick: () -> Unit): Modifier = this
    .onKeyEvent { event ->
        val activate = event.type == KeyEventType.KeyUp && (
            event.key == Key.DirectionCenter ||
                event.key == Key.Enter ||
                event.key == Key.NumPadEnter ||
                event.key == Key.Spacebar
            )
        if (activate) {
            onClick()
            true
        } else {
            false
        }
    }
    .pointerInput(Unit) { detectTapGestures { onClick() } }

@Composable
private fun TvHome(
    nav: Int,
    onNav: (Int) -> Unit,
    scale: Float,
    onScaleChange: (Float) -> Unit,
    onVideo: (Video) -> Unit,
    onTopic: (String, String) -> Unit,
    onTag: (String, String) -> Unit
) {
    var rankType by remember { mutableStateOf("hot") }
    var homeTrend by remember { mutableIntStateOf(0) }
    var catTrend by remember { mutableIntStateOf(0) }
    var originalTab by remember { mutableIntStateOf(0) }
    var featured by remember { mutableStateOf<List<Video>>(emptyList()) }
    var homeLatest by remember { mutableStateOf<List<Video>>(emptyList()) }
    var homeHot by remember { mutableStateOf<List<Video>>(emptyList()) }
    var homeOriginal by remember { mutableStateOf<List<Video>>(emptyList()) }
    var duanjuLatest by remember { mutableStateOf<List<Video>>(emptyList()) }
    var duanjuHot by remember { mutableStateOf<List<Video>>(emptyList()) }
    var duanjuRec by remember { mutableStateOf<List<Video>>(emptyList()) }
    var manjuLatest by remember { mutableStateOf<List<Video>>(emptyList()) }
    var manjuHot by remember { mutableStateOf<List<Video>>(emptyList()) }
    var manjuRec by remember { mutableStateOf<List<Video>>(emptyList()) }
    var originalAll by remember { mutableStateOf<List<Video>>(emptyList()) }
    var originalDuanju by remember { mutableStateOf<List<Video>>(emptyList()) }
    var originalManju by remember { mutableStateOf<List<Video>>(emptyList()) }
    var ranksByType by remember { mutableStateOf<Map<String, List<Video>>>(emptyMap()) }
    var topics by remember { mutableStateOf<List<Topic>>(emptyList()) }
    var tags by remember { mutableStateOf<List<Tag>>(emptyList()) }
    var history by remember { mutableStateOf<List<Store.History>>(emptyList()) }
    var favorites by remember { mutableStateOf<List<Store.Favorite>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var homeLoaded by remember { mutableStateOf(false) }
    var duanjuLoaded by remember { mutableStateOf(false) }
    var manjuLoaded by remember { mutableStateOf(false) }
    var originalLoaded by remember { mutableStateOf(false) }
    var topicsLoaded by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(nav, rankType) {
        error = null
        val needFetch = when (nav) {
            0 -> !homeLoaded
            1 -> !duanjuLoaded
            2 -> !manjuLoaded
            3 -> !originalLoaded
            4 -> ranksByType[rankType] == null
            5 -> !topicsLoaded
            7 -> true
            else -> false
        }
        if (!needFetch) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        runCatching {
            when (nav) {
                0 -> coroutineScope {
                    val f = async { runCatching { Api.featured(20) }.getOrDefault(emptyList()) }
                    val dl = async { runCatching { Api.category("ai-duanju", 1, 20, "latest").items }.getOrDefault(emptyList()) }
                    val dh = async { runCatching { Api.category("ai-duanju", 1, 20, "hot").items }.getOrDefault(emptyList()) }
                    val og = async { runCatching { Api.original(1, 20).items }.getOrDefault(emptyList()) }
                    val tp = async { runCatching { Api.topics() }.getOrDefault(emptyList()) }
                    val tg = async {
                        runCatching { Api.tagCategories().flatMap { it.tags }.take(24) }
                            .getOrDefault(emptyList())
                    }
                    featured = f.await()
                    homeLatest = dl.await()
                    homeHot = dh.await()
                    homeOriginal = og.await()
                    topics = tp.await()
                    tags = tg.await()
                    if (featured.isEmpty() && homeLatest.isEmpty() && homeOriginal.isEmpty()) {
                        error = "首页内容加载失败，请检查网络后重试"
                    } else {
                        homeLoaded = true
                    }
                }
                1 -> coroutineScope {
                    val l = async { runCatching { Api.channel("ai-duanju", "latest", 1).items }.getOrDefault(emptyList()) }
                    val h = async { runCatching { Api.channel("ai-duanju", "hot", 1).items }.getOrDefault(emptyList()) }
                    duanjuLatest = l.await()
                    duanjuHot = h.await()
                    duanjuRec = pickFeatured(duanjuLatest, duanjuHot)
                    duanjuLoaded = true
                }
                2 -> coroutineScope {
                    val l = async { runCatching { Api.channel("ai-manju", "latest", 1).items }.getOrDefault(emptyList()) }
                    val h = async { runCatching { Api.channel("ai-manju", "hot", 1).items }.getOrDefault(emptyList()) }
                    manjuLatest = l.await()
                    manjuHot = h.await()
                    manjuRec = pickFeatured(manjuLatest, manjuHot)
                    manjuLoaded = true
                }
                3 -> coroutineScope {
                    val all = async { runCatching { Api.originalChannel("all", 1).items }.getOrDefault(emptyList()) }
                    val duanju = async { runCatching { Api.originalChannel("duanju", 1).items }.getOrDefault(emptyList()) }
                    val manju = async { runCatching { Api.originalChannel("manju", 1).items }.getOrDefault(emptyList()) }
                    originalAll = all.await()
                    originalDuanju = duanju.await()
                    originalManju = manju.await()
                    originalLoaded = true
                }
                4 -> {
                    val list = Api.ranks(rankType, 1, 60).items
                    ranksByType = ranksByType + (rankType to list)
                }
                5 -> {
                    topics = Api.topics()
                    topicsLoaded = true
                }
                7 -> {
                    history = Store.history(context)
                    favorites = Store.favorites(context)
                }
                else -> Unit
            }
        }.onFailure { error = it.message }
        loading = false
    }

    Row(Modifier.fillMaxSize().background(Bg)) {
        TvRail(TV_NAV, nav, onNav)
        Column(
            Modifier.weight(1f).fillMaxHeight().padding(horizontal = 22.dp, vertical = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .width(4.dp)
                        .height(22.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Amber)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    TV_NAV[nav].label,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    color = TextPrimary
                )
                Spacer(Modifier.width(12.dp))
                Text("黄果原生 TV", color = Muted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Amber)
                    }
                    error != null -> Text("加载失败：$error", color = Danger, fontSize = 15.sp)
                    nav == 0 -> TvHomeFeed(
                        featured, homeLatest, homeHot, homeOriginal, tags, topics, homeTrend,
                        { homeTrend = it }, onVideo, onTopic, onTag
                    )
                    nav == 1 -> TvCategoryPage(duanjuLatest, duanjuHot, duanjuRec, catTrend, { catTrend = it }, onVideo)
                    nav == 2 -> TvCategoryPage(manjuLatest, manjuHot, manjuRec, catTrend, { catTrend = it }, onVideo)
                    nav == 3 -> Column(Modifier.fillMaxSize()) {
                        TvTabRow(listOf("全部原创", "原创短剧", "原创漫剧"), originalTab) { originalTab = it }
                        Spacer(Modifier.height(12.dp))
                        val list = when (originalTab) {
                            1 -> originalDuanju
                            2 -> originalManju
                            else -> originalAll
                        }
                        TvVideoGrid(list, onVideo, Modifier.weight(1f))
                    }
                    nav == 4 -> TvRankPage(
                        rankType,
                        ranksByType[rankType].orEmpty(),
                        { rankType = it },
                        onVideo
                    )
                    nav == 5 -> TvTopics(topics, onTopic)
                    nav == 6 -> TvSearchPage(tags, onVideo, onTag)
                    nav == 7 -> TvMine(history, favorites, onVideo)
                    else -> TvSettings(scale, onScaleChange)
                }
            }
        }
    }
}

private fun pickFeatured(vararg lists: List<Video>): List<Video> {
    val merged = lists.flatMap { it }.distinctBy { it.id }
    val high = merged.filter { it.score >= 8.5 }.sortedByDescending { it.score }.take(30)
    return if (high.size >= 8) high else merged
}

@Composable
private fun TvHomeFeed(
    featured: List<Video>,
    latest: List<Video>,
    hot: List<Video>,
    original: List<Video>,
    tags: List<Tag>,
    topics: List<Topic>,
    trend: Int,
    onTrend: (Int) -> Unit,
    onVideo: (Video) -> Unit,
    onTopic: (String, String) -> Unit,
    onTag: (String, String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(bottom = 18.dp)
    ) {
        item { TvSection("精选推荐", featured, onVideo) }
        item {
            Column {
                TvTabRow(listOf("最近上新", "热播短剧"), trend, onTrend)
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    rowItemsIndexed(if (trend == 0) latest else hot) { _, video ->
                        TvVideoCard(video, onVideo)
                    }
                }
            }
        }
        item { TvSection("黄果原创", original, onVideo) }
        if (tags.isNotEmpty()) item { TvTagRow(tags, onTag) }
        if (topics.isNotEmpty()) item { TvTopicRow(topics, onTopic) }
    }
}

@Composable
private fun TvTabRow(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        labels.forEachIndexed { index, label ->
            TvSmallButton(label, selected = index == selected) { onSelect(index) }
        }
    }
}

@Composable
private fun TvCategoryPage(
    latest: List<Video>,
    hot: List<Video>,
    rec: List<Video>,
    trend: Int,
    onTrend: (Int) -> Unit,
    onVideo: (Video) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        TvTabRow(listOf("最近更新", "当前热播", "精选推荐"), trend, onTrend)
        Spacer(Modifier.height(12.dp))
        val list = when (trend) {
            1 -> hot
            2 -> rec
            else -> latest
        }
        TvVideoGrid(list, onVideo, Modifier.weight(1f))
    }
}

@Composable
private fun TvRankPage(
    rankType: String,
    ranks: List<Video>,
    onType: (String) -> Unit,
    onVideo: (Video) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("热播榜" to "hot", "推荐榜" to "recommend", "潜力榜" to "potential")
                .forEach { (label, value) ->
                    TvSmallButton(label, selected = rankType == value) { onType(value) }
                }
        }
        Spacer(Modifier.height(12.dp))
        TvVideoGrid(ranks, onVideo, Modifier.weight(1f), showRankBadge = true)
    }
}

@Composable
private fun TvSearchPage(
    hotTags: List<Tag>,
    onVideo: (Video) -> Unit,
    onTag: (String, String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Video>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(submitted) {
        if (submitted.isBlank()) {
            results = emptyList()
            return@LaunchedEffect
        }
        loading = true
        error = null
        runCatching { Api.search(submitted, 1, 48).items }
            .onSuccess { results = it }
            .onFailure { error = it.message }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("输入关键词搜索剧集", color = Muted, fontSize = 14.sp) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitted = query.trim() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Amber,
                    unfocusedBorderColor = BorderSubtle,
                    focusedContainerColor = Panel,
                    unfocusedContainerColor = Panel,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f)
            )
            TvSmallButton("搜索", selected = true) { submitted = query.trim() }
            if (query.isNotEmpty()) {
                TvSmallButton("清空") { query = ""; submitted = "" }
            }
        }
        Spacer(Modifier.height(12.dp))
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Amber)
            }
            error != null -> Text("搜索失败：$error", color = Danger, fontSize = 14.sp)
            submitted.isNotBlank() -> TvVideoGrid(results, onVideo, Modifier.weight(1f))
            hotTags.isNotEmpty() -> {
                Text("热门标签快捷筛选", color = Muted, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    rowItemsIndexed(hotTags) { _, tag ->
                        TvSmallButton("# ${tag.name}") { onTag(tag.slug, tag.name) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvVideoGrid(
    videos: List<Video>,
    onVideo: (Video) -> Unit,
    modifier: Modifier = Modifier,
    showRankBadge: Boolean = false
) {
    if (videos.isEmpty()) {
        Text("暂无内容", color = Muted, fontSize = 14.sp)
        return
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns = (maxWidth.value / 196f).toInt().coerceIn(3, 6)
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp)
        ) {
            gridItemsIndexed(videos) { index, video ->
                TvGridCard(
                    video = video,
                    rank = if (showRankBadge) index + 1 else null,
                    onVideo = onVideo
                )
            }
        }
    }
}

@Composable
private fun TvGridCard(
    video: Video,
    rank: Int? = null,
    onVideo: (Video) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, label = "grid-card-scale")
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(focused) {
        if (focused) runCatching { bringIntoView.bringIntoView() }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .bringIntoViewRequester(bringIntoView)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .tvKey { onVideo(video) }
            .background(if (focused) PanelElevated else Panel, RoundedCornerShape(12.dp))
            .border(
                if (focused) 3.dp else 1.dp,
                if (focused) Amber else BorderSubtle,
                RoundedCornerShape(12.dp)
            )
            .padding(6.dp)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.72f).clip(RoundedCornerShape(9.dp))) {
            CoverImage(video.cover, Modifier.fillMaxSize())
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(42.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))
                        )
                    )
            )
            if (rank != null && rank <= 10) {
                val badgeBg = when (rank) {
                    1 -> Color(0xFFF5C518)
                    2 -> Color(0xFFD1D5DB)
                    3 -> Color(0xFFD97706)
                    else -> Color.Black.copy(alpha = 0.72f)
                }
                Text(
                    "$rank",
                    color = if (rank <= 3) Color.Black else Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(badgeBg)
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
            if (video.score > 0) {
                Text(
                    "%.1f".format(video.score),
                    color = Amber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
            if (video.episodeCount > 0) {
                Text(
                    if (video.finished) "全${video.episodeCount}集" else "${video.episodeCount}集",
                    color = Color.White,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 6.dp, vertical = 5.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            video.title,
            color = if (focused) Amber else TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (video.remarks.isNotBlank()) {
            Text(video.remarks, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TvRail(items: List<TvNavItem>, selected: Int, onSelect: (Int) -> Unit) {
    val first = remember { FocusRequester() }
    Column(
        Modifier
            .width(172.dp)
            .fillMaxHeight()
            .background(Brush.verticalGradient(listOf(Panel, Color(0xFF0A0B0F))))
            .border(0.5.dp, BorderSubtle)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Amber)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text("HG", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.width(8.dp))
            Column {
                Text("黄果解析", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Black)
                Text("TV 原生版", color = Muted, fontSize = 10.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        items.forEachIndexed { index, item ->
            TvRailItem(item, index == selected, if (index == selected) first else null) { onSelect(index) }
        }
    }
    LaunchedEffect(Unit) {
        delay(220)
        runCatching { first.requestFocus() }
    }
}

@Composable
private fun TvRailItem(
    item: TvNavItem,
    selected: Boolean,
    focusRequester: FocusRequester?,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.04f else 1f, label = "rail-scale")
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(focused) {
        if (focused) runCatching { bringIntoView.bringIntoView() }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .bringIntoViewRequester(bringIntoView)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .tvKey(onClick)
            .background(
                when {
                    focused -> PanelElevated
                    selected -> AmberSoft
                    else -> Color.Transparent
                },
                RoundedCornerShape(10.dp)
            )
            .border(
                if (focused) 2.dp else if (selected) 1.dp else 0.dp,
                if (focused) Amber else Amber.copy(alpha = 0.4f),
                RoundedCornerShape(10.dp)
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            item.icon,
            contentDescription = null,
            tint = if (selected || focused) Amber else TextPrimary,
            modifier = Modifier.size(19.dp)
        )
        Spacer(Modifier.width(9.dp))
        Text(
            item.label,
            color = if (selected || focused) Amber else TextPrimary,
            fontSize = 15.sp,
            fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
private fun TvSection(title: String, videos: List<Video>, onVideo: (Video) -> Unit) {
    if (videos.isEmpty()) return
    Column {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            rowItemsIndexed(videos) { _, video ->
                TvVideoCard(video, onVideo)
            }
        }
    }
}

@Composable
private fun TvVideoCard(video: Video, onVideo: (Video) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, label = "card-scale")
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(focused) {
        if (focused) runCatching { bringIntoView.bringIntoView() }
    }
    Column(
        Modifier
            .width(156.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .bringIntoViewRequester(bringIntoView)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .tvKey { onVideo(video) }
            .background(if (focused) PanelElevated else Panel, RoundedCornerShape(12.dp))
            .border(if (focused) 3.dp else 1.dp, if (focused) Amber else BorderSubtle, RoundedCornerShape(12.dp))
            .padding(6.dp)
    ) {
        Box(Modifier.fillMaxWidth().height(204.dp).clip(RoundedCornerShape(9.dp))) {
            CoverImage(video.cover, Modifier.fillMaxSize())
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(42.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.74f))
                        )
                    )
            )
            if (video.score > 0) {
                Text(
                    "%.1f".format(video.score),
                    color = Amber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
            if (video.episodeCount > 0) {
                Text(
                    if (video.finished) "全${video.episodeCount}集" else "${video.episodeCount}集",
                    color = Color.White,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 6.dp, vertical = 5.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            video.title,
            color = if (focused) Amber else TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (video.remarks.isNotBlank()) {
            Text(video.remarks, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TvTagRow(tags: List<Tag>, onTag: (String, String) -> Unit) {
    Column {
        Text("热门标签", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            rowItemsIndexed(tags) { _, tag ->
                TvSmallButton("# ${tag.name}") { onTag(tag.slug, tag.name) }
            }
        }
    }
}

@Composable
private fun TvTopicRow(topics: List<Topic>, onTopic: (String, String) -> Unit) {
    Column {
        Text("专题推荐", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            rowItemsIndexed(topics) { _, topic ->
                var focused by remember { mutableStateOf(false) }
                Column(
                    Modifier
                        .width(206.dp)
                        .onFocusChanged { focused = it.isFocused }
                        .focusable()
                        .tvKey { onTopic(topic.slug, topic.title) }
                        .background(if (focused) PanelElevated else Panel, RoundedCornerShape(12.dp))
                        .border(if (focused) 3.dp else 1.dp, if (focused) Amber else BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(7.dp)
                ) {
                    CoverImage(
                        topic.cover,
                        Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(8.dp))
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(topic.title, color = if (focused) Amber else TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${topic.count} 部", color = Muted, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun TvTopics(topics: List<Topic>, onTopic: (String, String) -> Unit) {
    if (topics.isEmpty()) {
        Text("暂无专题", color = Muted)
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(topics.size) { index ->
            val topic = topics[index]
            var focused by remember { mutableStateOf(false) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .focusable()
                    .tvKey { onTopic(topic.slug, topic.title) }
                    .background(if (focused) PanelElevated else Panel, RoundedCornerShape(12.dp))
                    .border(if (focused) 3.dp else 1.dp, if (focused) Amber else BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CoverImage(
                    topic.cover,
                    Modifier.width(180.dp).height(100.dp).clip(RoundedCornerShape(8.dp))
                )
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(topic.title, color = if (focused) Amber else TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("${topic.count} 部作品", color = Muted, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun TvMine(
    history: List<Store.History>,
    favorites: List<Store.Favorite>,
    onVideo: (Video) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Text("继续观看", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            if (history.isEmpty()) {
                Text("还没有观看记录", color = Muted, fontSize = 14.sp)
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    rowItemsIndexed(history) { _, item ->
                        var focused by remember { mutableStateOf(false) }
                        Column(
                            Modifier
                                .width(164.dp)
                                .onFocusChanged { focused = it.isFocused }
                                .focusable()
                                .tvKey {
                                    onVideo(
                                        Video(
                                            id = item.id,
                                            title = item.title,
                                            cover = item.cover,
                                            remarks = "第${item.ep}集"
                                        )
                                    )
                                }
                                .background(if (focused) PanelElevated else Panel, RoundedCornerShape(12.dp))
                                .border(if (focused) 3.dp else 1.dp, if (focused) Amber else BorderSubtle, RoundedCornerShape(12.dp))
                                .padding(6.dp)
                        ) {
                            CoverImage(
                                item.cover,
                                Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(item.title, color = TextPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (item.positionMs > 5_000L) "第${item.ep}集 · ${formatTime(item.positionMs)}" else "第${item.ep}集",
                                color = Amber,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
        item {
            Text("我的收藏", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            if (favorites.isEmpty()) {
                Text("还没有收藏", color = Muted, fontSize = 14.sp)
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    rowItemsIndexed(favorites) { _, item ->
                        var focused by remember { mutableStateOf(false) }
                        Column(
                            Modifier
                                .width(164.dp)
                                .onFocusChanged { focused = it.isFocused }
                                .focusable()
                                .tvKey {
                                    onVideo(
                                        Video(
                                            id = item.id,
                                            title = item.title,
                                            cover = item.cover,
                                            remarks = ""
                                        )
                                    )
                                }
                                .background(if (focused) PanelElevated else Panel, RoundedCornerShape(12.dp))
                                .border(if (focused) 3.dp else 1.dp, if (focused) Amber else BorderSubtle, RoundedCornerShape(12.dp))
                                .padding(6.dp)
                        ) {
                            CoverImage(
                                item.cover,
                                Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(item.title, color = TextPrimary, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvSettings(scale: Float, onScaleChange: (Float) -> Unit) {
    val options = listOf(
        0.6f, 0.7f, 0.8f, 0.9f, 1f,
        1.1f, 1.2f, 1.3f, 1.4f, 1.5f
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        UpdatePanel()
        Spacer(Modifier.height(18.dp))
        Text("界面比例", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("调整整个 TV 界面的字号和控件大小，设置保存在本机。默认 120%。", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(16.dp))
        options.chunked(5).forEach { rowOptions ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rowOptions.forEach { option ->
                    TvSmallButton(
                        "${(option * 100).toInt()}%",
                        selected = kotlin.math.abs(scale - option) < 0.01f
                    ) { onScaleChange(option) }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text("当前比例：${(scale * 100).toInt()}%", color = Amber, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TvDetail(
    id: String,
    title: String,
    onBack: () -> Unit,
    onPlay: (Video, Int) -> Unit,
    onOpen: (Video) -> Unit,
    onTag: (String) -> Unit
) {
    val context = LocalContext.current
    var video by remember { mutableStateOf<Video?>(null) }
    var related by remember { mutableStateOf<List<Video>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var favorite by remember { mutableStateOf(false) }
    var savedHistory by remember { mutableStateOf<Store.History?>(null) }
    var selectedChunk by remember { mutableIntStateOf(0) }
    val playFocus = remember { FocusRequester() }
    BackHandler(onBack = onBack)

    LaunchedEffect(id) {
        loading = true
        error = null
        savedHistory = Store.historyFor(context, id)
        favorite = Store.isFavorite(context, id)
        runCatching { Api.detail(id) }
            .onSuccess { video = it }
            .onFailure { error = it.message }
        runCatching { Api.related(id) }
            .onSuccess { list -> related = list.filter { it.id != id }.take(12) }
        loading = false
    }
    LaunchedEffect(video) {
        if (video != null) {
            delay(180)
            runCatching { playFocus.requestFocus() }
        }
    }

    if (loading) {
        Box(Modifier.fillMaxSize().background(Bg), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Amber)
        }
        return
    }
    val v = video
    if (v == null) {
        Column(Modifier.fillMaxSize().background(Bg).padding(28.dp)) {
            TextButton(onClick = onBack) { Text("← 返回", color = Color.White) }
            Text("详情读取失败：${error ?: "未知错误"}", color = Danger)
        }
        return
    }

    val episodes = remember(v.episodes, v.episodeCount) {
        if (v.episodes.isNotEmpty()) v.episodes.sortedBy { it.num }
        else (1..v.episodeCount.coerceAtLeast(1)).map { Episode(it) }
    }
    val chunks = remember(episodes) { episodes.chunked(20) }
    val safeChunk = selectedChunk.coerceIn(0, (chunks.size - 1).coerceAtLeast(0))
    val visibleEpisodes = chunks.getOrElse(safeChunk) { episodes }
    val resumeEp = savedHistory?.ep
    val primaryEp = resumeEp ?: episodes.firstOrNull()?.num ?: 1

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Bg),
        contentPadding = PaddingValues(26.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.horizontalGradient(listOf(Panel, PanelElevated.copy(alpha = 0.5f))))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
                    .padding(20.dp)
            ) {
                CoverImage(
                    v.cover,
                    Modifier.width(220.dp).height(306.dp).clip(RoundedCornerShape(14.dp))
                )
                Spacer(Modifier.width(24.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvSmallButton("← 返回") { onBack() }
                        if (v.score > 0) {
                            Text(
                                "★ %.1f".format(v.score),
                                color = Color.Black,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Amber)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(v.title, color = TextPrimary, fontSize = 32.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        listOfNotNull(
                            v.remarks.takeIf { it.isNotBlank() },
                            v.year.takeIf { it.isNotBlank() },
                            v.author.takeIf { it.isNotBlank() }?.let { "作者 $it" },
                            "${episodes.size} 集",
                            if (v.finished) "已完结" else "连载中"
                        ).joinToString(" · "),
                        color = Muted,
                        fontSize = 14.sp
                    )
                    if (v.hot > 0 || v.playCount > 0) {
                        Text(
                            "热度 ${formatCount(v.hot)} · 播放 ${formatCount(v.playCount)} · 收藏 ${formatCount(v.collectCount)}",
                            color = Muted,
                            fontSize = 13.sp
                        )
                    }
                    if (v.tags.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowItemsIndexed(v.tags.take(8)) { _, tag ->
                                TvSmallButton("#$tag") { onTag(tag) }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (v.desc.isNotBlank()) {
                        Text(
                            v.desc,
                            color = Color(0xFFC9CFD9),
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val playLabel = if (resumeEp != null) {
                            val pos = savedHistory?.positionMs ?: 0L
                            if (pos > 5_000L) "继续第${resumeEp}集 (${formatTime(pos)})" else "继续播放 第${resumeEp}集"
                        } else {
                            "播放第 $primaryEp 集"
                        }
                        TvAction(
                            playLabel,
                            primary = true,
                            focusRequester = playFocus
                        ) { onPlay(v, primaryEp) }
                        TvAction(if (favorite) "已收藏" else "收藏") {
                            favorite = Store.toggleFavorite(context, v)
                        }
                    }
                }
            }
        }
        item {
            Column {
                Text("选集 · 共 ${episodes.size} 集", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                if (chunks.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItemsIndexed(chunks) { idx, list ->
                            val first = list.first().num
                            val last = list.last().num
                            TvSmallButton("$first-$last", selected = idx == safeChunk) {
                                selectedChunk = idx
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    rowItemsIndexed(visibleEpisodes) { _, episode ->
                        TvSmallButton("${episode.num}", selected = episode.num == resumeEp) {
                            onPlay(v, episode.num)
                        }
                    }
                }
            }
        }
        if (related.isNotEmpty()) {
            item { TvSection("猜你喜欢", related, onOpen) }
        }
    }
}

@Composable
private fun TvTopic(
    slug: String,
    title: String,
    onBack: () -> Unit,
    onVideo: (Video) -> Unit,
    isTag: Boolean = false,
    isSearch: Boolean = false
) {
    var videos by remember { mutableStateOf<List<Video>>(emptyList()) }
    var page by remember { mutableIntStateOf(1) }
    var pages by remember { mutableIntStateOf(1) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    BackHandler(onBack = onBack)

    LaunchedEffect(page) {
        loading = true
        error = null
        runCatching {
            val result = when {
                isSearch -> Api.search(slug, page)
                isTag -> Api.tagVideos(slug, page)
                else -> Api.topicVideos(slug, page)
            }
            videos = if (page == 1) result.items else videos + result.items
            pages = result.pages
        }.onFailure { error = it.message }
        loading = false
    }

    Column(Modifier.fillMaxSize().background(Bg).padding(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvSmallButton("← 返回") { onBack() }
            Text(title, color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading && videos.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Amber)
                }
                videos.isEmpty() -> Text("暂无内容", color = Muted, fontSize = 14.sp)
                else -> TvVideoGrid(videos, onVideo)
            }
        }
        if (page < pages) {
            Spacer(Modifier.height(8.dp))
            TvSmallButton("加载更多") { page += 1 }
        }
        error?.let { Text(it, color = Danger) }
    }
}

@Composable
internal fun TvAction(
    text: String,
    primary: Boolean = false,
    focusRequester: FocusRequester? = null,
    onFocus: ((Boolean) -> Unit)? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, label = "action-scale")
    Text(
        text = text,
        color = if (primary) Color.Black else TextPrimary,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                focused = it.isFocused
                onFocus?.invoke(it.isFocused)
            }
            .focusable()
            .tvKey(onClick)
            .background(if (primary) Amber else PanelElevated, RoundedCornerShape(10.dp))
            .border(
                if (focused) 3.dp else 1.dp,
                if (focused) Color.White else BorderSubtle,
                RoundedCornerShape(10.dp)
            )
            .padding(horizontal = 22.dp, vertical = 11.dp)
    )
}

@Composable
internal fun TvSmallButton(
    text: String,
    selected: Boolean = false,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, label = "small-scale")
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(focused) {
        if (focused) runCatching { bringIntoView.bringIntoView() }
    }
    Text(
        text = text,
        color = when {
            !enabled -> Muted.copy(alpha = 0.4f)
            focused -> Color.Black
            selected -> Amber
            else -> TextPrimary
        },
        fontSize = 14.sp,
        fontWeight = if (focused || selected) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .bringIntoViewRequester(bringIntoView)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .focusable(enabled = enabled)
            .tvKey { if (enabled) onClick() }
            .background(
                when {
                    focused -> Amber
                    selected -> AmberSoft
                    else -> PanelElevated
                },
                RoundedCornerShape(9.dp)
            )
            .border(
                if (focused) 2.5.dp else 1.dp,
                when {
                    focused -> Color.White
                    selected -> Amber
                    else -> BorderSubtle
                },
                RoundedCornerShape(9.dp)
            )
            .padding(horizontal = 14.dp, vertical = 8.dp)
    )
}
