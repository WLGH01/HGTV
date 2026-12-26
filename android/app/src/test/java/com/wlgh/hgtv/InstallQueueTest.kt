package com.wlgh.hgtv

import kotlinx.coroutines.*
import org.junit.Assert.assertEquals
import org.junit.Test

class InstallQueueTest {
    private val queue = InstallQueue()
    private val request = InstallRequest(1035)
    private var ready: Int? = request.code
    private var allowed = true
    private var hasSettings = true
    private var settings = 0
    private var denied = 0
    private val launches = mutableListOf<InstallRequest>()

    private fun CoroutineScope.resume() = launch(start = CoroutineStart.UNDISPATCHED) {
        queue.foreground({ ready }, { allowed }, { settings++; hasSettings }, { denied++ }) {
            launches.add(it)
        }
    }

    @Test fun downloadInBackgroundWaitsForForegroundAndOnlyLaunchesOnce() = runBlocking {
        queue.submit(request)
        assertEquals(0, launches.size)
        resume().cancelAndJoin()
        resume().cancelAndJoin()
        assertEquals(listOf(request), launches)
    }

    @Test fun permissionGrantContinuesTheRequestedInstallMode() = runBlocking {
        allowed = false
        val retry = request.copy(compatibility = true)
        queue.submit(retry)
        resume().cancelAndJoin()
        assertEquals(1, settings)
        assertEquals(0, launches.size)
        allowed = true
        resume().cancelAndJoin()
        assertEquals(listOf(retry), launches)
    }

    @Test fun decliningPermissionDoesNotReopenSettingsOrLaunch() = runBlocking {
        allowed = false
        queue.submit(request)
        repeat(3) { resume().cancelAndJoin() }
        assertEquals(1, settings)
        assertEquals(1, denied)
        assertEquals(0, launches.size)
    }

    @Test fun missingSettingsAllowsManualRetryWithoutRedownload() = runBlocking {
        allowed = false
        hasSettings = false
        val activity = resume()
        queue.submit(request)
        yield()
        assertEquals(1, denied)
        allowed = true
        queue.submit(request)
        yield()
        activity.cancelAndJoin()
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

    @Test fun newerVersionWhileInSettingsInvalidatesOldRequest() = runBlocking {
        allowed = false
        queue.submit(request)
        resume().cancelAndJoin()
        allowed = true
        ready = request.code + 1
        resume().cancelAndJoin()
        assertEquals(0, launches.size)
    }
}
