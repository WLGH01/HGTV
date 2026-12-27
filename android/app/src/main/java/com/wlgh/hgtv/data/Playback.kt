package com.wlgh.hgtv.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 原生直连源站解析播放地址，不再依赖已下线的第三方 Cloudflare Worker。
 *
 * 优先走源站 dx150-edge-v1 加密协议（ECDH P-256 + HKDF-SHA256 + AES-256-GCM），
 * 失败时自动回退到 /api/videos/{id}/play 接口。
 */
class Playback(private val site: Site) {
    private companion object {
        const val DX_PROTOCOL = "dx150-edge-v1"
        const val DX_SCOPE = "playback"
        const val DX_ENDPOINT = "/api/playback/request"
    }
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val sessionMutex = Mutex()

    private class DxSession(
        val info: String,
        val kid: String,
        val sid: String,
        val timeOffsetSec: Long,
        val expiresAtLocalSec: Long,
        val reqKey: ByteArray,
        val resKey: ByteArray,
        var seq: Int = 0
    )

    @Volatile
    private var cachedSession: DxSession? = null

    suspend fun resolve(id: String, ep: Int): PlayInfo = withContext(Dispatchers.IO) {
        // 91 与黄桃在公开的分集接口直接返回播放清单。
        if (site != Site.HG) {
            val response = postJson("${site.url}/api/videos/$id/episodes/$ep/playback", "{}")
            return@withContext response.optJSONObject("data")?.let { parseStream(it, site.code) }
                ?: throw IOException(response.optString("msg").ifBlank { "未取到播放地址" })
        }
        var lastError: Exception? = null
        // 1. 优先直连源站 dx150-edge-v1（若缓存会话失效自动重握一次）
        for (attempt in 0..1) {
            ensureActive()
            try {
                val info = resolveViaDx(id, ep)
                if (info != null && info.url.isNotBlank()) return@withContext info
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                cachedSession = null
            }
        }
        ensureActive()
        // 2. 兜底走 /api/videos/{id}/play
        try {
            val fallback = resolveViaLegacyApi(id, ep)
            if (fallback != null && fallback.url.isNotBlank()) return@withContext fallback
        } catch (e: Exception) {
            if (lastError == null) lastError = e
        }
        throw lastError ?: IOException("未取到播放地址")
    }

    private suspend fun resolveViaDx(id: String, ep: Int): PlayInfo? {
        val nowSec = System.currentTimeMillis() / 1000L
        val (session, seq, ts) = sessionMutex.withLock {
            var s = cachedSession
            if (s == null || s.expiresAtLocalSec <= nowSec + 10L) {
                s = openDxSession()
                cachedSession = s
            }
            s.seq += 1
            Triple(s, s.seq, nowSec + s.timeOffsetSec)
        }

        val packet = JSONObject()
            .put("method", "POST")
            .put("path", "/api/videos/$id/episodes/$ep/playback")
            .put("body", b64("{}".toByteArray(Charsets.UTF_8)))
            .put("content_type", "application/json")
            .put("visitor_id", "")

        val payloadBytes = JSONObject().put("request", packet).toString().toByteArray(Charsets.UTF_8)
        val iv = dxNonce(seq)
        val aadReq = "${session.info}\nreq\n$seq\n$ts".toByteArray(Charsets.UTF_8)
        val ciphertext = aesGcmEncrypt(session.reqKey, iv, aadReq, payloadBytes)

        val reqBody = JSONObject()
            .put("v", 1)
            .put("type", "call")
            .put("kid", session.kid)
            .put("sid", session.sid)
            .put("seq", seq)
            .put("ts", ts)
            .put("ciphertext", b64u(ciphertext))
            .toString()

        val respJson = postJson("${site.url}$DX_ENDPOINT", reqBody)
        val respCipher = ub64u(respJson.optString("ciphertext"))
        val aadRes = "${session.info}\nres\n$seq\n$ts".toByteArray(Charsets.UTF_8)
        val plainBytes = aesGcmDecrypt(session.resKey, iv, aadRes, respCipher)
        val inner = JSONObject(String(plainBytes, Charsets.UTF_8))
        val innerStatus = inner.optInt("status", 0)
        if (innerStatus != 200) {
            throw IOException("播放解析返回 HTTP $innerStatus")
        }

        val innerBodyText = String(ub64(inner.optString("body")), Charsets.UTF_8)
        val data = JSONObject(innerBodyText).optJSONObject("data") ?: return null
        return parseStream(data, "dx150-direct")
    }

    private fun parseStream(data: JSONObject, source: String): PlayInfo? {
        val streams = data.optJSONObject("streams") ?: return null
        val url = cleanStreamUrl(
            streams.optString("main").ifBlank { streams.optString("preview") }
        )
        if (url.isBlank()) return null

        val headers = mutableMapOf<String, String>()
        val cdn = data.optJSONObject("cdn")
        if (cdn != null && cdn.optBoolean("m3u8Enabled", false)) {
            val authKey = cdn.optString("authKey")
            val authVal = cdn.optString("authValue")
            if (authKey.isNotBlank() && authVal.isNotBlank()) {
                headers[authKey] = authVal
            }
        }

        return PlayInfo(
            url = url,
            source = source,
            declaredDuration = data.optInt("durationSeconds", data.optInt("duration", 0)),
            headers = headers
        )
    }

    private fun openDxSession(): DxSession {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val pair = kpg.generateKeyPair()
        val clientPub = pair.public as ECPublicKey
        val clientPubRaw = encodeUncompressedPoint(clientPub)

        val helloReq = JSONObject()
            .put("v", 1)
            .put("type", "hello")
            .put("client_pub", b64u(clientPubRaw))
            .toString()

        val hello = postJson("${site.url}$DX_ENDPOINT", helloReq)
        if (hello.optInt("v", 0) != 1 || hello.optString("type") != "hello") {
            throw IOException("握手响应异常")
        }

        val serverPubRaw = ub64u(hello.optString("server_pub"))
        val serverPub = decodeUncompressedPoint(serverPubRaw, clientPub)

        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(pair.private)
        ka.doPhase(serverPub, true)
        val shared = ka.generateSecret()

        val salt = ub64u(hello.optString("salt"))
        val site = hello.optString("site")
        val kid = hello.optString("kid")
        val sid = hello.optString("sid")
        val info = listOf(DX_PROTOCOL, DX_SCOPE, site, kid, sid).joinToString("\n")

        val reqKey = hkdfSha256(shared, salt, "$info\nreq".toByteArray(Charsets.UTF_8), 32)
        val resKey = hkdfSha256(shared, salt, "$info\nres".toByteArray(Charsets.UTF_8), 32)

        val localNow = System.currentTimeMillis() / 1000L
        val serverTime = hello.optLong("server_time", localNow)
        val expiresAt = hello.optLong("expires_at", serverTime + 300L)
        return DxSession(
            info = info,
            kid = kid,
            sid = sid,
            timeOffsetSec = serverTime - localNow,
            expiresAtLocalSec = localNow + (expiresAt - serverTime).coerceAtLeast(30L),
            reqKey = reqKey,
            resKey = resKey
        )
    }

    private fun resolveViaLegacyApi(id: String, ep: Int): PlayInfo? {
        val request = Request.Builder()
            .url("${site.url}/api/videos/$id/play?ep=$ep")
            .header("User-Agent", Api.UA)
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", "${site.url}/video/$id/")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("播放接口 HTTP ${response.code}")
            val data = JSONObject(response.body?.string().orEmpty()).optJSONObject("data")
                ?: return null
            val url = cleanStreamUrl(data.optString("video_url"))
            if (url.isBlank()) return null
            return PlayInfo(
                url = url,
                source = "api-direct",
                declaredDuration = data.optInt("duration", 0)
            )
        }
    }

    private fun postJson(url: String, body: String): JSONObject {
        val request = Request.Builder()
            .url(url)
            .post(body.toRequestBody(JSON_MEDIA))
            .header("User-Agent", Api.UA)
            .header("Accept", "application/json, text/plain, */*")
            .header("Origin", site.url)
            .header("Referer", "${site.url}/")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("播放接口 HTTP ${response.code}")
            return JSONObject(response.body?.string().orEmpty())
        }
    }

    private fun encodeUncompressedPoint(pub: ECPublicKey): ByteArray {
        val x = toFixed32(pub.w.affineX)
        val y = toFixed32(pub.w.affineY)
        return ByteArray(65).apply {
            this[0] = 0x04
            System.arraycopy(x, 0, this, 1, 32)
            System.arraycopy(y, 0, this, 33, 32)
        }
    }

    private fun decodeUncompressedPoint(raw: ByteArray, refPub: ECPublicKey): ECPublicKey {
        if (raw.size != 65 || raw[0] != 0x04.toByte()) {
            throw IOException("无效的服务端公钥")
        }
        val x = BigInteger(1, raw.copyOfRange(1, 33))
        val y = BigInteger(1, raw.copyOfRange(33, 65))
        val spec = ECPublicKeySpec(ECPoint(x, y), refPub.params)
        return KeyFactory.getInstance("EC").generatePublic(spec) as ECPublicKey
    }

    private fun toFixed32(bi: BigInteger): ByteArray {
        val src = bi.toByteArray()
        val out = ByteArray(32)
        when {
            src.size == 32 -> System.arraycopy(src, 0, out, 0, 32)
            src.size > 32 -> System.arraycopy(src, src.size - 32, out, 0, 32)
            else -> System.arraycopy(src, 0, out, 32 - src.size, src.size)
        }
        return out
    }

    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val actualSalt = if (salt.isEmpty()) ByteArray(32) else salt
        val prk = hmacSha256(actualSalt, ikm)
        val okm = ByteArray(length)
        var t = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < length) {
            val input = ByteArray(t.size + info.size + 1)
            System.arraycopy(t, 0, input, 0, t.size)
            System.arraycopy(info, 0, input, t.size, info.size)
            input[input.lastIndex] = counter.toByte()
            t = hmacSha256(prk, input)
            val copyLen = minOf(t.size, length - offset)
            System.arraycopy(t, 0, okm, offset, copyLen)
            offset += copyLen
            counter += 1
        }
        return okm
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun dxNonce(seq: Int): ByteArray = ByteArray(12).apply {
        this[8] = ((seq ushr 24) and 0xFF).toByte()
        this[9] = ((seq ushr 16) and 0xFF).toByte()
        this[10] = ((seq ushr 8) and 0xFF).toByte()
        this[11] = (seq and 0xFF).toByte()
    }

    private fun aesGcmEncrypt(key: ByteArray, iv: ByteArray, aad: ByteArray, plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(plain)
    }

    private fun aesGcmDecrypt(key: ByteArray, iv: ByteArray, aad: ByteArray, cipherBytes: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(cipherBytes)
    }

    private fun cleanStreamUrl(raw: String): String =
        raw.replace("\\u0026", "&").replace("\\/", "/").trim()

    private fun b64u(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun ub64u(text: String): ByteArray =
        Base64.decode(text, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun b64(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun ub64(text: String): ByteArray =
        Base64.decode(text, Base64.DEFAULT)
}
