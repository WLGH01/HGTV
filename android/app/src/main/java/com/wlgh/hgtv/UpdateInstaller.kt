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

internal enum class InstallRoute { VIEW, PACKAGE, SESSION, SETTINGS }

internal data class InstallRequest(
    val code: Int,
    val route: InstallRoute = InstallRoute.VIEW,
    val confirmation: Intent? = null,
    val sessionId: Int? = null
)

// 有些电视即使报告没有安装权限，也能打开系统安装器并由系统引导授权。
internal fun installRoute(
    first: InstallRoute,
    open: (InstallRoute) -> Boolean,
    allowed: () -> Boolean
): InstallRoute {
    if (first == InstallRoute.SETTINGS) return first
    if (first == InstallRoute.VIEW && open(InstallRoute.VIEW)) return InstallRoute.VIEW
    if (first != InstallRoute.SESSION && open(InstallRoute.PACKAGE)) return InstallRoute.PACKAGE
    return if (allowed()) InstallRoute.SESSION else InstallRoute.SETTINGS
}

// 后台下载完成时只保留最新的一次请求，直到有 Activity 可以显示系统界面。
internal class InstallQueue {
    private val pending = MutableStateFlow<InstallRequest?>(null)

    fun submit(request: InstallRequest) {
        pending.value = request
    }

    suspend fun foreground(readyCode: () -> Int?, launch: (InstallRequest) -> Unit) {
        pending.filterNotNull().collect { request ->
            if (pending.compareAndSet(request, null) && request.code == readyCode()) launch(request)
        }
    }
}

internal fun Activity.canInstallUpdates() = Build.VERSION.SDK_INT < 26 ||
    runCatching { packageManager.canRequestPackageInstalls() }.getOrDefault(false)

internal fun Activity.tryOpen(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (e: RuntimeException) {
    Log.w("HGTVUpdate", "Cannot launch ${intent.action}", e)
    false
}

internal fun Activity.openInstallSettings(): Boolean {
    val app = Uri.parse("package:$packageName")
    if (Build.VERSION.SDK_INT >= 26 && (
        tryOpen(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, app)) ||
            tryOpen(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)))) return true
    return tryOpen(Intent(Settings.ACTION_SECURITY_SETTINGS)) ||
        tryOpen(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
}

internal const val APK_MIME = "application/vnd.android.package-archive"

@Suppress("DEPRECATION")
internal fun Activity.openApk(file: File, route: InstallRoute): Boolean {
    val uri = FileProvider.getUriForFile(this, "$packageName.updates", file)
    val action = if (route == InstallRoute.VIEW) Intent.ACTION_VIEW else Intent.ACTION_INSTALL_PACKAGE
    return tryOpen(Intent(action).apply {
        setDataAndType(uri, APK_MIME)
        clipData = ClipData.newUri(contentResolver, "update", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    })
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

internal fun commitUpdateSession(app: Context, id: Int, code: Int) {
    // 系统需向回调填入安装状态和确认 Intent。显式指定应用内的非导出接收器。
    val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
    val result = Intent(app, UpdateInstallReceiver::class.java).apply {
        action = "${app.packageName}.INSTALL_RESULT"
        data = Uri.parse("hgtv-update://session/$id")
        putExtra("targetCode", code)
    }
    val callback = PendingIntent.getBroadcast(app, id, result, flags or PendingIntent.FLAG_UPDATE_CURRENT)
    app.packageManager.packageInstaller.openSession(id).use { it.commit(callback.intentSender) }
}

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == "${context.packageName}.INSTALL_RESULT") Updates.installResult(context, intent)
    }
}
