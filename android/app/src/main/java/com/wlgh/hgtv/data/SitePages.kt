package com.wlgh.hgtv.data

import java.io.IOException

/** 91 和黄桃的片单、选集均由服务端渲染。 */
internal class SitePages(private val site: Site) {
    private val tracked = Regex("""data-track-item-id="(\d+)"\s+data-track-item-type="(video|comic|novel)"[^>]*data-track-item-name="([^"]*)"""")
    private val src = Regex("""data-src="([^"]+)"""")
    private val eps = Regex("""class="eps-flag">([^<]+)""")
    private val count = Regex("""(\d+)\s*集""")
    private val score = Regex("""class="(?:card-)?score">(.*?)</(?:em|span)>""", RegexOption.DOT_MATCHES_ALL)
    private val number = Regex("""[\d.]+""")
    private val markup = Regex("<[^>]*>")
    private fun clean(s: String) = s.replace(markup, "").replace("&amp;", "&")
        .replace("&#34;", "\"").replace("&#39;", "'").replace("&quot;", "\"").replace("&nbsp;", " ").trim()

    private fun cover(block: String): String {
        val url = clean(src.find(block)?.groupValues?.get(1).orEmpty())
        return when {
            url.startsWith("//") -> "https:" + url
            url.startsWith("/") -> site.url + url
            else -> url
        }
    }

    private fun blocks(html: String, marker: Regex): List<Pair<List<String>, String>> {
        val matches = marker.findAll(html).toList()
        return matches.mapIndexed { i, match ->
            match.groupValues to html.substring(match.range.first, matches.getOrNull(i + 1)?.range?.first ?: html.length)
        }
    }

    fun cards(html: String, kind: String = "video"): List<Video> =
        blocks(html, tracked).mapNotNull { (fields, block) ->
            if (fields[2] != kind) return@mapNotNull null
            val card = block.take(6000)
            val status = eps.find(card)?.groupValues?.get(1).orEmpty()
            val rating = score.find(card)?.let { number.find(clean(it.groupValues[1]))?.value?.toDoubleOrNull() } ?: 0.0
            Video(fields[1], clean(fields[3]), cover(card), status, score = rating,
                episodeCount = count.find(status)?.groupValues?.get(1)?.toIntOrNull() ?: 0,
                finished = "全" in status || "完结" in status)
        }.distinctBy { it.id }

    fun page(html: String, page: Int, path: String, kind: String = "video"): VideoPage {
        val items = if (path == "novels") {
            blocks(html, Regex("""<a href="/novel/(\d+)/">""")).mapNotNull { (fields, block) ->
                val title = block.substringBefore("</a>").substringAfter("<h3>", "").substringBefore("</h3>")
                if (title.isBlank()) null else Video(fields[1], clean(title), cover(block), "小说")
            }.distinctBy { it.id }
        } else cards(html.substringBefore("id=\"cross-links-title\""), kind)
        val pages = Regex("""data-pages="(\d+)"""").find(html)?.groupValues?.get(1)?.toIntOrNull()
            ?: Regex("""href="/${Regex.escape(path)}/(?:page/)?(\d+)/"""").findAll(html)
                .mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: page
        return VideoPage(items, page, pages.coerceAtLeast(page))
    }

    fun home(html: String): SiteHome {
        val days = mutableListOf<Shelf>()
        val shelves = mutableListOf<Shelf>()
        var today = 0
        for ((fields, block) in blocks(html, Regex("""<h2>(.*?)</h2>"""))) {
            val title = clean(fields[1]).removePrefix("🔥").trim()
            if (title == "追剧日历") {
                blocks(block, Regex("""data-calendar-day="([\d-]+)"[^>]*>""")).forEach { (day, body) ->
                    if ("hidden" !in day[0]) today = days.size
                    days += Shelf(day[1].takeLast(5).replace("-", "/"), cards(body))
                }
            } else {
                val items = cards(block)
                if (items.isNotEmpty()) shelves += Shelf(title, items)
            }
        }
        val picks = if (site == Site.NINE) {
            blocks(html, Regex("""<article class="sh-slide[^"]*"""")).mapNotNull { (_, block) ->
                val slide = block.substringBefore("</article>")
                val id = Regex("""class="sh-btn" href="/[^/]+/(\d+)""").find(slide)?.groupValues?.get(1)
                    ?: return@mapNotNull null
                val title = slide.substringAfter("class=\"sh-title\">", "").substringBefore("</h3>")
                Video(id, clean(title), cover(slide.substringAfter("class=\"sh-poster\"")), "官方推荐")
            }
        } else {
            Regex("""class="hero-card[^"]*"[^>]*data-url="/drama/(\d+)/"[^>]*data-title="([^"]+)"[^>]*data-cover="([^"]+)"""")
                .findAll(html).map { match ->
                    val (_, id, title, image) = match.groupValues
                    Video(id, clean(title), clean(image), "精选推荐")
                }.toList()
        }
        if (shelves.isEmpty() && picks.isEmpty()) throw IOException("首页暂无内容，请稍后重试")
        return SiteHome(picks.distinctBy { it.id }, shelves, days, today)
    }

    fun episodes(html: String): List<Episode> {
        val grid = if (site == Site.NINE) html.substringAfter("class=\"ep-grid\"", "")
            else html.substringAfter("id=\"nineEpisodeGrid\"", "")
        val body = grid.substringBefore("</div>")
        val numbers = if (site == Site.NINE) Regex(""">(\d+)</a>""") else Regex("""title="第\s*(\d+)\s*集"""")
        val actual = numbers.findAll(body).mapNotNull { it.groupValues[1].toIntOrNull() }
            .filter { it > 0 }.distinct().sorted().map { Episode(it) }.toList()
        val total = Regex("""data-total="(\d+)"""").find(body)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        return if (total in (actual.size + 1)..5000) (1..total).map { Episode(it) } else actual
    }

    fun topics(html: String) = blocks(html, Regex("""class="topic-card[^"]*" href="/topic/([^/]+)/""""))
        .mapNotNull { (fields, block) ->
            val card = block.substringBefore("</a>")
            val title = clean(card.substringAfter("<h2>", "").substringBefore("</h2>"))
            if (title.isBlank()) null else Topic(fields[1], title, cover(card),
                Regex("""(\d+) 部作品""").find(card)?.groupValues?.get(1)?.toIntOrNull() ?: 0)
        }

    fun tags(html: String) = Regex("""href="/biaoqian/([^/]+)/"[^>]*>([^<]+)""").findAll(html)
        .map { Tag(clean(it.groupValues[2]), it.groupValues[1]) }.distinctBy { it.slug }.toList()

    fun chapter(html: String, path: String): Chapter {
        val pages = Regex("""<img class="comic-page[^"]*"[^>]+>""").findAll(html).map {
            val ratio = Regex("""width="(\d+)" height="(\d+)"""").find(it.value)?.groupValues
            val aspect = if (ratio == null) 0.7f else ratio[1].toFloat() / ratio[2].toFloat().coerceAtLeast(1f)
            cover(it.value) to aspect.coerceIn(0.1f, 4f)
        }.toList()
        val article = html.substringAfter("<article class=\"novel\"", html.substringAfter("<article class=\"reader-content\"", ""))
            .substringBefore("</article>")
        val text = Regex("""<p[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL).findAll(article)
            .map { clean(it.groupValues[1]) }.filter { it.isNotBlank() }.toList()
        if (pages.isEmpty() && text.isEmpty()) throw IOException("本章暂无可读内容")
        val chapters = Regex("""href="/${Regex.escape(path)}/(\d+)/"""").findAll(html)
            .mapNotNull { it.groupValues[1].toIntOrNull() }.distinct().sorted().toList()
        return Chapter(text, pages, chapters)
    }
}

data class Chapter(val paragraphs: List<String>, val images: List<Pair<String, Float>>, val chapters: List<Int>)
