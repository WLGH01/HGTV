package com.wlgh.hgtv.data

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CoverDiskCacheTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun trimsDuringUseAndOnlyClearsCovers() {
        val dir = folder.root
        val cache = CoverDiskCache(dir, 100)
        cache.initialize()
        val unrelated = folder.newFile("update.apk").apply { writeBytes(ByteArray(200)) }
        cache.write("old.img", ByteArray(40))
        assertTrue(dir.resolve("old.img").setLastModified(100000L))
        cache.write("new.img", ByteArray(40))
        cache.write("new.img", ByteArray(60))
        assertNotNull(cache.read("old.img"))
        cache.write("more.img", ByteArray(20))
        assertNull(cache.read("old.img"))
        assertEquals(80L, cache.size())
        cache.write("oversize.img", ByteArray(101))
        assertFalse(dir.resolve("oversize.img").exists())
        assertEquals(0L, cache.clear())
        assertEquals(200L, unrelated.length())
    }

    @Test fun trimsExistingCacheAndRecoversFromSystemEviction() {
        val dir = folder.newFolder()
        dir.resolve("a.img").writeBytes(ByteArray(60))
        dir.resolve("b.img").writeBytes(ByteArray(60))
        val cache = CoverDiskCache(dir, 100)
        cache.initialize()
        assertEquals(60L, cache.size())
        dir.listFiles()!!.single().delete()
        cache.write("fresh.img", ByteArray(80))
        assertEquals(80L, cache.size())
        assertEquals(80, cache.read("fresh.img")?.size)
    }
}
