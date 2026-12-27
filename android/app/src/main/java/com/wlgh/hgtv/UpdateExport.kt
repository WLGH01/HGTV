package com.wlgh.hgtv

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest

internal fun copyAndHash(input: File, output: OutputStream? = null): String {
    val digest = MessageDigest.getInstance("SHA-256")
    input.inputStream().use { stream ->
        val buffer = ByteArray(65536)
        while (true) {
            val n = stream.read(buffer)
            if (n < 0) break
            output?.write(buffer, 0, n)
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

@Suppress("DEPRECATION")
internal fun exportApk(context: Context, file: File, code: Int, hash: String): String {
    val name = "HGTV-${BuildConfig.FLAVOR}-$code"
    fun copy(out: OutputStream) {
        out.use { check(copyAndHash(file, it) == hash) { "安装包已改变，请重新下载" } }
    }
    val folder = Environment.DIRECTORY_DOWNLOADS
    if (Build.VERSION.SDK_INT >= 29) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "$name.apk")
            put(MediaStore.Downloads.MIME_TYPE, APK_MIME)
            put(MediaStore.Downloads.RELATIVE_PATH, folder)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)) {
            "无法创建下载文件"
        }
        try {
            copy(checkNotNull(resolver.openOutputStream(uri)) { "下载目录不可写" })
            val saved = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
            val publish = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            check(resolver.update(uri, publish, null, null) > 0) { "无法保存到下载目录" }
            return "$folder/" + (saved ?: "$name.apk")
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }
    val dir = Environment.getExternalStoragePublicDirectory(folder)
    check(dir.isDirectory || dir.mkdirs()) { "无法访问下载目录" }
    val target = (0..999).asSequence().map { index ->
        File(dir, if (index == 0) "$name.apk" else "$name ($index).apk")
    }.firstOrNull { it.createNewFile() } ?: error("请清理下载目录后重试")
    try {
        copy(target.outputStream())
        return "$folder/${target.name}"
    } catch (e: Exception) {
        target.delete()
        throw e
    }
}
