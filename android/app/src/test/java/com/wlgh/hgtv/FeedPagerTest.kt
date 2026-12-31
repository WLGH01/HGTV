package com.wlgh.hgtv

import com.wlgh.hgtv.data.Video
import com.wlgh.hgtv.data.VideoPage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class FeedPagerTest {
    private fun page(number: Int, pages: Int, vararg ids: String) =
        VideoPage(ids.map { Video(it, it, "", "") }, number, pages)

    @Test fun prefetchUsesTwoRowsAndWaitsForLayout() {
        assertTrue(nearGridEnd(-1, 0, 5))
        assertFalse(nearGridEnd(-1, 4, 5))
        assertFalse(nearGridEnd(27, 39, 5))
        assertTrue(nearGridEnd(28, 39, 5))
        assertTrue(nearGridEnd(18, 39, 10))
    }

    @Test fun repeatedKeysWhileWaitingDoNotSkipPages() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val calls = mutableListOf<Int>()
        val pager = FeedPager<Video> { it.id }
        val request: suspend (Int) -> VideoPage = { number ->
            calls.add(number)
            started.complete(Unit)
            release.await()
            page(number, 2, number.toString())
        }
        val inFlight = launch { pager.loadNext(request) }
        started.await()
        repeat(30) { pager.loadNext(request) }
        assertTrue(pager.state.value.loading)
        release.complete(Unit)
        inFlight.join()
        pager.loadNext(request)
        pager.loadNext(request)
        assertEquals(listOf(1, 2), calls)
        assertNull(pager.state.value.nextPage)
    }

    @Test fun failureKeepsCardsAndRetriesSamePage() = runBlocking {
        val calls = mutableListOf<Int>()
        val pager = FeedPager<Video> { it.id }
        val request: suspend (Int) -> VideoPage = { number ->
            calls.add(number)
            when (calls.size) {
                1 -> page(1, 2, "a", "b")
                2 -> throw IOException("timeout")
                else -> page(2, 2, "b", "c", "c")
            }
        }
        pager.loadNext(request)
        val first = pager.state.value.items
        pager.loadNext(request)
        assertNotNull(pager.state.value.error)
        assertEquals(first, pager.state.value.items)
        assertFalse(pager.state.value.loading)
        pager.loadNext(request)
        assertEquals(listOf(1, 2, 2), calls)
        assertEquals(listOf("a", "b", "c"), pager.state.value.items.map { it.id })
        assertNull(pager.state.value.error)
    }

    @Test fun cancelledRequestCanResumeOnReturn() = runBlocking {
        val started = CompletableDeferred<Unit>()
        var pause = true
        val pager = FeedPager<Video> { it.id }
        val request: suspend (Int) -> VideoPage = { number ->
            if (pause) {
                started.complete(Unit)
                CompletableDeferred<Unit>().await()
            }
            page(number, 1, "a")
        }
        val job = launch { pager.loadNext(request) }
        started.await()
        job.cancelAndJoin()
        assertEquals(PageState<Video>(), pager.state.value)
        pause = false
        pager.loadNext(request)
        assertEquals(1, pager.state.value.items.size)
    }

    @Test fun repeatedLastPageStopsFurtherRequests() = runBlocking {
        var requests = 0
        val pager = FeedPager<Video> { it.id }
        val request: suspend (Int) -> VideoPage = { number ->
            requests++
            page(number, 9, "a")
        }
        repeat(5) { pager.loadNext(request) }
        assertEquals(2, requests)
        assertNull(pager.state.value.nextPage)
    }
}
