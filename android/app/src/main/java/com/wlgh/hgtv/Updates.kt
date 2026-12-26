package com.wlgh.hgtv

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.wlgh.hgtv.ui.Amber
import com.wlgh.hgtv.ui.BorderSubtle
import com.wlgh.hgtv.ui.Muted
import com.wlgh.hgtv.ui.Panel
import com.wlgh.hgtv.ui.TextPrimary
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

private const val RELEASE = "https://github.com/WLGH01/HGTV/releases/download/latest/"
private val apkName = "HGTV-${BuildConfig.FLAVOR}-release.apk"

private data class Release(val code: Int, val name: String, val size: Long, val hash: String) {
    fun file(context: Context) = File(context.cacheDir, "updates/$code.apk")
}

internal object Updates {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val client by lazy {
        OkHttpClient.Builder().followSslRedirects(false)
            .callTimeout(5, TimeUnit.MINUTES).build()
    }
    private var release by mutableStateOf<Release?>(null)
    private val installs = InstallQueue()
    private var sessionId: Int? = null
    var busy by mutableStateOf(false)
        private set
    var downloadProgress by mutableStateOf<Float?>(null)
        private set
    var ready by mutableStateOf(false)
        private set
    var status by mutableStateOf("启动时自动检查，每天一次")
        private set
    val available get() = release != null

    private fun request(file: String) = client.newCall(
        Request.Builder().url(RELEASE + file).header("Cache-Control", "no-cache").build()
    )

    private fun readRelease(): Release {
        val call = request("updates.json")
        call.timeout().timeout(20, TimeUnit.SECONDS)
        return call.execute().use { response ->
            check(response.isSuccessful) { "检查失败（HTTP ${response.code}），请稍后重试" }
            val json = JSONObject(response.peekBody(16384L).string())
            val asset = json.getJSONObject("assets").getJSONObject(apkName)
            val result = Release(json.getInt("versionCode"), json.getString("versionName"),
                asset.getLong("size"), asset.getString("sha256"))
            require(result.code > 0 && result.name.length in 1..32 &&
                result.size in 1L..268435456L && result.hash.matches(Regex("[a-f0-9]{64}"))) {
                "更新信息有误，请稍后重试"
            }
            result
        }
    }

    private fun runTask(message: String, onSuccess: () -> Unit = {}, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        status = message
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                status = when (e) {
                    is IllegalStateException, is IllegalArgumentException -> e.message ?: "操作失败"
                    else -> "操作失败，请检查网络和剩余空间后重试"
                }
                return@launch
            } finally {
                downloadProgress = null
                busy = false
            }
            // 前台可能立即消费安装请求，先结束下载任务再交给安装器。
            onSuccess()
        }
    }

    fun check(context: Context, automatic: Boolean = false) {
        if (automatic && ready) return
        val app = context.applicationContext
        val prefs = app.getSharedPreferences("updates", Context.MODE_PRIVATE)
        val elapsed = System.currentTimeMillis() - prefs.getLong("checked", 0L)
        if (automatic && elapsed in 0L until TimeUnit.DAYS.toMillis(1) &&
            prefs.getInt("latest", 0) == BuildConfig.VERSION_CODE) return
        runTask("正在检查更新…") {
            val latest = withContext(Dispatchers.IO) { readRelease() }
            val next = latest.takeIf { it.code > BuildConfig.VERSION_CODE }
            val cached = withContext(Dispatchers.IO) {
                val dir = File(app.cacheDir, "updates")
                dir.listFiles()?.filter { it != next?.file(app) }?.forEach { it.delete() }
                next != null && next.file(app).isFile && valid(app, next.file(app), next)
            }
            prefs.edit().putLong("checked", System.currentTimeMillis())
                .putInt("latest", latest.code).apply()
            if (next != release || !cached) abandonSession(app)
            release = next
            ready = cached
            status = when {
                next == null -> "已是最新版本"
                cached -> "新版本 ${next.name} 已下载"
                else -> "发现 ${next.name} (#${next.code}) · %.1f MB".format(next.size / 1048576.0)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun valid(app: Context, file: File, update: Release): Boolean {
        if (file.length() != update.size) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        if (digest.digest().joinToString("") { "%02x".format(it) } != update.hash) return false
        val pm = app.packageManager
        val apk = pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES) ?: return false
        val installed = pm.getPackageInfo(app.packageName, PackageManager.GET_SIGNATURES)
        return apk.packageName == app.packageName && apk.versionCode == update.code &&
            !apk.signatures.isNullOrEmpty() && apk.signatures.contentEquals(installed.signatures)
    }

    fun download(context: Context) {
        val update = release ?: return
        val app = context.applicationContext
        runTask("正在下载…", onSuccess = { installs.submit(InstallRequest(update.code)) }) {
            withContext(Dispatchers.IO) {
                val target = update.file(app)
                val dir = requireNotNull(target.parentFile)
                dir.mkdirs()
                val temp = File(dir, "partial.apk")
                try {
                    request(apkName).execute().use { response ->
                        check(response.isSuccessful) { "下载失败（HTTP ${response.code}）" }
                        val stream = requireNotNull(response.body).byteStream()
                        temp.outputStream().use { output ->
                            val buffer = ByteArray(65536)
                            var total = 0L
                            var percent = -1L
                            while (true) {
                                val n = stream.read(buffer)
                                if (n < 0) break
                                total += n
                                check(total <= update.size) { "安装包大小不符，请重新检查更新" }
                                output.write(buffer, 0, n)
                                val progress = total * 100 / update.size
                                if (progress != percent) {
                                    percent = progress
                                    withContext(Dispatchers.Main) {
                                        downloadProgress = progress / 100f
                                        status = if (progress == 100L) "正在校验安装包…" else "正在下载 $progress%"
                                    }
                                }
                            }
                        }
                    }
                    check(valid(app, temp, update)) { "安装包校验失败，请检查版本和签名" }
                    check(temp.renameTo(target)) { "保存失败，请检查存储空间" }
                } finally {
                    temp.delete()
                }
            }
            ready = true
            status = "已校验 ${update.name}，正在请求安装…"
        }
    }

    fun install(compatibility: Boolean = false) {
        val update = release ?: return
        if (ready && !busy) installs.submit(InstallRequest(update.code, compatibility))
    }

    fun observeInstallation(activity: ComponentActivity) {
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                installs.foreground(
                    readyCode = { release?.code?.takeIf { ready } },
                    allowed = {
                        Build.VERSION.SDK_INT < 26 ||
                            runCatching { activity.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
                    },
                    openSettings = {
                        status = "请允许本应用安装未知来源应用，返回后将继续安装"
                        activity.openInstallSettings()
                    },
                    denied = { status = "未获得安装权限。请在系统安全设置中允许本应用安装未知应用，再点安装更新" },
                    launch = { launchInstaller(activity, it) }
                )
            }
        }
    }

    private fun abandonSession(app: Context) {
        val id = sessionId ?: return
        sessionId = null
        runCatching { app.packageManager.packageInstaller.abandonSession(id) }
    }

    private fun launchInstaller(activity: ComponentActivity, request: InstallRequest) {
        val app = activity.applicationContext
        val update = release ?: return
        val file = update.file(app)
        if (request.confirmation != null) {
            if (activity.tryOpen(request.confirmation)) {
                status = "请在系统安装程序中确认安装"
                return
            }
            // 电视系统没有可用的会话确认界面，改用兼容方式。
        }
        abandonSession(app)
        if (!file.isFile) {
            ready = false
            status = "安装包已清理，请重新下载"
            return
        }
        if (request.compatibility || request.confirmation != null) {
            status = if (runCatching { activity.openApk(file) }.getOrDefault(false))
                "已请求兼容安装，请在系统中确认"
            else "系统未能打开 APK。请检查系统安装器是否启用，或用文件管理器安装正式包"
            return
        }
        runTask("正在准备系统安装程序…") {
            try {
                val id = withContext(Dispatchers.IO) { prepareUpdateSession(app, file) }
                sessionId = id
                commitUpdateSession(app, id)
                status = "正在等待系统确认。如果没有弹窗，请选择兼容安装"
            } catch (e: Exception) {
                abandonSession(app)
                Log.w("HGTVUpdate", "Cannot start install session", e)
                status = "系统安装会话不可用，正在尝试兼容安装"
                installs.submit(request.copy(compatibility = true))
            }
        }
    }

    @Suppress("DEPRECATION")
    fun installResult(intent: Intent) {
        if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != sessionId) return
        val result = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (result == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirmation = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            val code = release?.code ?: return
            installs.submit(InstallRequest(code, compatibility = confirmation == null, confirmation = confirmation))
            return
        }
        sessionId = null
        status = when (result) {
            PackageInstaller.STATUS_SUCCESS -> "安装成功"
            PackageInstaller.STATUS_FAILURE_ABORTED -> "安装已取消，可重新安装"
            PackageInstaller.STATUS_FAILURE_BLOCKED -> "系统限制安装，请检查安装权限和设备安全策略"
            PackageInstaller.STATUS_FAILURE_STORAGE -> "存储空间不足，请清理后重试"
            PackageInstaller.STATUS_FAILURE_CONFLICT -> "安装包与已安装版本冲突，请核对版本和签名"
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "此系统不兼容该安装包"
            else -> "系统安装失败（$result），请尝试兼容安装"
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UpdatePanel() {
    val context = LocalContext.current
    val shape = RoundedCornerShape(12.dp)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape, color = Panel, border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("应用更新", color = TextPrimary, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold)
                Text("v${BuildConfig.VERSION_NAME}  #${BuildConfig.VERSION_CODE}", color = Amber,
                    style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.CenterVertically))
            }
            Text(Updates.status, color = Muted, style = MaterialTheme.typography.bodyMedium)
            if (Updates.busy) {
                val progress = Updates.downloadProgress
                if (progress == null || progress >= 1f) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                var checkFocused by remember { mutableStateOf(false) }
                OutlinedButton(
                    modifier = Modifier.onFocusChanged { checkFocused = it.isFocused },
                    shape = shape,
                    border = if (checkFocused) BorderStroke(2.dp, Amber) else BorderStroke(1.dp, BorderSubtle),
                    enabled = !Updates.busy,
                    onClick = { Updates.check(context) }
                ) { Text("检查更新") }
                if (Updates.available) {
                    var updateFocused by remember { mutableStateOf(false) }
                    Button(
                        modifier = Modifier.onFocusChanged { updateFocused = it.isFocused }
                            .then(if (updateFocused) Modifier.border(3.dp, TextPrimary, shape) else Modifier),
                        shape = shape,
                        enabled = !Updates.busy,
                        onClick = {
                            if (Updates.ready) Updates.install() else Updates.download(context)
                        }
                    ) { Text(if (Updates.ready) "安装更新" else "下载更新") }
                    if (Updates.ready) {
                        var compatibilityFocused by remember { mutableStateOf(false) }
                        OutlinedButton(
                            modifier = Modifier.onFocusChanged { compatibilityFocused = it.isFocused },
                            shape = shape,
                            border = if (compatibilityFocused) BorderStroke(2.dp, Amber) else BorderStroke(1.dp, BorderSubtle),
                            enabled = !Updates.busy,
                            onClick = { Updates.install(compatibility = true) }
                        ) { Text("兼容安装") }
                    }
                }
            }
        }
    }
}
