package com.wlgh.hgtv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Switch
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key as compositionKey
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wlgh.hgtv.data.Site
import com.wlgh.hgtv.data.Episode
import com.wlgh.hgtv.data.Post
import com.wlgh.hgtv.data.Store
import com.wlgh.hgtv.data.Tag
import com.wlgh.hgtv.data.Topic
import com.wlgh.hgtv.data.Video
import com.wlgh.hgtv.data.VideoPage
import com.wlgh.hgtv.ui.Amber
import com.wlgh.hgtv.ui.AmberSoft
import com.wlgh.hgtv.ui.BackChevronIcon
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
import com.wlgh.hgtv.ui.stripHtml
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private sealed interface PhoneRoute {
    data class Book(val reading: Reading) : PhoneRoute
    data object Home : PhoneRoute
    data class Search(val initialQuery: String = "") : PhoneRoute
    data class Detail(val id: String, val title: String, val startEp: Int? = null) : PhoneRoute
    data class Player(val video: Video, val ep: Int) : PhoneRoute
    data class Post(val id: String) : PhoneRoute
    class Topic(val slug: String, val title: String) : PhoneRoute { val grid = PhoneGridState() }
    class Tag(val slug: String, val title: String) : PhoneRoute { val grid = PhoneGridState() }
}

// 随导航栈保留列表与像素偏移，不把整页视频塞入 Activity 的保存状态。
private class PhoneGridState {
    val scroll = LazyGridState()
    val items = mutableStateListOf<Video>()
    var page by mutableIntStateOf(0)
    var pages by mutableIntStateOf(1)
}

private class LibraryState {
    val channelsScroll = ScrollState(0)
    var filtersScroll = ScrollState(0)
        private set
    var channel by mutableIntStateOf(0)
        private set
    var filter by mutableIntStateOf(0)
        private set
    var grid by mutableStateOf(PhoneGridState())
        private set

    fun selectChannel(index: Int) {
        if (channel == index) return
        channel = index
        filtersScroll = ScrollState(0)
        filter = 0
        grid = PhoneGridState()
    }

    fun selectFilter(index: Int) {
        if (filter == index) return
        filter = index
        grid = PhoneGridState()
    }
}

private data class PhoneNavItem(val label: String, val icon: ImageVector)

private val PHONE_NAV = listOf(
    PhoneNavItem("首页", Icons.Filled.Home),
    PhoneNavItem("片库", Icons.Filled.PlayArrow),
    PhoneNavItem("排行", Icons.Filled.Star),
    PhoneNavItem("发现", Icons.AutoMirrored.Filled.List),
    PhoneNavItem("我的", Icons.Filled.Person)
)

@Composable
fun AppRoot() {
    val backStack = remember { mutableStateListOf<PhoneRoute>(PhoneRoute.Home) }
    var homeTab by remember { mutableIntStateOf(0) }
    val library = remember { LibraryState() }

    fun push(route: PhoneRoute) {
        backStack.add(route)
    }

    fun pop() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    when (val current = backStack.last()) {
        is PhoneRoute.Book -> Reader(current.reading, ::pop)
        PhoneRoute.Home -> PhoneHome(
            onBook = { push(PhoneRoute.Book(it)) },
            selectedTab = homeTab,
            library = library,
            onSelectTab = { homeTab = it },
            onSearch = { push(PhoneRoute.Search()) },
            onVideo = { push(PhoneRoute.Detail(it.id, it.title)) },
            onPost = { push(PhoneRoute.Post(it)) },
            onTopic = { slug, title -> push(PhoneRoute.Topic(slug, title)) },
            onTag = { slug, title -> push(PhoneRoute.Tag(slug, title)) },
            onHistory = { id, title, ep -> push(PhoneRoute.Detail(id, title, ep)) }
        )
        is PhoneRoute.Search -> PhoneSearch(
            initialQuery = current.initialQuery,
            onBack = ::pop,
            onVideo = { push(PhoneRoute.Detail(it.id, it.title)) },
            onTag = { slug, title -> push(PhoneRoute.Tag(slug, title)) }
        )
        is PhoneRoute.Detail -> PhoneDetail(
            id = current.id,
            title = current.title,
            startEp = current.startEp,
            onBack = ::pop,
            onPlay = { video, ep -> push(PhoneRoute.Player(video, ep)) },
            onOpen = { video -> push(PhoneRoute.Detail(video.id, video.title)) },
            onTag = { keyword -> push(PhoneRoute.Search(keyword)) }
        )
        is PhoneRoute.Player -> PhonePlayer(
            video = current.video,
            initialEp = current.ep,
            onBack = ::pop
        )
        is PhoneRoute.Post -> PhonePost(
            id = current.id,
            onBack = ::pop
        )
        is PhoneRoute.Topic -> PhoneTopic(
            grid = current.grid,
            slug = current.slug,
            title = current.title,
            onBack = ::pop,
            onVideo = { push(PhoneRoute.Detail(it.id, it.title)) }
        )
        is PhoneRoute.Tag -> PhoneTag(
            grid = current.grid,
            slug = current.slug,
            title = current.title,
            onBack = ::pop,
            onVideo = { push(PhoneRoute.Detail(it.id, it.title)) }
        )
    }
}

@Composable
private fun PhoneHome(
    library: LibraryState,
    onBook: (Reading) -> Unit,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    onSearch: () -> Unit,
    onVideo: (Video) -> Unit,
    onPost: (String) -> Unit,
    onTopic: (String, String) -> Unit,
    onTag: (String, String) -> Unit,
    onHistory: (String, String, Int) -> Unit
) {
    val api = LocalApi.current
    val site = api.site
    val nav = when (site) {
        Site.HG -> PHONE_NAV
        Site.NINE -> PHONE_NAV.toMutableList().apply {
            this[1] = this[1].copy(label = "分类")
            this[3] = this[3].copy(label = "标签")
        }
        Site.PEACH -> PHONE_NAV.toMutableList().apply {
            this[1] = this[1].copy(label = "频道")
            this[3] = this[3].copy(label = "社区")
        }
    }
    Column(Modifier.fillMaxSize().background(Bg)) {
        // 顶部品牌栏 + 搜索入口（适配 Android 15 状态栏安全区）
        Row(
            Modifier
                .fillMaxWidth()
                .background(Bg)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Amber)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(site.code, color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (selectedTab == 0) site.title else nav[selectedTab].label,
                color = TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Row(
                Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(PanelElevated)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
                    .clickable(onClick = onSearch)
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    Icons.Filled.Search,
                    contentDescription = null,
                    tint = Muted,
                    modifier = Modifier.size(18.dp)
                )
                Text("搜索剧名", color = Muted, fontSize = 13.sp)
            }
        }

        // 主内容区
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (selectedTab) {
                0 -> if (site == Site.HG) HomeFeed(onVideo, onTopic, onTag)
                    else SourceFeed(onVideo, onTopic) { index ->
                        library.selectChannel(index)
                        onSelectTab(1)
                    }
                1 -> LibraryHub(onVideo, onTopic, onBook, onTag, library)
                2 -> RankFeed(onVideo)
                3 -> when (site) {
                    Site.HG -> CommunityHub(onPost)
                    Site.NINE -> SiteTags(onTag)
                    Site.PEACH -> PostFeed(onPost)
                }
                else -> MineFeed(onHistory)
            }
        }

        // 底部导航栏（适配手势导航条安全区）
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(BorderSubtle))
        Row(
            Modifier
                .fillMaxWidth()
                .background(Panel)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            nav.forEachIndexed { index, item ->
                val active = index == selectedTab
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .selectable(active, role = Role.Tab) { onSelectTab(index) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) AmberSoft else Color.Transparent)
                            .padding(horizontal = 14.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            item.icon,
                            contentDescription = null,
                            tint = if (active) Amber else Muted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        item.label,
                        color = if (active) Amber else Muted,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        color = if (selected) Color.Black else TextPrimary,
        fontSize = 13.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) Amber else PanelElevated)
            .border(
                1.dp,
                if (selected) Amber else BorderSubtle,
                RoundedCornerShape(18.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp)
    )
}

@Composable
private fun HomeFeed(
    onVideo: (Video) -> Unit,
    onTopic: (String, String) -> Unit,
    onTag: (String, String) -> Unit
) {
    val api = LocalApi.current
    var featured by remember { mutableStateOf<List<Video>>(emptyList()) }
    var latest by remember { mutableStateOf<List<Video>>(emptyList()) }
    var original by remember { mutableStateOf<List<Video>>(emptyList()) }
    var hot by remember { mutableStateOf<List<Video>>(emptyList()) }
    var topics by remember { mutableStateOf<List<Topic>>(emptyList()) }
    var tags by remember { mutableStateOf<List<Tag>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var retryKey by remember { mutableIntStateOf(0) }

    // 并行拉取首页所有分区，显著降低首屏等待时间
    LaunchedEffect(retryKey) {
        loading = true
        error = null
        coroutineScope {
            val f = async { runCatching { api.featured(20) }.getOrDefault(emptyList()) }
            val l = async { runCatching { api.category("ai-duanju", 1, 20, "latest").items }.getOrDefault(emptyList()) }
            val o = async { runCatching { api.original(1, 20).items }.getOrDefault(emptyList()) }
            val h = async { runCatching { api.category("ai-duanju", 1, 20, "hot").items }.getOrDefault(emptyList()) }
            val tp = async { runCatching { api.topics() }.getOrDefault(emptyList()) }
            val tg = async { runCatching { api.tagCategories().flatMap { it.tags }.take(28) }.getOrDefault(emptyList()) }
            featured = f.await()
            latest = l.await()
            original = o.await()
            hot = h.await()
            topics = tp.await()
            tags = tg.await()
        }
        if (featured.isEmpty() && latest.isEmpty() && original.isEmpty() &&
            hot.isEmpty() && tags.isEmpty() && topics.isEmpty()) {
            error = "首页内容加载失败，请检查网络连接"
        }
        loading = false
    }

    if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Amber)
        }
        return
    }

    if (error != null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(error!!, color = Danger, fontSize = 14.sp)
                Button(
                    onClick = { retryKey += 1 },
                    colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Color.Black)
                ) {
                    Text("重新加载", fontWeight = FontWeight.Bold)
                }
            }
        }
        return
    }

    val spotlight = featured.firstOrNull() ?: hot.firstOrNull() ?: latest.firstOrNull()
    val sections = listOf(
        "精选推荐" to featured, "最近上新" to latest, "黄果原创" to original, "热播短剧" to hot
    )

    LazyColumn(
        contentPadding = PaddingValues(top = 6.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (spotlight != null) {
            item {
                SpotlightHeroCard(spotlight, onClick = { onVideo(spotlight) })
            }
        }
        sections.forEach { (title, videos) ->
            val rest = videos.filterNot { it.id == spotlight?.id }
            if (rest.isNotEmpty()) item { HomeVideoSection(title, rest, onVideo) }
        }
        if (tags.isNotEmpty()) {
            item {
                Column {
                    SectionHeader("热门标签")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(tags) { tag ->
                            PhoneChip("# ${tag.name}", false) { onTag(tag.slug, tag.name) }
                        }
                    }
                }
            }
        }
        if (topics.isNotEmpty()) {
            item {
                Column {
                    SectionHeader("专题推荐")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(topics) { topic ->
                            Column(
                                Modifier
                                    .width(168.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Panel)
                                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                                    .clickable { onTopic(topic.slug, topic.title) }
                                    .padding(bottom = 8.dp)
                            ) {
                                CoverImage(
                                    topic.cover,
                                    Modifier.fillMaxWidth().height(98.dp)
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    topic.title,
                                    color = TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                                Text(
                                    "${topic.count} 部精选",
                                    color = Muted,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceSettings() {
    val context = LocalContext.current
    val selected = LocalApi.current.site
    val switch = LocalSwitchSite.current
    var preload by remember { mutableStateOf(Store.preload(context)) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("设置 · 数据源", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Site.entries.forEach { site ->
                PhoneChip(site.title, site == selected) { if (site != selected) switch(site) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("预加载下一集", fontSize = 15.sp)
                Text("提前缓冲片头，会额外使用流量", fontSize = 12.sp, color = Muted)
            }
            Switch(preload, { preload = it; Store.setPreload(context, it) })
        }
    }
}

@Composable
private fun SourceFeed(onVideo: (Video) -> Unit, onTopic: (String, String) -> Unit, select: (Int) -> Unit) {
    val api = LocalApi.current
    val site = api.site
    SiteContent({ api.home() }) { feed ->
        var day by remember { mutableIntStateOf(feed.today) }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(vertical = 8.dp)) {
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (site.channels + site.books).forEachIndexed { index, entry ->
                        item { PhoneChip(entry.title, false) { select(index) } }
                    }
                    if (site == Site.PEACH) {
                        item { PhoneChip("专题", false) { select(5) } }
                        item { PhoneChip("标签", false) { select(6) } }
                        item { PhoneChip("最近更新", false) { select(7) } }
                    }
                }
            }
            if (feed.picks.isNotEmpty()) item {
                val pager = rememberPagerState { feed.picks.size }
                HorizontalPager(pager, modifier = Modifier.fillMaxWidth()) { index ->
                    val video = feed.picks[index]
                    SpotlightHeroCard(video.copy(remarks = "${video.remarks}  ·  ${index + 1} / ${feed.picks.size}")) { onVideo(video) }
                }
            }
            if (feed.days.isNotEmpty()) item {
                Column {
                    SectionHeader("追剧日历")
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp)) {
                        feed.days.forEachIndexed { index, entry ->
                            item { SubFilterChip(entry.title, day == index) { day = index } }
                        }
                    }
                    compositionKey(day) { HomeVideoSection(if (day == feed.today) "今日更新" else feed.days[day].title, feed.days[day].videos, onVideo) }
                }
            }
            items(feed.shelves) { HomeVideoSection(it.title, it.videos, onVideo) }
            if (site == Site.PEACH) item {
                SectionHeader("热门专题")
                SiteContent({ api.topics() }) { topics ->
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(topics) { topic ->
                            Column(Modifier.width(172.dp).clickable { onTopic(topic.slug, topic.title) }) {
                                CoverImage(topic.cover, Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(10.dp)))
                                Text(topic.title, fontSize = 14.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotlightHeroCard(video: Video, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .heightIn(min = 152.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Panel)
            .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverImage(
                video.cover,
                Modifier
                    .width(96.dp)
                    .height(128.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (LocalApi.current.site == Site.NINE) "官方推荐" else "今日推荐",
                        color = Color.Black,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(Amber)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    if (video.score > 0) {
                        Text(
                            "★ %.1f".format(video.score),
                            color = Amber,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    video.title,
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (video.remarks.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(video.remarks, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(AmberSoft)
                        .border(1.dp, Amber.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Amber,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("查看详情", color = Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(15.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Amber)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            title,
            color = TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun HomeVideoSection(title: String, videos: List<Video>, onVideo: (Video) -> Unit) {
    if (videos.isEmpty()) return
    Column {
        SectionHeader(title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(videos) { video ->
                PosterCard(
                    video = video,
                    onClick = { onVideo(video) },
                    modifier = Modifier.width(114.dp)
                )
            }
        }
    }
}

@Composable
private fun LibraryHub(
    onVideo: (Video) -> Unit,
    onTopic: (String, String) -> Unit,
    onBook: (Reading) -> Unit,
    onTag: (String, String) -> Unit,
    library: LibraryState
) {
    val channel = library.channel
    val api = LocalApi.current
    val site = api.site
    val channels = site.channels.map { it.title } + site.books.map { it.title } + when (site) {
        Site.HG -> listOf("原创", "专题")
        Site.PEACH -> listOf("专题", "标签", "最近更新")
        Site.NINE -> emptyList()
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(library.channelsScroll).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            channels.forEachIndexed { idx, label ->
                PhoneChip(label, idx == channel) { library.selectChannel(idx) }
            }
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val category = site.channels.getOrNull(channel)
            val book = site.books.getOrNull(channel - site.channels.size)
            compositionKey(channel) {
                when {
                    category != null -> PhoneCategoryPage(category.path, library, onVideo)
                    book != null -> PagedVideoGrid(book.path, { api.books(book.path, it) }, { onBook(book.openBook(it)) }, grid = library.grid)
                    channels[channel] == "原创" -> PhoneOriginalPage(library, onVideo)
                    channels[channel] == "标签" -> SiteTags(onTag)
                    channels[channel] == "最近更新" -> PagedVideoGrid("updates", { api.channel("updates", "new", it) }, onVideo, grid = library.grid)
                    else -> TopicFeed(onTopic)
                }
            }
        }
    }
}

@Composable
private fun CommunityHub(onPost: (String) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PhoneChip("吃瓜", tab == 0) { tab = 0 }
            PhoneChip("博客", tab == 1) { tab = 1 }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (tab == 0) PostFeed(onPost) else BlogFeed(onPost)
        }
    }
}

@Composable
private fun PhoneCategoryPage(route: String, library: LibraryState, onVideo: (Video) -> Unit) {
    val api = LocalApi.current
    val trend = library.filter
    val labels = api.site.sorts.map { it.first }
    PagedVideoGrid(
        key = Triple(route, trend, "channel"),
        grid = library.grid,
        load = { page ->
            if (api.site != Site.HG) api.channel(route, api.site.sorts[trend].second, page)
            else when (trend) {
                0 -> api.channel(route, "latest", page)
                1 -> api.channel(route, "hot", page)
                else -> {
                    val result = api.channel(route, "hot", page)
                    result.copy(items = result.items.sortedByDescending { it.score })
                }
            }
        },
        onVideo = onVideo,
        header = {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(library.filtersScroll).padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                labels.forEachIndexed { index, label ->
                    SubFilterChip(label, index == trend) { library.selectFilter(index) }
                }
            }
        }
    )
}

@Composable
private fun PhoneOriginalPage(library: LibraryState, onVideo: (Video) -> Unit) {
    val api = LocalApi.current
    val tab = library.filter
    val kinds = listOf("all", "duanju", "manju")
    val labels = listOf("全部原创", "原创短剧", "原创漫剧")
    PagedVideoGrid(
        key = "original-${kinds[tab]}",
        grid = library.grid,
        load = { page -> api.originalChannel(kinds[tab], page) },
        onVideo = onVideo,
        header = {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(library.filtersScroll).padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                labels.forEachIndexed { index, label ->
                    SubFilterChip(label, index == tab) { library.selectFilter(index) }
                }
            }
        }
    )
}

@Composable
private fun SubFilterChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        color = if (selected) Amber else Muted,
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) AmberSoft else Color.Transparent)
            .border(
                1.dp,
                if (selected) Amber.copy(alpha = 0.5f) else BorderSubtle,
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

@Composable
private fun RankFeed(onVideo: (Video) -> Unit) {
    val api = LocalApi.current
    var type by remember { mutableStateOf("hot") }
    val types = api.site.ranks
    PagedVideoGrid(
        key = "rank:$type",
        load = { page -> api.ranks(type, page) },
        onVideo = onVideo,
        showRankBadge = true,
        header = {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                types.forEach { (label, value) ->
                    PhoneChip(label, value == type) { type = value }
                }
            }
        }
    )
}

@Composable
private fun PagedVideoGrid(
    key: Any,
    load: suspend (Int) -> VideoPage,
    onVideo: (Video) -> Unit,
    grid: PhoneGridState = remember(key) { PhoneGridState() },
    showRankBadge: Boolean = false,
    header: @Composable () -> Unit = {}
) = compositionKey(key) {
    val items = grid.items
    val started = grid.page > 0
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    suspend fun fetch() {
        if (loading) return
        loading = true
        error = null
        try {
            val result = load(grid.page + 1)
            val existingIds = items.mapTo(HashSet()) { it.id }
            items.addAll(result.items.filter { existingIds.add(it.id) })
            grid.page = result.page
            grid.pages = result.pages
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "加载失败"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(grid) {
        if (grid.page == 0) fetch()
    }

    Column(Modifier.fillMaxSize()) {
        header()
        error?.let { msg ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(msg, color = Danger, fontSize = 13.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { scope.launch { fetch() } }) {
                    Text("重试", color = Amber)
                }
            }
        }
        if (!started && loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Amber)
            }
            return@Column
        }
        LazyVerticalGrid(
            state = grid.scroll,
            columns = GridCells.Adaptive(minSize = 100.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth().weight(1f)
        ) {
            gridItemsIndexed(items) { index, video ->
                PosterCard(
                    video = video,
                    rank = if (showRankBadge) index + 1 else null,
                    onClick = { onVideo(video) }
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                if (started) {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (grid.page < grid.pages) {
                            TextButton(
                                onClick = { scope.launch { fetch() } },
                                enabled = !loading
                            ) {
                                Text(
                                    if (loading) "加载中…" else "加载更多",
                                    color = Amber,
                                    fontSize = 13.sp
                                )
                            }
                        } else if (items.isNotEmpty()) {
                            Text("已显示全部 ${items.size} 部", color = Muted, fontSize = 12.sp)
                        } else {
                            Text("暂无内容", color = Muted, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PosterCard(
    video: Video,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    rank: Int? = null
) {
    Column(modifier.clickable(onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(RoundedCornerShape(11.dp))
                .border(0.5.dp, BorderSubtle, RoundedCornerShape(11.dp))
        ) {
            CoverImage(video.cover, Modifier.fillMaxSize())
            // 底部柔和渐变，保证角标在浅色封面上也清晰可读
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(42.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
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
                val badgeFg = if (rank <= 3) Color.Black else Color.White
                Text(
                    "$rank",
                    color = badgeFg,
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
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
            val bottomTag = when {
                video.episodeCount > 0 -> if (video.finished) "全${video.episodeCount}集" else "${video.episodeCount}集"
                video.remarks.isNotBlank() -> video.remarks
                else -> ""
            }
            if (bottomTag.isNotBlank()) {
                Text(
                    bottomTag,
                    color = Color.White,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 7.dp, vertical = 5.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            video.title,
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            minLines = 2,
            lineHeight = 18.sp,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TopicFeed(onTopic: (String, String) -> Unit) {
    val api = LocalApi.current
    var topics by remember { mutableStateOf<List<Topic>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching { api.topics() }
            .onSuccess { topics = it }
            .onFailure { error = it.message }
        loading = false
    }
    Column(Modifier.fillMaxSize()) {
        error?.let { Text(it, color = Danger, modifier = Modifier.padding(16.dp)) }
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Amber)
            }
            return
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth().weight(1f)
        ) {
            gridItemsIndexed(topics) { _, topic ->
                Column(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Panel)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .clickable { onTopic(topic.slug, topic.title) }
                        .padding(bottom = 10.dp)
                ) {
                    CoverImage(
                        topic.cover,
                        Modifier.fillMaxWidth().aspectRatio(16f / 10f)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        topic.title,
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    Text(
                        "${topic.count} 部作品",
                        color = Muted,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PostFeed(onPost: (String) -> Unit) {
    val api = LocalApi.current
    var posts by remember { mutableStateOf<List<Post>>(emptyList()) }
    var page by remember { mutableIntStateOf(1) }
    var pages by remember { mutableIntStateOf(1) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(page) {
        loading = true
        error = null
        runCatching { api.posts(page) }
            .onSuccess { result ->
                posts = if (page == 1) result.items else posts + result.items
                pages = result.pages
            }
            .onFailure { error = it.message }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        error?.let { Text(it, color = Danger, modifier = Modifier.padding(16.dp)) }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth().weight(1f)
        ) {
            gridItemsIndexed(posts) { _, post ->
                Column(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Panel)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .clickable { onPost(post.id) }
                        .padding(bottom = 8.dp)
                ) {
                    CoverImage(
                        post.cover,
                        Modifier.fillMaxWidth().aspectRatio(16f / 10f)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        post.title,
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    Text(
                        post.created,
                        color = Muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                    if (page < pages) {
                        TextButton(onClick = { page += 1 }, enabled = !loading) {
                            Text(if (loading) "加载中…" else "加载更多", color = Amber)
                        }
                    } else if (posts.isNotEmpty()) {
                        Text("已加载全部", color = Muted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun BlogFeed(onPost: (String) -> Unit) {
    val api = LocalApi.current
    var posts by remember { mutableStateOf<List<Post>>(emptyList()) }
    var page by remember { mutableIntStateOf(1) }
    var pages by remember { mutableIntStateOf(1) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(page) {
        loading = true
        error = null
        runCatching { api.blog(page) }
            .onSuccess { result ->
                posts = if (page == 1) result.items else posts + result.items
                pages = result.pages
            }
            .onFailure { error = it.message }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        error?.let { Text(it, color = Danger, modifier = Modifier.padding(16.dp)) }
        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth().weight(1f)
        ) {
            items(posts) { post ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Panel)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                        .clickable { onPost(post.id) }
                        .padding(bottom = 12.dp)
                ) {
                    CoverImage(
                        post.cover,
                        Modifier.fillMaxWidth().height(176.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        post.title,
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        listOf(post.author, post.created).filter { it.isNotBlank() }.joinToString(" · "),
                        color = Muted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    if (post.content.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            post.content,
                            color = Color(0xFFB5BCCB),
                            fontSize = 13.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                    }
                }
            }
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    if (page < pages) {
                        TextButton(onClick = { page += 1 }, enabled = !loading) {
                            Text(if (loading) "加载中…" else "加载更多", color = Amber)
                        }
                    } else if (posts.isNotEmpty()) {
                        Text("已加载全部", color = Muted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun MineFeed(onHistory: (String, String, Int) -> Unit) {
    val api = LocalApi.current
    val context = LocalContext.current
    var favorites by remember { mutableStateOf<List<Store.Favorite>>(emptyList()) }
    var history by remember { mutableStateOf<List<Store.History>>(emptyList()) }
    fun refresh() {
        favorites = api.store.favorites(context)
        history = api.store.history(context)
    }
    LaunchedEffect(Unit) { refresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item { SourceSettings() }
        item { UpdatePanel() }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("继续观看", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (history.isNotEmpty()) {
                    TextButton(onClick = {
                        api.store.clearHistory(context)
                        refresh()
                    }) { Text("清空记录", color = Muted, fontSize = 12.sp) }
                }
            }
            if (history.isEmpty()) {
                Text("还没有观看记录", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(history) { item ->
                        Column(
                            Modifier
                                .width(118.dp)
                                .clickable { onHistory(item.id, item.title, item.ep) }
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(3f / 4f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(0.5.dp, BorderSubtle, RoundedCornerShape(10.dp))
                            ) {
                                CoverImage(item.cover, Modifier.fillMaxSize())
                                Text(
                                    if (item.positionMs > 5_000L) {
                                        "第${item.ep}集 · ${formatTime(item.positionMs)}"
                                    } else {
                                        "第${item.ep}集"
                                    },
                                    color = Amber,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .background(Color.Black.copy(alpha = 0.72f))
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(
                                item.title,
                                color = TextPrimary,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                "我的收藏 (${favorites.size})",
                color = TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
        }

        if (favorites.isEmpty()) {
            item {
                Text("还没有收藏喜欢的剧集", color = Muted, fontSize = 13.sp)
            }
        } else {
            items(favorites.chunked(3)) { rowItems ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { item ->
                        Column(
                            Modifier
                                .weight(1f)
                                .clickable { onHistory(item.id, item.title, 1) }
                        ) {
                            CoverImage(
                                item.cover,
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(3f / 4f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(0.5.dp, BorderSubtle, RoundedCornerShape(10.dp))
                            )
                            Spacer(Modifier.height(5.dp))
                            Text(
                                item.title,
                                color = TextPrimary,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        item {
            Text(
                "收藏与播放进度仅保存在本机",
                color = Muted,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhoneSearch(
    initialQuery: String = "",
    onBack: () -> Unit,
    onVideo: (Video) -> Unit,
    onTag: (String, String) -> Unit
) {
    val api = LocalApi.current
    BackHandler(onBack = onBack)
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }
    var submitted by remember(initialQuery) { mutableStateOf(initialQuery.trim()) }
    var hotTags by remember { mutableStateOf<List<Tag>>(emptyList()) }

    LaunchedEffect(Unit) {
        hotTags = runCatching { api.tagCategories().flatMap { it.tags }.take(18) }
            .getOrDefault(emptyList())
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                BackChevronIcon(tint = TextPrimary, size = 20.dp)
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("输入短剧/漫剧名称", color = Muted, fontSize = 14.sp) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = ""; submitted = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "清除", tint = Muted, modifier = Modifier.size(18.dp))
                        }
                    }
                },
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
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { submitted = query.trim() }) {
                Text("搜索", color = Amber, fontWeight = FontWeight.Bold)
            }
        }

        if (submitted.isBlank()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                if (hotTags.isNotEmpty()) {
                    Text("热门标签", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        hotTags.forEach { tag ->
                            PhoneChip(tag.name, false) { onTag(tag.slug, tag.name) }
                        }
                    }
                }
            }
        } else {
            PagedVideoGrid(
                key = "search:$submitted",
                load = { page -> api.search(submitted, page) },
                onVideo = onVideo
            )
        }
    }
}

@Composable
private fun PhoneTopBar(title: String, onBack: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Bg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            BackChevronIcon(tint = TextPrimary, size = 20.dp)
        }
        Text(
            title,
            color = TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 12.dp)
        )
    }
}

@Composable
private fun PhoneTag(
    grid: PhoneGridState,
    slug: String,
    title: String,
    onBack: () -> Unit,
    onVideo: (Video) -> Unit
) {
    val api = LocalApi.current
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(Bg).windowInsetsPadding(WindowInsets.navigationBars)) {
        PhoneTopBar("# $title", onBack)
        PagedVideoGrid(
            key = "tag:$slug",
            grid = grid,
            load = { page -> api.tagVideos(slug, page) },
            onVideo = onVideo
        )
    }
}

@Composable
private fun PhoneTopic(
    grid: PhoneGridState,
    slug: String,
    title: String,
    onBack: () -> Unit,
    onVideo: (Video) -> Unit
) {
    val api = LocalApi.current
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(Bg).windowInsetsPadding(WindowInsets.navigationBars)) {
        PhoneTopBar(title, onBack)
        PagedVideoGrid(
            key = "topic:$slug",
            grid = grid,
            load = { page -> api.topicVideos(slug, page) },
            onVideo = onVideo
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhoneDetail(
    id: String,
    title: String,
    startEp: Int?,
    onBack: () -> Unit,
    onPlay: (Video, Int) -> Unit,
    onOpen: (Video) -> Unit,
    onTag: (String) -> Unit
) {
    val api = LocalApi.current
    val context = LocalContext.current
    var video by remember { mutableStateOf<Video?>(null) }
    var related by remember { mutableStateOf<List<Video>>(emptyList()) }
    var favorite by remember { mutableStateOf(api.store.isFavorite(context, id)) }
    var savedHistory by remember { mutableStateOf(api.store.historyFor(context, id)) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var autoStarted by remember { mutableStateOf(false) }
    var expandDesc by remember { mutableStateOf(false) }
    var epReversed by remember { mutableStateOf(false) }
    var selectedChunk by remember { mutableIntStateOf(0) }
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

    LaunchedEffect(video, startEp) {
        val v = video
        if (!autoStarted && v != null && startEp != null) {
            autoStarted = true
            onPlay(v, startEp)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        PhoneTopBar(title, onBack)

        val v = video
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Amber)
            }
            v == null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("详情读取失败：${error ?: "未知错误"}", color = Danger, fontSize = 14.sp)
            }
            else -> {
                val episodes = remember(v.episodes, v.episodeCount) {
                    if (v.episodes.isNotEmpty()) v.episodes.sortedBy { it.num }
                    else (1..v.episodeCount.coerceAtLeast(1)).map { Episode(it) }
                }
                val resumeEp = startEp ?: savedHistory?.ep
                val primaryEp = resumeEp ?: episodes.firstOrNull()?.num ?: 1
                val ordered = remember(episodes, epReversed) { if (epReversed) episodes.reversed() else episodes }
                val chunks = remember(ordered) { ordered.chunked(30) }
                val safeChunk = selectedChunk.coerceIn(0, (chunks.size - 1).coerceAtLeast(0))
                val visibleEpisodes = chunks.getOrElse(safeChunk) { ordered }

                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    // 头部信息卡片
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Panel, Bg)
                                )
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(Modifier.fillMaxWidth()) {
                            CoverImage(
                                v.cover,
                                Modifier
                                    .width(122.dp)
                                    .height(168.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    v.title,
                                    color = TextPrimary,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = 25.sp
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (v.score > 0) {
                                        Text(
                                            "★ %.1f".format(v.score),
                                            color = Color.Black,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(Amber)
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        if (v.finished) "已完结 · ${episodes.size}集" else "连载中 · ${episodes.size}集",
                                        color = Amber,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                val metaLine = listOfNotNull(
                                    v.year.takeIf { it.isNotBlank() },
                                    v.author.takeIf { it.isNotBlank() }
                                ).joinToString(" · ")
                                if (metaLine.isNotBlank()) {
                                    Text(metaLine, color = Muted, fontSize = 12.sp)
                                }
                                if (v.hot > 0 || v.playCount > 0) {
                                    Text(
                                        "热度 ${formatCount(v.hot)} · 播放 ${formatCount(v.playCount)}",
                                        color = Muted,
                                        fontSize = 12.sp
                                    )
                                }
                                if (v.tags.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        v.tags.take(5).forEach { tag ->
                                            Text(
                                                "#$tag",
                                                color = Muted,
                                                fontSize = 11.sp,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(PanelElevated)
                                                    .clickable { onTag(tag) }
                                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 播放与收藏主操作区
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onPlay(v, primaryEp) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Amber,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            val btnText = if (resumeEp != null) {
                                val pos = savedHistory?.positionMs ?: 0L
                                if (pos > 5_000L) "继续第${resumeEp}集 (${formatTime(pos)})" else "继续播放 第${resumeEp}集"
                            } else {
                                "立即播放 第${primaryEp}集"
                            }
                            Text(btnText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (favorite) AmberSoft else PanelElevated)
                                .border(
                                    1.dp,
                                    if (favorite) Amber else BorderSubtle,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { favorite = api.store.toggleFavorite(context, v) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                contentDescription = if (favorite) "取消收藏" else "收藏",
                                tint = if (favorite) Amber else TextPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // 简介（可折叠展开）
                    if (v.desc.isNotBlank()) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Panel)
                                .border(0.5.dp, BorderSubtle, RoundedCornerShape(12.dp))
                                .clickable { expandDesc = !expandDesc }
                                .padding(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("简介", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Text(if (expandDesc) "收起" else "展开", color = Amber, fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                v.desc,
                                color = Color(0xFFC4CAD8),
                                fontSize = 13.sp,
                                lineHeight = 20.sp,
                                maxLines = if (expandDesc) Int.MAX_VALUE else 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // 分段选集区
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "选集",
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("共 ${episodes.size} 集", color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(
                            if (epReversed) "倒序" else "正序",
                            color = Amber,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(AmberSoft)
                                .clickable { epReversed = !epReversed; selectedChunk = 0 }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }

                    if (chunks.size > 1) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(chunks.indices.toList()) { idx ->
                                val first = chunks[idx].first().num
                                val last = chunks[idx].last().num
                                SubFilterChip("$first-$last", idx == safeChunk) { selectedChunk = idx }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    Column(Modifier.padding(horizontal = 16.dp)) {
                        visibleEpisodes.chunked(5).forEach { row ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                row.forEach { episode ->
                                    val isLast = episode.num == resumeEp
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .height(40.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(if (isLast) AmberSoft else PanelElevated)
                                            .border(
                                                1.dp,
                                                if (isLast) Amber else BorderSubtle,
                                                RoundedCornerShape(9.dp)
                                            )
                                            .clickable { onPlay(v, episode.num) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "${episode.num}",
                                            color = if (isLast) Amber else TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }

                    // 猜你喜欢
                    if (related.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        SectionHeader("猜你喜欢")
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(related) { item ->
                                PosterCard(
                                    video = item,
                                    onClick = { onOpen(item) },
                                    modifier = Modifier.width(114.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun PhonePost(id: String, onBack: () -> Unit) {
    val api = LocalApi.current
    var post by remember { mutableStateOf<Post?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    BackHandler(onBack = onBack)
    LaunchedEffect(id) {
        runCatching { api.post(id) }
            .onSuccess { post = it }
            .onFailure { error = it.message }
        loading = false
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        PhoneTopBar("详情", onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            when {
                loading -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Amber)
                }
                post == null -> Text("内容读取失败：${error ?: "未知错误"}", color = Danger)
                else -> {
                    val p = post!!
                    Text(p.title, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        listOf(p.author, p.created).filter { it.isNotBlank() }.joinToString(" · "),
                        color = Muted,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(14.dp))
                    CoverImage(
                        p.cover,
                        Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(14.dp))
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(stripHtml(p.content), color = Color(0xFFD5DAE5), fontSize = 15.sp, lineHeight = 25.sp)
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}
