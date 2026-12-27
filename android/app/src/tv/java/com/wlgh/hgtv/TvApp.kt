@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.wlgh.hgtv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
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
import androidx.compose.material.icons.automirrored.filled.List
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wlgh.hgtv.data.Site
import com.wlgh.hgtv.data.Api
import com.wlgh.hgtv.data.CoverLoader
import com.wlgh.hgtv.data.VideoPage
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private sealed interface TvRoute {
    data class Book(val reading: Reading) : TvRoute
    data object Home : TvRoute
    data class Detail(val id: String, val title: String) : TvRoute
    data class Player(val video: Video, val ep: Int) : TvRoute
    class Listing(val title: String, val list: TvListState) : TvRoute
}

// 列表跟随导航栈保存，进详情再返回时复用数据、滚动位置和原卡片焦点。
private class TvListState(request: suspend (Int) -> VideoPage) {
    val pager = TvVideoPager(request)
    val grid by lazy { LazyGridState() }
    var returnTo: String? = null
}

private class TvChannel(api: Api, route: String) {
    private val firstPageLock = Mutex()
    private var first: Pair<VideoPage, VideoPage>? = null

    val tabs = api.site.sorts.mapIndexed { tab, (_, sort) ->
        TvListState { page ->
            if (api.site != Site.HG) api.channel(route, sort, page)
            else if (page == 1) {
                val pages = firstPageLock.withLock {
                    first ?: api.channelFirstPages(route).also { first = it }
                }
                when (tab) {
                    0 -> pages.first
                    1 -> pages.second
                    else -> VideoPage(pickFeatured(pages.first.items, pages.second.items), 1, 1)
                }
            } else {
                api.channel(route, if (tab == 0) "latest" else "hot", page)
            }
        }
    }
}

private class TvBrowseState(api: Api) {
    val channels = api.site.channels.associate { it.path to TvChannel(api, it.path) }
    val books = api.site.books.associateWith { book -> TvListState { api.books(book.path, it) } }
    val updates = TvListState { api.channel("updates", "new", it) }
    var sourceHome by mutableStateOf<com.wlgh.hgtv.data.SiteHome?>(null)
    var day by mutableIntStateOf(0)
    val originals = listOf("all", "duanju", "manju").map { kind ->
        TvListState { page -> api.originalChannel(kind, page) }
    }
    val ranks = listOf("hot", "recommend", "potential").associateWith { type ->
        TvListState { page -> api.ranks(type, page, 60) }
    }
    var rankType by mutableStateOf("hot")
    var catTrend by mutableIntStateOf(0)
    var originalTab by mutableIntStateOf(0)
    var homeTrend by mutableIntStateOf(0)
    var query by mutableStateOf("")
    var search by mutableStateOf<TvListState?>(null)
    var home by mutableStateOf<TvHomeData?>(null)
    var topics by mutableStateOf<List<Topic>?>(null)
}

private data class TvHomeData(
    val featured: List<Video>,
    val latest: List<Video>,
    val hot: List<Video>,
    val original: List<Video>,
    val tags: List<Tag>
)

private suspend fun <T> optionalList(request: suspend () -> List<T>): List<T> = try {
    request()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    emptyList()
}

private suspend fun loadHome(api: Api, knownTopics: List<Topic>?) = withContext(Dispatchers.IO) {
    val featured = async { optionalList { api.featured(20) } }
    val latest = async { optionalList { api.category("ai-duanju", 1, 20, "latest").items } }
    val hot = async { optionalList { api.category("ai-duanju", 1, 20, "hot").items } }
    val original = async { optionalList { api.original(1, 20).items } }
    val topics = async { knownTopics ?: optionalList { api.topics() } }
    val tags = async { optionalList { api.tagCategories().flatMap { it.tags }.take(24) } }
    val feed = TvHomeData(featured.await(), latest.await(), hot.await(), original.await(), tags.await())
    val sections = topics.await()
    check(feed.featured.isNotEmpty() || feed.latest.isNotEmpty() || feed.hot.isNotEmpty() ||
        feed.original.isNotEmpty() || feed.tags.isNotEmpty() || sections.isNotEmpty()) {
        "首页内容加载失败，请检查网络后重试"
    }
    feed to sections
}

private data class TvNavItem(val label: String, val icon: ImageVector, val route: String)

/** 大屏基础缩放：TV 版原始设计偏大，统一缩到约 78%，用户比例设置在此基础上再乘。 */
private const val TV_BASE_SCALE = 0.78f

private fun tvNavigation(site: Site) = buildList {
    add(TvNavItem("首页", Icons.Filled.Home, "home"))
    site.channels.forEach { add(TvNavItem(it.title, Icons.Filled.PlayArrow, it.path)) }
    if (site == Site.HG) add(TvNavItem("原创", Icons.Filled.Star, "original"))
    if (site == Site.PEACH) add(TvNavItem("最近更新", Icons.Filled.PlayArrow, "updates"))
    site.books.forEach { add(TvNavItem(it.title, Icons.AutoMirrored.Filled.List, it.path)) }
    add(TvNavItem("排行榜", Icons.Filled.Star, "rank"))
    if (site != Site.NINE) add(TvNavItem("专题", Icons.AutoMirrored.Filled.List, "topics"))
    if (site != Site.HG) add(TvNavItem("标签", Icons.AutoMirrored.Filled.List, "tags"))
    add(TvNavItem("搜索", Icons.Filled.Search, "search"))
    add(TvNavItem("我的", Icons.Filled.Person, "mine"))
    add(TvNavItem("设置", Icons.Filled.Settings, "settings"))
}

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
    val api = LocalApi.current
    val backStack = remember { mutableStateListOf<TvRoute>(TvRoute.Home) }
    val browse = remember { TvBrowseState(api) }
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
        is TvRoute.Book -> Reader(current.reading, ::pop)
        TvRoute.Home -> TvHome(
            onBook = { push(TvRoute.Book(it)) },
            nav = homeNav,
            browse = browse,
            onNav = { homeNav = it },
            scale = scale,
            onScaleChange = onScaleChange,
            onVideo = { push(TvRoute.Detail(it.id, it.title)) },
            onTopic = { slug, title ->
                push(TvRoute.Listing(title, TvListState { api.topicVideos(slug, it) }))
            },
            onTag = { slug, title ->
                push(TvRoute.Listing("# $title", TvListState { api.tagVideos(slug, it) }))
            }
        )
        is TvRoute.Detail -> TvDetail(
            id = current.id,
            title = current.title,
            onBack = ::pop,
            onPlay = { video, ep -> push(TvRoute.Player(video, ep)) },
            onOpen = { push(TvRoute.Detail(it.id, it.title)) },
            onTag = { keyword ->
                push(TvRoute.Listing("# $keyword", TvListState { api.search(keyword, it) }))
            }
        )
        is TvRoute.Player -> TvPlayer(
            video = current.video,
            initialEp = current.ep,
            onBack = ::pop
        )
        is TvRoute.Listing -> TvTopic(
            title = current.title,
            list = current.list,
            onBack = ::pop,
            onVideo = { push(TvRoute.Detail(it.id, it.title)) }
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
    .pointerInput(onClick) { detectTapGestures { onClick() } }

@Composable
private fun TvHome(
    onBook: (Reading) -> Unit,
    nav: Int,
    browse: TvBrowseState,
    onNav: (Int) -> Unit,
    scale: Float,
    onScaleChange: (Float) -> Unit,
    onVideo: (Video) -> Unit,
    onTopic: (String, String) -> Unit,
    onTag: (String, String) -> Unit
) {
    val api = LocalApi.current
    val menu = remember { tvNavigation(api.site) }
    val route = menu[nav].route
    val book = api.site.books.firstOrNull { it.path == route }
    var history by remember { mutableStateOf<List<Store.History>>(emptyList()) }
    var favorites by remember { mutableStateOf<List<Store.Favorite>>(emptyList()) }
    var loading by remember(nav) {
        mutableStateOf((route == "home" && browse.home == null && browse.sourceHome == null) ||
            (route == "topics" && browse.topics == null) || route == "mine")
    }
    var error by remember(nav) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(nav, retry) {
        if (!loading && error == null) return@LaunchedEffect
        loading = true
        error = null
        try {
            when (route) {
                "home" -> if (api.site != Site.HG) {
                    val home = api.home()
                    browse.sourceHome = home
                    browse.day = home.today
                } else {
                    val (feed, topics) = loadHome(api, browse.topics)
                    browse.home = feed
                    if (topics.isNotEmpty()) browse.topics = topics
                }
                "topics" -> browse.topics = withContext(Dispatchers.IO) { api.topics() }
                "mine" -> {
                    val lists = withContext(Dispatchers.IO) { api.store.history(context) to api.store.favorites(context) }
                    history = lists.first
                    favorites = lists.second
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "加载失败"
        } finally {
            loading = false
        }
    }

    Row(Modifier.fillMaxSize().background(Bg)) {
        TvRail(menu, nav, onNav)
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
                    menu[nav].label,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    color = TextPrimary
                )
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Amber)
                    }
                    error != null -> Column(
                        Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(error.orEmpty(), color = Danger, fontSize = 15.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        TvSmallButton("重新加载") { retry++ }
                    }
                    route == "home" && api.site != Site.HG -> browse.sourceHome?.let { home ->
                        val rowSpec = LocalBringIntoViewSpec.current
                        CompositionLocalProvider(LocalBringIntoViewSpec provides HomeVerticalScrollSpec) {
                            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                fun LazyListScope.shelf(title: String, videos: List<Video>) = item {
                                    CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
                                        TvSection(title, videos, onVideo)
                                    }
                                }
                                if (home.picks.isNotEmpty()) shelf(if (api.site == Site.NINE) "官方推荐" else "精选推荐", home.picks)
                                if (home.days.isNotEmpty()) item {
                                    Column {
                                        Text("追剧日历", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            contentPadding = PaddingValues(6.dp)) {
                                            rowItemsIndexed(home.days) { i, day ->
                                                TvSmallButton(day.title, selected = browse.day == i) { browse.day = i }
                                            }
                                        }
                                        CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
                                            key(browse.day) { TvPosterRow(home.days[browse.day].videos, onVideo) }
                                        }
                                    }
                                }
                                home.shelves.forEach { shelf(it.title, it.videos) }
                                if (api.site == Site.PEACH) item {
                                    SiteContent({ api.topics() }) { TvTopicRow(it, onTopic) }
                                }
                            }
                        }
                    }
                    route == "home" -> browse.home?.let { home ->
                        TvHomeFeed(
                            home.featured, home.latest, home.hot, home.original, home.tags,
                            browse.topics.orEmpty(), browse.homeTrend,
                            { browse.homeTrend = it }, onVideo, onTopic, onTag
                        )
                    }
                    route in browse.channels -> {
                        val channel = browse.channels.getValue(route)
                        TvCategoryPage(channel, browse.catTrend, { browse.catTrend = it }, onVideo)
                    }
                    book != null -> TvVideoGrid(browse.books.getValue(book), { onBook(book.openBook(it)) })
                    route == "updates" -> TvVideoGrid(browse.updates, onVideo)
                    route == "tags" -> SiteTags(onTag)
                    route == "original" -> Column(Modifier.fillMaxSize()) {
                        TvTabRow(listOf("全部原创", "原创短剧", "原创漫剧"), browse.originalTab) {
                            browse.originalTab = it
                        }
                        Spacer(Modifier.height(12.dp))
                        TvVideoGrid(browse.originals[browse.originalTab], onVideo, Modifier.weight(1f))
                    }
                    route == "rank" -> TvRankPage(
                        browse.rankType,
                        browse.ranks.getValue(browse.rankType),
                        { browse.rankType = it },
                        onVideo
                    )
                    route == "topics" -> TvTopics(browse.topics.orEmpty(), onTopic)
                    route == "search" -> TvSearchPage(browse, onVideo, onTag)
                    route == "mine" -> TvMine(history, favorites, onVideo)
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

// 默认实现只将越界的内容滚入视口，避免 TV 在同一行换焦点时重复纵向对齐。
internal object HomeVerticalScrollSpec : BringIntoViewSpec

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
    val rowScrollSpec = LocalBringIntoViewSpec.current
    fun LazyListScope.section(content: @Composable () -> Unit) = item {
        // 横向列表仍使用电视原有的焦点对齐方式。
        CompositionLocalProvider(LocalBringIntoViewSpec provides rowScrollSpec, content = content)
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides HomeVerticalScrollSpec) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = 18.dp)
        ) {
            if (featured.isNotEmpty()) section { TvSection("精选推荐", featured, onVideo) }
            if (latest.isNotEmpty() || hot.isNotEmpty()) section {
                Column {
                    val showHot = latest.isEmpty() || (trend == 1 && hot.isNotEmpty())
                    if (latest.isNotEmpty() && hot.isNotEmpty()) {
                        TvTabRow(listOf("最近上新", "热播短剧"), trend, onTrend)
                    } else {
                        Text(if (showHot) "热播短剧" else "最近上新", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    TvPosterRow(if (showHot) hot else latest, onVideo)
                }
            }
            if (original.isNotEmpty()) section { TvSection("黄果原创", original, onVideo) }
            if (tags.isNotEmpty()) section { TvTagRow(tags, onTag) }
            if (topics.isNotEmpty()) section { TvTopicRow(topics, onTopic) }
        }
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
    channel: TvChannel,
    trend: Int,
    onTrend: (Int) -> Unit,
    onVideo: (Video) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        TvTabRow(LocalApi.current.site.sorts.map { it.first }, trend, onTrend)
        Spacer(Modifier.height(12.dp))
        TvVideoGrid(channel.tabs[trend], onVideo, Modifier.weight(1f))
    }
}

@Composable
private fun TvRankPage(
    rankType: String,
    ranks: TvListState,
    onType: (String) -> Unit,
    onVideo: (Video) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LocalApi.current.site.ranks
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
    browse: TvBrowseState,
    onVideo: (Video) -> Unit,
    onTag: (String, String) -> Unit
) {
    val api = LocalApi.current
    val query = browse.query
    val hotTags = browse.home?.tags.orEmpty()
    val results = browse.search

    fun search() {
        val keyword = query.trim()
        browse.search = if (keyword.isBlank()) null else TvListState { page -> api.search(keyword, page, 48) }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { browse.query = it },
                singleLine = true,
                placeholder = { Text("输入关键词搜索剧集", color = Muted, fontSize = 14.sp) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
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
            TvSmallButton("搜索", selected = true) { search() }
            if (query.isNotEmpty()) {
                TvSmallButton("清空") { browse.query = ""; browse.search = null }
            }
        }
        Spacer(Modifier.height(12.dp))
        when {
            results != null -> TvVideoGrid(results, onVideo, Modifier.weight(1f))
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
    list: TvListState,
    onVideo: (Video) -> Unit,
    modifier: Modifier = Modifier,
    showRankBadge: Boolean = false
) = key(list) {
    val page by list.pager.state.collectAsState()
    val videos = page.videos
    val grid = list.grid
    val scope = rememberCoroutineScope()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns = (maxWidth.value / 166f).toInt().coerceIn(2, 10)
        LaunchedEffect(columns, videos.size) {
            // 快速切走再返回时，先等上一轮取消完成，避免漏掉首屏请求。
            snapshotFlow {
                val last = grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                !page.loading && page.nextPage != null && page.error == null &&
                    nearGridEnd(last, videos.size, columns)
            }.first { it }
            list.pager.loadNext()
        }
        if (videos.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when {
                    page.error != null -> TvSmallButton("加载失败，重新加载") {
                        scope.launch { list.pager.loadNext() }
                    }
                    page.nextPage != null -> CircularProgressIndicator(color = Amber)
                    else -> Text("暂无内容", color = Muted, fontSize = 14.sp)
                }
            }
            return@BoxWithConstraints
        }

        PrefetchCovers(videos, columns) { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = grid,
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            contentPadding = PaddingValues(horizontal = 7.dp, vertical = 12.dp)
        ) {
            gridItemsIndexed(videos, key = { _, video -> video.id }) { index, video ->
                val restore = list.returnTo == video.id
                val focus = if (restore) remember { FocusRequester() } else null
                TvVideoCard(
                    video = video,
                    modifier = if (focus != null) Modifier.fillMaxWidth().focusRequester(focus)
                        else Modifier.fillMaxWidth(),
                    rank = if (showRankBadge) index + 1 else null,
                    onVideo = {
                        list.returnTo = it.id
                        onVideo(it)
                    }
                )
                if (focus != null) LaunchedEffect(focus) {
                    focus.requestFocus()
                    list.returnTo = null
                }
            }
            if (page.loading || page.error != null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                        if (page.error != null) {
                            TvSmallButton("下一页加载失败，重试") { scope.launch { list.pager.loadNext() } }
                        } else {
                            Text("正在加载下一页…", color = Muted, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrefetchCovers(videos: List<Video>, ahead: Int, lastVisible: () -> Int?) {
    val api = LocalApi.current
    // 快速连按只预读停下来的下一行，滚动时只观察索引，不让网格逐帧重组。
    LaunchedEffect(videos, ahead, lastVisible) {
        snapshotFlow(lastVisible).collectLatest { last ->
            if (last == null || last >= videos.lastIndex) return@collectLatest
            delay(80)
            coroutineScope {
                for (index in (last + 1)..minOf(last + ahead, videos.lastIndex)) {
                    launch { CoverLoader.load(api.site, videos[index].cover) }
                }
            }
        }
    }
}

private val Video.posterCaption: String
    get() = if (episodeCount == 0) remarks else ""

internal fun List<Video>.needsPosterCaptionLine() = any { it.posterCaption.isNotBlank() }

@Composable
private fun TvVideoCard(
    video: Video,
    modifier: Modifier,
    rank: Int? = null,
    reserveCaption: Boolean = false,
    focusPadding: Dp = 0.dp,
    onVideo: (Video) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, tween(100), label = "card-scale")
    // 焦点使用固定的布局边界，只有内部画面参与缩放。
    Column(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .tvKey { onVideo(video) }
            .focusable()
            .padding(vertical = focusPadding)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .background(if (focused) PanelElevated else Panel, RoundedCornerShape(12.dp))
            .border(
                if (focused) 3.dp else 1.dp,
                if (focused) Amber else BorderSubtle,
                RoundedCornerShape(12.dp)
            )
            .padding(6.dp)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(9.dp))) {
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
            if (rank != null) {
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
                    remember(video.score) { "%.1f".format(video.score) },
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
                    if (video.finished) "全${video.episodeCount}集" else "更新至${video.episodeCount}集",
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
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 19.sp,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        val caption = if (rank != null) video.remarks.removePrefix("#$rank · ") else video.posterCaption
        if (reserveCaption || caption.isNotBlank()) {
            Text(caption, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TvRail(items: List<TvNavItem>, selected: Int, onSelect: (Int) -> Unit) {
    val api = LocalApi.current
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
                Text(api.site.code, color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.width(8.dp))
            Column {
                Text(api.site.title, color = TextPrimary, fontSize = if (api.site == Site.NINE) 14.sp else 17.sp, fontWeight = FontWeight.Black)
                Text("TV 原生版", color = Muted, fontSize = 10.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        items.forEachIndexed { index, item ->
            TvRailItem(item, index == selected, if (index == selected) first else null) { onSelect(index) }
        }
    }
    LaunchedEffect(Unit) {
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
            .tvKey(onClick)
            .focusable()
            .background(
                when {
                    focused -> PanelElevated
                    selected -> AmberSoft
                    else -> Color.Transparent
                },
                RoundedCornerShape(10.dp)
            )
            .border(
                if (focused) 2.dp else 1.dp,
                when {
                    focused -> Amber
                    selected -> Amber.copy(alpha = 0.4f)
                    else -> Color.Transparent
                },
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
        TvPosterRow(videos, onVideo)
    }
}

@Composable
private fun TvPosterRow(videos: List<Video>, onVideo: (Video) -> Unit) {
    val row = rememberLazyListState()
    val posters = remember(videos) { videos.distinctBy { it.id } }
    // 按整行预留备注高度，避免带备注的海报进出视口时撑高或缩短列表。
    val reserveCaption = remember(posters) { posters.needsPosterCaptionLine() }
    PrefetchCovers(posters, 2) { row.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
    LazyRow(
        state = row,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(horizontal = 6.dp)
    ) {
        rowItemsIndexed(posters, key = { _, video -> video.id }) { _, video ->
            TvVideoCard(
                video, Modifier.width(156.dp),
                reserveCaption = reserveCaption,
                focusPadding = 9.dp,
                onVideo = onVideo
            )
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
                        .tvKey { onTopic(topic.slug, topic.title) }
                        .focusable()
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
                    .tvKey { onTopic(topic.slug, topic.title) }
                    .focusable()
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
                                .focusable()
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
                                .focusable()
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TvSettings(scale: Float, onScaleChange: (Float) -> Unit) {
    val api = LocalApi.current
    val options = listOf(
        0.6f, 0.7f, 0.8f, 0.9f, 1f,
        1.1f, 1.2f, 1.3f, 1.4f, 1.5f
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        val switch = LocalSwitchSite.current
        val context = LocalContext.current
        var preload by remember { mutableStateOf(Store.preload(context)) }
        Text("数据源", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(8.dp)) {
            Site.entries.forEach { site ->
                TvSmallButton(site.title, selected = site == api.site) { if (site != api.site) switch(site) }
            }
        }
        TvSmallButton(if (preload) "预加载下一集 · 已开启" else "预加载下一集 · 已关闭", selected = preload) {
            preload = !preload
            Store.setPreload(context, preload)
        }
        Spacer(Modifier.height(18.dp))
        UpdatePanel()
        Spacer(Modifier.height(18.dp))
        Text("界面比例", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("调整整个 TV 界面的字号和控件大小，设置保存在本机。默认 120%。", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(16.dp))
        FlowRow(
            modifier = Modifier.padding(horizontal = 4.dp),
            maxItemsInEachRow = 5,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            options.forEach { option ->
                TvSmallButton(
                    "${(option * 100).toInt()}%",
                    selected = kotlin.math.abs(scale - option) < 0.01f
                ) { onScaleChange(option) }
            }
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
    val api = LocalApi.current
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
        savedHistory = api.store.historyFor(context, id)
        favorite = api.store.isFavorite(context, id)
        runCatching { api.detail(id) }
            .onSuccess { video = it }
            .onFailure { error = it.message }
        loading = false
        runCatching { api.related(id) }
            .onSuccess { list -> related = list.filter { it.id != id }.take(12) }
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
                            favorite = api.store.toggleFavorite(context, v)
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
    title: String,
    list: TvListState,
    onBack: () -> Unit,
    onVideo: (Video) -> Unit
) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(Bg).padding(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvSmallButton("← 返回") { onBack() }
            Text(title, color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.height(12.dp))
        TvVideoGrid(list, onVideo, Modifier.weight(1f))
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
            .tvKey(onClick)
            .focusable()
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
            .tvKey { if (enabled) onClick() }
            .focusable(enabled = enabled)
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
