package com.wlgh.hgtv.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class CallCancellationTest {
    @Test fun cancellingEpisodeRequestCancelsTransportAndIgnoresLateCallback() = runBlocking {
        val started = CompletableDeferred<Callback>()
        val request = Request.Builder().url("https://example.invalid/").build()
        val delegate = OkHttpClient().newCall(request)
        val call = object : Call by delegate {
            override fun enqueue(responseCallback: Callback) {
                started.complete(responseCallback)
            }
        }
        val job = launch { call.awaitText() }
        val callback = started.await()
        job.cancelAndJoin()
        assertTrue(delegate.isCanceled())
        callback.onFailure(call, IOException("cancelled"))
    }
}
