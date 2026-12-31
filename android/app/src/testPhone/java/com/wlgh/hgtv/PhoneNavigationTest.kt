package com.wlgh.hgtv

import com.wlgh.hgtv.data.Video
import com.wlgh.hgtv.data.VideoPage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PhoneNavigationTest {
    private val video = Video("a", "标题", "", "")

    @Test fun returningFromHistoryDoesNotAutoPlayAgain() {
        val detail = PhoneRoute.Detail(video.id, video.title, 7)
        val stack = mutableListOf<PhoneRoute>(PhoneRoute.Home, detail)
        stack.startPlayer(detail, video, 7)
        assertEquals(PhoneRoute.Player(video, 7), stack.removeAt(stack.lastIndex))
        val returned = stack.last() as PhoneRoute.Detail
        assertNull(returned.startEp)
        stack.startPlayer(detail, video, 7)
        assertSame(returned, stack.last())
        stack.startPlayer(returned, video, 9)
        assertEquals(PhoneRoute.Player(video, 9), stack.last())
    }

    @Test fun backPreservesSearchAndOnlyNewKeywordsResetPaging() = runBlocking {
        val search = PhoneRoute.Search("标题")
        val grid = search.grid
        grid.pager.loadNext { VideoPage(listOf(video), it, 3) }
        val stack = mutableListOf<PhoneRoute>(search, PhoneRoute.Detail(video.id, video.title))
        stack.removeAt(stack.lastIndex)
        val returned = stack.last() as PhoneRoute.Search
        assertSame(grid, returned.grid)
        assertEquals("标题", returned.query)
        returned.query = " 标题 "
        returned.submit()
        assertEquals(2, returned.grid.pager.state.value.nextPage)
        returned.query = "下一个"
        returned.submit()
        assertNotSame(grid, returned.grid)
        assertEquals(1, returned.grid.pager.state.value.nextPage)
        assertTrue(returned.grid.pager.state.value.items.isEmpty())
    }
}
