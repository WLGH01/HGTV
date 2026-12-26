package com.wlgh.hgtv

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import java.io.File

internal data class InstallRequest(
    val code: Int,
    val compatibility: Boolean = false,
    val confirmation: Intent? = null
)

// 只有前台 Activity 可以消费请求。授权页返回时只重试一次，拒绝后不再弹设置。
internal class InstallQueue {
    private val pending = MutableStateFlow<InstallRequest?>(null)
    private var awaitingPermission: InstallRequest? = null

    fun submit(request: InstallRequest) {
        pending.value = request
    }

    suspend fun foreground(
        readyCode: () -> Int?,
        allowed: () -> Boolean,
        openSettings: () -> Boolean,
        denied: () -> Unit,
        launch: (InstallRequest) -> Unit
    ) {
        val returning = awaitingPermission
        awaitingPermission = null
        if (returning != null && returning.code == readyCode()) {
            if (allowed()) launch(returning) else denied()
        }
        pending.filterNotNull().collect { request ->
            pending.value = null
            if (request.code != readyCode()) return@collect
            when {
                allowed() -> launch(request)
                openSettings() -> awaitingPermission = request
                else -> denied()
            }
        }
    }
}

internal fun Activity.tryOpen(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (e: RuntimeException) {
    Log.w("HGTVUpdate", "Cannot launch ${intent.action}", e)
    false
}

internal fun Activity.openInstallSettings(): Boolean {
    if (Build.VERSION.SDK_INT < 26) return false
    return tryOpen(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))) ||
        tryOpen(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)) ||
        tryOpen(Intent(Settings.ACTION_SECURITY_SETTINGS))
}

@Suppress("DEPRECATION")
internal fun Activity.openApk(file: File): Boolean {
    val uri = FileProvider.getUriForFile(this, "$packageName.updates", file)
    fun intent(action: String) = Intent(action).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        clipData = ClipData.newRawUri("APK", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return tryOpen(intent(Intent.ACTION_VIEW)) || tryOpen(intent(Intent.ACTION_INSTALL_PACKAGE))
}

// 直接写入系统安装会话，避免依赖电视的文件管理器能否解析 APK 的 content URI。
internal fun prepareUpdateSession(app: Context, file: File): Int {
    val installer = app.packageManager.packageInstaller
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
        setAppPackageName(app.packageName)
        setSize(file.length())
        if (Build.VERSION.SDK_INT >= 31) {
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
    }
    val id = installer.createSession(params)
    try {
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
        }
        return id
    } catch (e: Exception) {
        runCatching { installer.abandonSession(id) }
        throw e
    }
}

internal fun commitUpdateSession(app: Context, id: Int) {
    // 系统需向回调填入安装状态和确认 Intent。显式指定应用内的非导出接收器。
    val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
    val callback = PendingIntent.getBroadcast(app, id,
        Intent(app, UpdateInstallReceiver::class.java), flags)
    app.packageManager.packageInstaller.openSession(id).use { it.commit(callback.intentSender) }
}

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Updates.installResult(intent)
    }
}
