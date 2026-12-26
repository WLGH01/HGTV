package com.wlgh.hgtv

import com.wlgh.hgtv.data.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvHomeFocusTest {
    @Test fun visibleRowDoesNotMoveAtTopMiddleOrBottom() {
        for (top in listOf(0f, 95f, 240f)) {
            assertEquals(0f, HomeVerticalScrollSpec.calculateScrollDistance(top, 260f, 500f), 0f)
        }
    }

    @Test fun switchingRowsRevealsOnlyTheClippedPart() {
        assertEquals(-30f, HomeVerticalScrollSpec.calculateScrollDistance(-30f, 260f, 500f), 0f)
        assertEquals(40f, HomeVerticalScrollSpec.calculateScrollDistance(280f, 260f, 500f), 0f)
    }

    @Test fun evenAnOffscreenCaptionReservesSpaceForTheEntireRow() {
        val posters = List(12) { Video("$it", "标题", "", "全20集", episodeCount = 20) }
        val extra = Video("extra", "标题", "", "已完结")
        assertFalse(posters.needsPosterCaptionLine())
        assertTrue((posters + extra).needsPosterCaptionLine())
        assertFalse((posters + extra.copy(remarks = " ")).needsPosterCaptionLine())
    }
}
