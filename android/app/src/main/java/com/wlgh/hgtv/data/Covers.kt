package com.wlgh.hgtv.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 封面不是普通图片：源站下发 AES-CBC 密文，需要按二进制解密后再判断图片魔数。
 * 少数封面本身是明文，直接解码。
 *
 * 性能策略：
 *  - 内存 LruCache 按字节数计算，避免大图挤爆内存；
 *  - 下载/解密后落盘缓存，二次进入首页不再走网络；
 *  - 同一 URL 并发请求合并，避免同一张封面重复下载；
 *  - 解码时按最大 480px 宽降采样，显著降低解码耗时与内存抖动。
 */
object CoverLoader {
    private const val KEY = "f5d965df75336270"
    private const val IV = "97b60394abc2fbe1"
    private const val MAX_WIDTH = 480
    private const val DISK_LIMIT = 48L * 1024 * 1024

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = ConcurrentHashMap<String, Deferred<Bitmap?>>()

    @Volatile
    private var diskDir: File? = null

    private val cache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 6).toInt().coerceAtLeast(16 * 1024 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }

    fun init(context: Context) {
        if (diskDir != null) return
        val dir = File(context.cacheDir, "cover_cache")
        if (!dir.exists() && !dir.mkdirs()) return
        diskDir = dir
        scope.launch { trimDisk(dir) }
    }

    suspend fun load(url: String): Bitmap? {
        if (url.isBlank()) return null
        cache.get(url)?.let { return it }
        val deferred = synchronized(inFlight) {
            inFlight[url] ?: scope.async { fetch(url) }.also { task ->
                inFlight[url] = task
                task.invokeOnCompletion {
                    synchronized(inFlight) {
                        if (inFlight[url] === task) inFlight.remove(url)
                    }
                }
            }
        }
        return deferred.await()
    }

    private suspend fun fetch(url: String): Bitmap? {
        cache.get(url)?.let { return it }
        val cached = readDisk(url)?.let { decodeScaled(it) }
        val bitmap = cached ?: run {
            val bytes = download(url) ?: return null
            val decoded = decodeScaled(bytes) ?: return null
            writeDisk(url, bytes)
            decoded
        }
        cache.put(url, bitmap)
        return bitmap
    }

    private suspend fun download(url: String): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", Api.UA)
                .header("Referer", Api.SITE + "/")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val raw = response.body?.bytes() ?: return@withContext null
                if (isImage(raw)) raw else decrypt(raw)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readDisk(url: String): ByteArray? {
        val file = fileFor(url) ?: return null
        return runCatching {
            if (file.exists() && file.length() > 0) file.readBytes() else null
        }.getOrNull()
    }

    private fun writeDisk(url: String, bytes: ByteArray) {
        val file = fileFor(url) ?: return
        runCatching { file.writeBytes(bytes) }
    }

    private fun fileFor(url: String): File? {
        val dir = diskDir ?: return null
        val digest = MessageDigest.getInstance("MD5")
            .digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$digest.img")
    }

    private fun trimDisk(dir: File) {
        val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (file in files) {
            if (total <= DISK_LIMIT) break
            total -= file.length()
            file.delete()
        }
    }

    private fun decodeScaled(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_WIDTH) sample *= 2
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
