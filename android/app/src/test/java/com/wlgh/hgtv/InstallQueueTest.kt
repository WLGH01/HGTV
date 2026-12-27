package com.wlgh.hgtv

import com.wlgh.hgtv.InstallRoute.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

class InstallQueueTest {
    private val queue = InstallQueue()
    private val request = InstallRequest(1039)
    private var ready: Int? = request.code
    private val launches = mutableListOf<InstallRequest>()

    private fun CoroutineScope.resume() = launch(start = CoroutineStart.UNDISPATCHED) {
        queue.foreground({ ready }) { launches.add(it) }
    }

    @Test fun downloadInBackgroundWaitsForForegroundAndOnlyLaunchesOnce() = runBlocking {
        queue.submit(request)
        assertEquals(0, launches.size)
        resume().cancelAndJoin()
        resume().cancelAndJoin()
        assertEquals(listOf(request), launches)
    }

    @Test fun ignoresStaleDownloadAfterVersionChangeOrCacheRemoval() = runBlocking {
        for (version in listOf(null, request.code + 1)) {
            ready = version
            queue.submit(request)
            resume().cancelAndJoin()
        }
        assertEquals(0, launches.size)
    }

    @Test fun returningFromInstallerNeedsAnotherClickToRetry() = runBlocking {
        queue.submit(request)
        resume().cancelAndJoin()
        val activity = resume()
        assertEquals(listOf(request), launches)
        queue.submit(request)
        yield()
        activity.cancelAndJoin()
        assertEquals(listOf(request, request), launches)
    }

    @Test fun tvOpensViewBeforeConsultingUnreliablePermissionReport() {
        val route = installRoute(VIEW, { it == VIEW }, { error("premature permission check") })
        assertEquals(VIEW, route)
    }

    @Test fun secondIntentAlsoGetsAChanceWithoutPermission() {
        val tries = mutableListOf<InstallRoute>()
        assertEquals(PACKAGE, installRoute(VIEW, { tries += it; it == PACKAGE }, { false }))
        assertEquals(listOf(VIEW, PACKAGE), tries)
    }

    @Test fun ifBothFailSessionRequiresPermission() {
        assertEquals(SESSION, installRoute(VIEW, { false }, { true }))
        assertEquals(SETTINGS, installRoute(VIEW, { false }, { false }))
    }

    @Test fun explicitRetrySkipsFailedView() {
        assertEquals(PACKAGE, installRoute(PACKAGE, { assertEquals(PACKAGE, it); true }, { true }))
        assertEquals(SESSION, installRoute(SESSION, { error("unexpected intent") }, { true }))
        assertEquals(SETTINGS, installRoute(SESSION, { error("unexpected intent") }, { false }))
        assertEquals(SETTINGS, installRoute(SETTINGS, { error("unexpected intent") }, { true }))
    }

    @Test fun inconsistentOrStaleManifestIsNotCurrent() {
        assertFalse(checkVersion(10, "1.0", 10, "1.0"))
        assertTrue(checkVersion(10, "1.0", 11, "1.1"))
        assertThrows(IllegalStateException::class.java) { checkVersion(10, "1.0", 9, "0.9") }
        assertThrows(IllegalStateException::class.java) { checkVersion(10, "1.0", 10, "1.1") }
    }

    @Test fun exportUsesSameDigestAsPrivateCache() {
        val apk = File.createTempFile("test", ".apk")
        try {
            apk.writeBytes(ByteArray(131073) { it.toByte() })
            val copy = ByteArrayOutputStream()
            assertEquals(copyAndHash(apk), copyAndHash(apk, copy))
            assertArrayEquals(apk.readBytes(), copy.toByteArray())
        } finally { apk.delete() }
    }
}
