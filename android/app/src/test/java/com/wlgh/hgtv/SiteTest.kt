package com.wlgh.hgtv

import com.wlgh.hgtv.data.*
import org.junit.Assert.*
import org.junit.Test

class SiteTest {
    private val nine = SitePages(Site.NINE)
    private val peach = SitePages(Site.PEACH)
    private fun card(id: Int) = """<a data-track-item-id="$id" data-track-item-type="video" data-track-item-name="作品$id"><img data-src="/$id.jpg"><span class="eps-flag">更新中 · 6集</span></a>"""

    @Test fun defaultAndLegacyRecords() {
        assertEquals(Site.HG, Site.fromCode(null))
        assertEquals(Site.HG, Site.fromCode("unknown"))
        assertEquals("history", Site.HG.storageKey("history"))
        assertEquals(3, Site.entries.map { it.storageKey("favorites") }.distinct().size)
        Site.entries.forEach { assertEquals(it, Site.fromCode(it.code)) }
    }

    @Test fun calendarAndChannelsAreIndependent() {
        val feed = nine.home("""<h2><a>追剧日历</a></h2>
            <div data-calendar-day="2026-12-20" hidden>${card(1)}</div>
            <div data-calendar-day="2026-12-21">${card(2)}</div>
            <h2>真人剧</h2>${card(3)}${card(3)}""")
        assertEquals(1, feed.today)
        assertEquals("2", feed.days[feed.today].videos.single().id)
        assertEquals("3", feed.shelves.single().videos.single().id)
    }

    @Test fun sourceSpecificPagingAndRelativeCovers() {
        val page = peach.page(card(7) + """<a href="/ai-duanju/8/">8</a>""", 2, "ai-duanju")
        assertEquals(8, page.pages)
        assertEquals("https://aihuangdou.com/7.jpg", page.items.single().cover)
        assertEquals(6, page.items.single().episodeCount)
        assertEquals(12, nine.page(card(7) + """<nav data-pages="12">""", 1, "duanju").pages)
        assertEquals(5, nine.page(card(7) + """<a href="/manju/page/5/">""", 1, "manju").pages)
    }

    @Test fun episodeOrderAndBoundaries() {
        val episodes = nine.episodes("""<div class="ep-grid"><a>1</a><a>3</a></div><a>4</a>""")
        assertEquals(3, episodes.adjacent(1, true))
        assertEquals(1, episodes.adjacent(3, false))
        assertNull(episodes.adjacent(1, false))
        assertNull(episodes.adjacent(3, true))
        assertEquals(10, peach.episodes("""<div id="nineEpisodeGrid" data-total="10"></div>""").size)
    }
}
