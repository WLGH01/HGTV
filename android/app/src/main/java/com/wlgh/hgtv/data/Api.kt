package com.wlgh.hgtv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** 每次切换创建独立的站点客户端，旧请求始终绑定原站点。 */
class Api(val site: Site) {
    val store = Store(site)
    val playback by lazy { Playback(site) }
    private val pages = SitePages(site)
    private val SITE = site.url

    companion object {
        const val UA =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private suspend fun getText(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "text/html,application/json,text/plain,*/*")
            .header("Referer", SITE + "/")
            .build()
        return client.newCall(request).awaitText()
    }

    private suspend fun getJson(path: String): JSONObject =
        io { JSONObject(getText(SITE + path)) }

    /** 把 HTML 解析等 CPU 工作也放到 IO 线程，避免卡住界面。 */
    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    suspend fun home(): SiteHome = io { pages.home(getText("$SITE/")) }

    private suspend fun listing(path: String, page: Int, kind: String = "video"): VideoPage = io {
        val suffix = when {
            page == 1 -> ""
            site == Site.NINE -> "page/$page/"
            else -> "$page/"
        }
        pages.page(getText("$SITE/$path/$suffix"), page, path, kind)
    }

    suspend fun books(path: String, page: Int) =
        listing(path, page, if (path == "manhua") "comic" else "novel")

    suspend fun chapter(path: String, number: Int) = io {
        pages.chapter(getText("$SITE/$path/$number/"), path)
    }

    /** 首页精选推荐：站点 /recommend 页是服务端渲染，直接解析卡片。 */
    suspend fun featured(limit: Int = 20): List<Video> =
        io { parseHtmlVideoCards(getText("$SITE/recommend")).take(limit) }

    /** 黄果原创：官方列表接口支持 is_original=1。 */
    suspend fun original(page: Int, size: Int = 50): VideoPage =
        parsePage(getJson("/api/videos?page=$page&size=$size&is_original=1"))

    /**
     * 站点频道页（服务端渲染）的列表，顺序与网页看到的一致。
     * route: ai-duanju / ai-manju；tab: latest / hot；每页 39 条。
     */
    suspend fun channel(route: String, tab: String, page: Int): VideoPage = io {
        if (site != Site.HG) {
            if (tab == "new" || route == "updates") return@io listing(route, page)
            val scope = if (site == Site.NINE) "category" else "ninechannel"
            val filter = site.channels.first { it.path == route }.filter
            val html = getText("$SITE/api/list/fragment?scope=$scope&key=$filter&sort=$tab&page=$page")
            return@io pages.page(html, page, route)
        }
        val url = when {
            page <= 1 -> "$SITE/$route/"
            tab == "hot" -> "$SITE/$route/hot/$page/"
            else -> "$SITE/$route/$page/"
        }
        channelPage(route, tab, page, getText(url))
    }

    /** 短剧、漫剧的最近更新和当前热播都来自同一份频道首页。 */
    suspend fun channelFirstPages(route: String): Pair<VideoPage, VideoPage> = io {
        val html = getText("$SITE/$route/")
        channelPage(route, "latest", 1, html) to channelPage(route, "hot", 1, html)
    }

    private suspend fun channelPage(route: String, tab: String, page: Int, html: String): VideoPage {
        val slice = if (tab == "latest" && page <= 1) {
            templatePanel(html, "latest")
        } else {
            gridPanel(html, tab)
        }
        val items = parseHtmlVideoCards(slice)
        val total = panelTotal(slice)
        if (items.isEmpty()) {
            // 页面结构变化时退回官方 JSON 接口，保证有内容
            return parsePage(getJson("/api/videos/category/$route?page=$page&size=39&sort=$tab"))
        }
        return VideoPage(items, page, if (total > 0) (total + 38) / 39 else page)
    }

    /** 黄果原创频道页：all / duanju / manju，顺序与网页一致。 */
    suspend fun originalChannel(kind: String, page: Int): VideoPage = io {
        val path = when (kind) {
            "duanju" -> "original/duanju"
            "manju" -> "original/manju"
            else -> "original"
        }
        val panel = when (kind) {
            "duanju" -> "short"
            "manju" -> "comic"
            else -> "drama"
        }
        val url = if (page <= 1) "$SITE/$path/" else "$SITE/$path/$page/"
        val html = getText(url)
        val slice = gridPanel(html, panel)
        val items = parseHtmlVideoCards(slice)
        val total = panelTotal(slice)
        if (items.isEmpty()) {
            return@io original(page, 39)
        }
        VideoPage(items, page, if (total > 0) (total + 38) / 39 else page)
    }

    /** 截取服务端渲染网格（data-channel-panel）内的卡片 HTML。 */
    private fun gridPanel(html: String, panel: String): String {
        val pattern = Regex("<div class=\"hg-card-grid[^\"]*\" data-channel-panel=\"" + panel + "\"[^>]*>")
        val match = pattern.find(html) ?: return ""
        val tail = html.substring(match.range.first)
        val cut = listOf(
            tail.indexOf("<div class=\"hg-channel-pager"),
            tail.indexOf("<template data-panel-cards"),
            tail.indexOf("<div class=\"hg-card-grid", 10)
        ).filter { it > 0 }.minOrNull() ?: tail.length
        return tail.substring(0, cut)
    }

    /** 截取 <template data-panel-cards="..."> 内的卡片 HTML。 */
    private fun templatePanel(html: String, panel: String): String {
        val marker = "<template data-panel-cards=\"$panel\""
        val start = html.indexOf(marker)
        if (start < 0) return ""
        // 保留模板起始标签，页数有时来自标签上的 data-panel-total。
        val end = html.indexOf("</template>", start + marker.length)
        return if (end > start) html.substring(start, end) else ""
    }

    private fun panelTotal(slice: String): Int =
        Regex("data-panel-total=\"(\\d+)\"").find(slice)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    /** 标签筛选：站点只有 /tag/{slug}/ 页面，解析服务端渲染卡片。 */
    suspend fun tagVideos(slug: String, page: Int, size: Int = 50): VideoPage = io {
        if (site != Site.HG) {
            val path = if (site == Site.NINE) "biaoqian" else "tag"
            return@io listing("$path/$slug", page)
        }
        val url = if (page <= 1) "$SITE/tag/$slug/" else "$SITE/tag/$slug/page/$page/"
        val html = getText(url)
        val items = parseHtmlVideoCards(html).take(size)
        val pages = Regex("/tag/$slug/page/(\\d+)/").findAll(html)
            .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
            .maxOrNull() ?: 1
        VideoPage(items, page, pages)
    }

    /** 博客列表：/blog/ 与 /blog/page/N/ 服务端渲染。 */
    suspend fun blog(page: Int, size: Int = 50): PostPage = io {
        val url = if (page <= 1) "$SITE/blog/" else "$SITE/blog/page/$page/"
        val html = getText(url)
        val items = parseHtmlPosts(html).take(size)
        val pages = Regex("/blog/page/(\\d+)/").findAll(html)
            .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
            .maxOrNull() ?: 1
        PostPage(items, page, pages)
    }

    /** 热门标签分类。 */
    suspend fun tagCategories(): List<TagCategory> {
        if (site == Site.NINE) return io {
            listOf(TagCategory("热门标签", pages.tags(getText("$SITE/biaoqian/"))))
        }
        val data = getJson("/api/tags").optJSONObject("data") ?: return emptyList()
        val categories = data.optJSONArray("categories") ?: return emptyList()
        val out = ArrayList<TagCategory>(categories.length())
        for (i in 0 until categories.length()) {
            val c = categories.optJSONObject(i) ?: continue
            val tagsArr = c.optJSONArray("tags") ?: JSONArray()
            val tags = ArrayList<Tag>(tagsArr.length())
            for (j in 0 until tagsArr.length()) {
                val t = tagsArr.optJSONObject(j) ?: continue
                val slug = str(t, "slug")
                val name = str(t, "name")
                if (slug.isNotBlank() && name.isNotBlank()) tags += Tag(name, slug)
            }
            if (tags.isNotEmpty()) {
                out += TagCategory(str(c, "name").ifBlank { "标签" }, tags)
            }
        }
        return out
    }

    /** 视频详情的“猜你喜欢”。 */
    suspend fun related(id: String, size: Int = 12): List<Video> {
        val data = getJson("/api/videos/${enc(id)}/related?page=1&size=$size")
            .optJSONObject("data") ?: return emptyList()
        val arr = data.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<Video>(arr.length())
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { out += parseVideo(it) }
        }
        return out
    }

    suspend fun category(
        tid: String,
        page: Int,
        size: Int = 50,
        sort: String = "latest"
    ): VideoPage = parsePage(
        getJson("/api/videos/category/$tid?page=$page&size=$size&sort=$sort")
    )

    suspend fun search(keyword: String, page: Int, size: Int = 50): VideoPage = parsePage(
        getJson("/api/search?q=${enc(keyword)}&page=$page&size=$size")
    )

    suspend fun ranks(type: String, page: Int, size: Int = 50): VideoPage {
        if (site == Site.NINE) return listing("paihang", page)
        if (site == Site.PEACH) return listing(when (type) {
            "recommend" -> "rankings/week"
            "potential" -> "rankings/rising"
            else -> "rankings"
        }, page)
        val data = getJson("/api/ranks/$type?page=$page&size=$size").optJSONObject("data")
            ?: return VideoPage(emptyList(), 1, 1)
        val arr = data.optJSONArray("items") ?: JSONArray()
        val pg = data.optJSONObject("pagination") ?: JSONObject()
        val items = ArrayList<Video>(arr.length())
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { items += parseVideo(it, rank = true) }
        }
        return VideoPage(items, pg.optInt("page", 1), pg.optInt("pages", 1))
    }

    suspend fun detail(id: String): Video {
        val data = getJson("/api/videos/${enc(id)}").optJSONObject("data")
            ?: throw IOException("详情为空")
        val video = parseVideo(data)
        if (site != Site.HG) return io {
            val category = data.optJSONArray("breadcrumb")?.optJSONObject(0)?.optString("url")?.trim('/')
            val route = if (site == Site.PEACH) "drama"
                else site.channels.firstOrNull { it.path == category }?.path ?: "duanju"
            val episodes = pages.episodes(getText("$SITE/$route/${enc(id)}/"))
                .ifEmpty { parseEpisodes(data) }.ifEmpty { listOf(Episode(1)) }
            video.copy(episodes = episodes, episodeCount = episodes.size, remarks = "共 ${episodes.size} 集")
        }
        val episodes = parseEpisodes(data)
        return video.copy(
            episodes = episodes.ifEmpty {
                (1..video.episodeCount).map { Episode(it) }
            }
        )
    }

    suspend fun topics(): List<Topic> {
        if (site == Site.PEACH) return io { pages.topics(getText("$SITE/topics/")) }
        val data = getJson("/api/topics").optJSONObject("data") ?: return emptyList()
        val arr = data.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<Topic>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out += Topic(
                slug = str(o, "slug"),
                title = cleanTitle(str(o, "title")),
                cover = absUrl(str(o, "cover")),
                count = o.optInt("video_count", 0)
            )
        }
        return out
    }

    suspend fun topicVideos(slug: String, page: Int, size: Int = 50): VideoPage {
        if (site == Site.PEACH) return listing("topic/$slug", page)
        val data = getJson("/api/topics/${enc(slug)}?page=$page&size=$size").optJSONObject("data")
            ?: return VideoPage(emptyList(), 1, 1)
        val videos = data.optJSONObject("videos") ?: return VideoPage(emptyList(), 1, 1)
        val arr = videos.optJSONArray("items") ?: JSONArray()
        val pg = videos.optJSONObject("pagination") ?: JSONObject()
        val items = ArrayList<Video>(arr.length())
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { items += parseVideo(it) }
        }
        return VideoPage(items, pg.optInt("page", 1), pg.optInt("pages", 1))
    }

    suspend fun posts(page: Int, size: Int = 50): PostPage {
        val data = getJson("/api/posts?page=$page&size=$size").optJSONObject("data")
            ?: return PostPage(emptyList(), 1, 1)
        val arr = data.optJSONArray("items") ?: JSONArray()
        val pg = data.optJSONObject("pagination") ?: JSONObject()
        val items = ArrayList<Post>(arr.length())
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { items += parsePost(it) }
        }
        return PostPage(items, pg.optInt("page", 1), pg.optInt("pages", 1))
    }

    suspend fun post(id: String): Post {
        val data = getJson("/api/posts/${enc(id)}").optJSONObject("data")
            ?: throw IOException("吃瓜详情为空")
        return parsePost(data)
    }

    private fun parsePage(root: JSONObject): VideoPage {
        val data = root.optJSONObject("data") ?: return VideoPage(emptyList(), 1, 1)
        val arr = data.optJSONArray("items") ?: JSONArray()
        val pg = data.optJSONObject("pagination") ?: JSONObject()
        val items = ArrayList<Video>(arr.length())
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { items += parseVideo(it) }
        }
        return VideoPage(items, pg.optInt("page", 1), pg.optInt("pages", 1))
    }

    private fun parseVideo(o: JSONObject, rank: Boolean = false): Video {
        val episodeCount = o.optInt("episode_count", 0)
        val totalEpisodes = o.optInt("total_episodes", 0)
        val baseRemarks = remarks(o)
        val finalRemarks = if (rank) {
            val metric = listOf(str(o, "metric_label"), str(o, "metric_value"))
                .filter { it.isNotBlank() && it != "null" }
                .joinToString(" ")
            listOfNotNull(
                o.optInt("rank", 0).takeIf { it > 0 }?.let { "#$it" },
                metric.takeIf { it.isNotBlank() },
                baseRemarks.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
        } else {
            baseRemarks
        }
        val tagsArr = o.optJSONArray("tags")
        val tags = if (tagsArr == null) emptyList() else (0 until tagsArr.length())
            .map { tagsArr.optString(it) }
            .filter { it.isNotBlank() }
        val counts = o.optJSONObject("counts")
        val createdAt = str(o, "created_at")
        return Video(
            id = str(o, "video_id").ifBlank { str(o, "id") },
            title = cleanTitle(str(o, "title")),
            cover = absUrl(str(o, "cover")),
            remarks = finalRemarks,
            score = o.optDouble("score", 0.0),
            desc = str(o, "description"),
            tags = tags,
            episodeCount = maxOf(episodeCount, totalEpisodes),
            finished = o.optBoolean("is_finished", false),
            author = o.optJSONObject("author")?.let { str(it, "name") } ?: "",
            year = createdAt.take(4),
            hot = counts?.optLong("hot", 0L) ?: o.optLong("hot", 0L),
            playCount = counts?.optLong("play", 0L) ?: 0L,
            likeCount = counts?.optLong("like", 0L) ?: 0L,
            collectCount = counts?.optLong("collect", 0L) ?: 0L
        )
    }

    private fun parseEpisodes(o: JSONObject): List<Episode> {
        val arr = o.optJSONArray("episodes") ?: return emptyList()
        val out = ArrayList<Episode>(arr.length())
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val num = e.optInt("ep_num", 0)
            if (num > 0) out += Episode(num, e.optInt("duration", 0))
        }
        return out.sortedBy { it.num }
    }

    private fun parsePost(o: JSONObject): Post = Post(
        id = str(o, "id"),
        title = cleanTitle(str(o, "title")),
        cover = absUrl(str(o, "cover")),
        created = str(o, "publish_time").ifBlank { str(o, "created_at") },
        author = o.optJSONObject("author")?.let { str(it, "name") } ?: "",
        content = str(o, "content")
    )

    private val cardStart = Regex("""data-track-item-id="(\d+)"""")
    private val cardTitle = Regex("""hg-drama-card__title[^>]*>(.*?)</h3>""", RegexOption.DOT_MATCHES_ALL)
    private val cardName = Regex("""data-track-item-name="([^"]+)"""")
    private val cardCover = Regex("""data-src="([^"]+)"""")
    private val cardSrc = Regex("""src="([^"]+)"""")
    private val cardEpisode = Regex("""hg-drama-card__episode[^>]*>([^<]+)<""")
    private val cardScore = Regex("""hg-drama-card__score[^>]*>([\d.]+)""")
    private val cardTag = Regex("""class="hg-tag"[^>]*>([^<]+)<""")
    private val episodeNumber = Regex("""(\d+)""")
    private val titleMarkup = Regex("<[^>]+>")
    private val titleSuffix = Regex("""[-–—|]\s*黄果短剧(吃瓜社区|社区)?\s*$""")
    private val titleAuthor = Regex("""黄果吃瓜侠\s*[·•]\s*\d{4}-\d{2}-\d{2}\s*[·•]\s*\S*""")
    private val titleSpace = Regex("""\s+""")

    private fun parseHtmlVideoCards(html: String): List<Video> {
        val starts = cardStart.findAll(html).toList()
        val out = ArrayList<Video>(starts.size)
        for (index in starts.indices) {
            val start = starts[index].range.first
            val end = starts.getOrNull(index + 1)?.range?.first ?: minOf(html.length, start + 9000)
            val block = html.substring(start, end)
            val id = starts[index].groupValues[1]
            val title = cleanTitle(
                cardTitle.find(block)?.groupValues?.get(1)
                    ?: cardName.find(block)?.groupValues?.get(1)
                    ?: ""
            )
            if (title.isBlank()) continue
            val cover = cardCover.find(block)?.groupValues?.get(1)
                ?: cardSrc.find(block)?.groupValues?.get(1) ?: ""
            val episode = cleanTitle(
                cardEpisode.find(block)?.groupValues?.get(1) ?: ""
            )
            val score = cardScore.find(block)
                ?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
            val tags = cardTag.findAll(block)
                .map { cleanTitle(it.groupValues[1]) }
                .filter { it.isNotBlank() }
                .take(3)
                .toList()
            val episodeCount = episodeNumber.find(episode)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val finished = episode.contains("全") || episode.contains("完结")
            val remarks = listOf(episode, if (score > 0) "${score}分" else "")
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            out += Video(
                id = id,
                title = title,
                cover = absUrl(cover),
                remarks = remarks,
                score = score,
                tags = tags,
                episodeCount = episodeCount,
                finished = finished
            )
        }
        return out.distinctBy { it.id }
    }

    private fun parseHtmlPosts(html: String): List<Post> {
        val starts = Regex("""data-track-item-id="\d+"""").findAll(html)
            .map { it.range.first }.toList()
        val out = ArrayList<Post>(starts.size)
        for (index in starts.indices) {
            val end = if (index + 1 < starts.size) starts[index + 1]
            else minOf(html.length, starts[index] + 7000)
            if (end <= starts[index]) continue
            val block = html.substring(starts[index], end)
            val id = cardStart.find(block)?.groupValues?.get(1)
                ?: Regex("""/archives/(\d+)/""").find(block)?.groupValues?.get(1)
                ?: continue
            val title = cleanTitle(
                Regex("""hg-cate-feed__title[^>]*>(.*?)</h3>""", RegexOption.DOT_MATCHES_ALL)
                    .find(block)?.groupValues?.get(1) ?: ""
            )
            if (title.isBlank()) continue
            val cover = cardCover.find(block)?.groupValues?.get(1) ?: ""
            val author = cleanTitle(
                Regex("""hg-cate-feed__author[^>]*>(.*?)</span>""", RegexOption.DOT_MATCHES_ALL)
                    .find(block)?.groupValues?.get(1) ?: ""
            )
            val date = cleanTitle(
                Regex("""hg-cate-feed__date[^>]*>(.*?)</span>""", RegexOption.DOT_MATCHES_ALL)
                    .find(block)?.groupValues?.get(1) ?: ""
            )
            val intro = cleanTitle(
                Regex("""hg-cate-feed__intro[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
                    .find(block)?.groupValues?.get(1) ?: ""
            )
            out += Post(
                id = id,
                title = title,
                cover = absUrl(cover),
                created = date,
                author = author,
                content = intro
            )
        }
        return out.distinctBy { it.id }
    }

    private fun remarks(o: JSONObject): String {
        val parts = mutableListOf<String>()
        val episodeCount = o.optInt("episode_count", 0)
        val totalEpisodes = o.optInt("total_episodes", 0)
        if (o.optBoolean("is_finished", false)) {
            val n = if (totalEpisodes > 0) totalEpisodes else episodeCount
            parts += if (n > 0) "全${n}集" else "已完结"
        } else if (episodeCount > 0) {
            parts += "更新至${episodeCount}集"
        }
        val score = o.optDouble("score", 0.0)
        if (score > 0) parts += "${score}分"
        return parts.joinToString(" · ")
    }

    private fun cleanTitle(raw: String): String {
        var t = raw.replace(titleMarkup, " ")
        t = t.replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"")
        t = t.replace("全集在线观看", "")
        t = t.replace(titleSuffix, "")
        t = t.replace(titleAuthor, "")
        t = t.replace("吃瓜社区", "")
        return t.replace(titleSpace, " ").trim()
    }

    private fun str(o: JSONObject, key: String): String {
        if (!o.has(key) || o.isNull(key)) return ""
        return o.optString(key)
    }

    fun absUrl(url: String): String = when {
        url.isBlank() -> ""
        url.startsWith("//") -> "https:$url"
        url.startsWith("/") -> SITE + url
        else -> url
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}

internal suspend fun Call.awaitText(prefix: String = ""): String = suspendCancellableCoroutine { result ->
    result.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = result.resumeWith(Result.failure(e))

        override fun onResponse(call: Call, response: Response) {
            result.resumeWith(runCatching {
                response.use {
                    if (!it.isSuccessful) throw IOException("${prefix}HTTP ${it.code}")
                    it.body?.string().orEmpty()
                }
            })
        }
    })
}
