package com.wlgh.hgtv.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.wlgh.hgtv.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.resume
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * 封面不是普通图片：源站下发 AES-CBC 密文，需要按二进制解密后再判断图片魔数。
 * 少数封面本身是明文，直接解码。
 *
 * 性能策略：
 *  - 内存 LruCache 按字节数计算，避免大图挤爆内存；
 *  - 下载/解密后落盘缓存，二次进入首页不再走网络；
 *  - 同一 URL 并发请求合并，避免同一张封面重复下载；
 *  - 限制并行下载和解码，最后一个使用者离开时取消请求。
 */
object CoverLoader {
    private const val KEY = "f5d965df75336270"
    private const val IV = "97b60394abc2fbe1"
    private val isTv = BuildConfig.FLAVOR == "tv"
    private const val DISK_LIMIT = 48L * 1024 * 1024

    private val client = OkHttpClient.Builder()
        .dispatcher(okhttp3.Dispatcher().apply {
            maxRequests = if (isTv) 4 else 8
            maxRequestsPerHost = maxRequests
        })
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    // 网络等待不占解码线程，磁盘命中也不用等前一屏的下载。
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(if (isTv) 2 else 4))
    private class Pending(val task: Deferred<Bitmap?>, var readers: Int = 0)
    private val inFlight = mutableMapOf<String, Pending>()

    private val diskLock = Any()
    private var disk: CoverDiskCache? = null
    @Volatile private var generation = 0L

    private val cache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 6).toInt().coerceAtLeast(16 * 1024 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }

    fun init(context: Context) {
        val dir = File(context.cacheDir, "cover_cache")
        scope.launch {
            synchronized(diskLock) {
                if (disk == null) {
                    disk = CoverDiskCache(dir, DISK_LIMIT).also { it.initialize() }
                }
            }
        }
    }

    data class CacheSize(val memory: Long, val disk: Long)

    suspend fun cacheSize(clear: Boolean = false): CacheSize = kotlinx.coroutines.withContext(Dispatchers.IO) {
        synchronized(diskLock) {
            if (clear) {
                // 清理前已在下载的封面可继续展示，但不能写回缓存。
                generation++
                cache.evictAll()
            }
            val bytes = if (clear) disk?.clear() else disk?.size()
            CacheSize(cache.size().toLong(), bytes ?: 0L)
        }
    }

    fun peek(site: Site, url: String): Bitmap? = cache.get(site.storageKey(url))

    suspend fun load(site: Site, url: String): Bitmap? {
        if (url.isBlank()) return null
        val key = site.storageKey(url)
        peek(site, url)?.let { return it }
        val request = synchronized(inFlight) {
            inFlight.getOrPut(key) {
                val version = generation
                Pending(scope.async { fetch(site, url, key, version) })
            }.also { it.readers++ }
        }
        try {
            return request.task.await()
        } finally {
            val unused = synchronized(inFlight) {
                request.readers--
                if (request.readers == 0) inFlight.remove(key) else null
            }
            unused?.task?.cancel()
        }
    }

    private suspend fun fetch(site: Site, url: String, key: String, version: Long): Bitmap? {
        cache.get(key)?.let { return it }
        val name = fileName(key)
        val cached = runCatching { synchronized(diskLock) { disk?.read(name) } }
            .getOrNull()?.let { decodeScaled(it) }
        val bitmap = cached ?: run {
            val raw = download(site, url) ?: return null
            val bytes = if (isImage(raw)) raw else decrypt(raw) ?: return null
            val decoded = decodeScaled(bytes) ?: return null
            synchronized(diskLock) {
                if (version == generation) runCatching { disk?.write(name, bytes) }
            }
            decoded
        }
        if (isTv) bitmap.prepareToDraw()
        synchronized(diskLock) {
            if (version == generation) cache.put(key, bitmap)
        }
        return bitmap
    }

    private suspend fun download(site: Site, url: String): ByteArray? = suspendCancellableCoroutine { result ->
        val call = try {
            client.newCall(Request.Builder()
                .url(url)
                .header("User-Agent", Api.UA)
                .header("Referer", site.url + "/")
                .build())
        } catch (_: IllegalArgumentException) {
            result.resume(null)
            return@suspendCancellableCoroutine
        }
        result.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = result.resume(null)

            override fun onResponse(call: Call, response: Response) {
                val bytes = runCatching {
                    response.use { if (it.isSuccessful) it.body?.bytes() else null }
                }.getOrNull()
                result.resume(bytes)
            }
        })
    }

    private fun fileName(url: String): String {
        val digest = MessageDigest.getInstance("MD5")
            .digest(url.toByteArray(Charsets.UTF_8))
            .let { bytes ->
                val digits = "0123456789abcdef"
                buildString(32) {
                    for (byte in bytes) {
                        append(digits[(byte.toInt() ushr 4) and 15])
                        append(digits[byte.toInt() and 15])
                    }
                }
            }
        return "$digest.img"
    }

    private fun decodeScaled(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        if (isTv) {
            // 列表海报约 240–320 像素宽，避免在电视上解码接近千像素的原图。
            while (bounds.outWidth / sample > 640 || bounds.outHeight / sample > 960) sample *= 2
        } else {
            while (bounds.outWidth / (sample * 2) >= 480) sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }.getOrNull()
    }

    private fun isImage(b: ByteArray): Boolean {
        if (b.size < 4) return false
        val jpeg = b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()
        val png = b[0] == 0x89.toByte() && b[1] == 0x50.toByte() && b[2] == 0x4E.toByte()
        val webp = b.size >= 12 && b[0] == 0x52.toByte() && b[1] == 0x49.toByte() && b[8] == 0x57.toByte()
        val gif = b[0] == 0x47.toByte() && b[1] == 0x49.toByte() && b[2] == 0x46.toByte()
        return jpeg || png || webp || gif
    }

    private fun decrypt(b: ByteArray): ByteArray? {
        if (b.isEmpty() || b.size % 16 != 0) return null
        return try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(KEY.toByteArray(Charsets.US_ASCII), "AES"),
                IvParameterSpec(IV.toByteArray(Charsets.US_ASCII))
            )
            cipher.doFinal(b).takeIf { isImage(it) }
        } catch (_: Exception) {
            null
        }
    }
}
