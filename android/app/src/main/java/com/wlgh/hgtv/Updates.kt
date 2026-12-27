package com.wlgh.hgtv

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import java.util.concurrent.TimeUnit

private const val RELEASE = "https://github.com/WLGH01/HGTV/releases/download/latest/"
internal val defaultInstallRoute = if (BuildConfig.FLAVOR == "tv") InstallRoute.VIEW else InstallRoute.SESSION
private val apkName = "HGTV-${BuildConfig.FLAVOR}-release.apk"

private data class Release(val code: Int, val name: String, val size: Long, val hash: String) {
    fun file(context: Context) = File(context.cacheDir, "updates/$code.apk")
}

private fun parseRelease(raw: String): Release {
    val json = JSONObject(raw)
    val asset = json.getJSONObject("assets").getJSONObject(apkName)
    val result = Release(json.getInt("versionCode"), json.getString("versionName"),
        asset.getLong("size"), asset.getString("sha256"))
    require(result.code > 0 && result.name.length in 1..32 &&
        result.size in 1L..268435456L && result.hash.matches(Regex("[a-f0-9]{64}"))) {
        "更新信息有误，请稍后重试"
    }
    return result
}

internal fun checkVersion(current: Int, name: String, next: Int, nextName: String): Boolean {
    check(next > current || next == current && name == nextName) { "更新信息与已安装版本不一致，请稍后再试" }
    return next > current
}

@Suppress("DEPRECATION")
private fun verify(app: Context, file: File, update: Release) {
    check(file.isFile && file.length() == update.size) { "安装包不完整，请重新下载" }
    check(copyAndHash(file) == update.hash) { "安装包完整性校验失败，请重新检查更新" }
    val pm = app.packageManager
    val apk = checkNotNull(pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES)) {
        "系统无法解析此 APK，请重新检查更新"
    }
    val installed = pm.getPackageInfo(app.packageName, PackageManager.GET_SIGNATURES)
    check(apk.packageName == installed.packageName) { "安装包与当前应用不匹配，请核对手机或 TV 版本" }
    check(apk.versionCode == update.code && apk.versionName == update.name && apk.versionCode > installed.versionCode) {
        "安装包版本已变化，请重新检查更新"
    }
    check(!apk.signatures.isNullOrEmpty() && apk.signatures?.toSet() == installed.signatures?.toSet()) {
        "签名不一致，无法覆盖安装。请确认当前安装的是项目正式签名版"
    }
}

internal object Updates {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val client by lazy {
        OkHttpClient.Builder().followSslRedirects(false).callTimeout(5, TimeUnit.MINUTES).build()
    }
    private val installs = InstallQueue()
    private var release by mutableStateOf<Release?>(null)
    private var initialized = false
    private var sessionId: Int? = null
    private var manualPrompt = false
    private var dialog by mutableStateOf(false)
    var busy by mutableStateOf(false)
        private set
    var downloadProgress by mutableStateOf<Float?>(null)
        private set
    var ready by mutableStateOf(false)
        private set
    var status by mutableStateOf("启动时自动检查，每天一次")
        private set
    val available get() = release != null
    val version get() = release?.name.orEmpty()
    val showDialog get() = dialog && available && (manualPrompt || !playing)
    var playing by mutableStateOf(false)
    private var lastRoute by mutableStateOf(InstallRoute.VIEW)
    val alternate get() = if (lastRoute == InstallRoute.VIEW) InstallRoute.PACKAGE else InstallRoute.VIEW

    private fun prefs(context: Context) = context.getSharedPreferences("updates", Context.MODE_PRIVATE)

    private fun request(file: String) = client.newCall(
        Request.Builder().url(RELEASE + file)
            .header("Cache-Control", "no-cache")
            .header("Accept-Encoding", "identity")
            .header("User-Agent", "HGTV/${BuildConfig.VERSION_NAME}").build()
    )

    private fun readRelease(): String {
        val call = request("updates.json?check=${System.currentTimeMillis()}")
        call.timeout().timeout(20, TimeUnit.SECONDS)
        return call.execute().use { response ->
            check(response.isSuccessful) { "检查失败（HTTP ${response.code}），请稍后重试" }
            response.peekBody(16384L).string()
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
                Log.w("HGTVUpdate", message, e)
                status = when (e) {
                    is IllegalStateException, is IllegalArgumentException -> e.message ?: "操作失败"
                    is org.json.JSONException -> "更新清单解析失败，请稍后再试"
                    else -> "${message.trimEnd('…')}失败，请检查网络和剩余空间后重试"
                }
                return@launch
            } finally {
                downloadProgress = null
                busy = false
            }
            onSuccess()
        }
    }

    private fun prompt(manual: Boolean) {
        manualPrompt = manual
        dialog = true
    }

    fun dismiss(context: Context) {
        if (!ready) release?.let { prefs(context).edit().putInt("later", it.code).apply() }
        dialog = false
    }

    private fun describe(target: Release) = if (ready) "新版本 ${target.name} 已下载，可以继续安装"
        else "发现 ${target.name} (#${target.code}) · %.1f MB".format(target.size / 1048576.0)

    private fun cached(app: Context, target: Release?): Boolean {
        val file = target?.file(app)
        File(app.cacheDir, "updates").listFiles()?.filter { it != file }?.forEach { it.delete() }
        if (target == null || file == null || !file.isFile) return false
        return runCatching { verify(app, file, target) }.onFailure { file.delete() }.isSuccess
    }

    fun check(context: Context, automatic: Boolean = false) {
        val app = context.applicationContext
        val pref = prefs(app)
        if (automatic) {
            val elapsed = System.currentTimeMillis() - pref.getLong("checked", 0L)
            if (elapsed in 0L until TimeUnit.DAYS.toMillis(1) && pref.contains("manifest")) return
        }
        runTask("正在检查更新…") {
            val raw = withContext(Dispatchers.IO) { readRelease() }
            val latest = parseRelease(raw)
            val next = latest.takeIf {
                checkVersion(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME, it.code, it.name)
            }
            val found = withContext(Dispatchers.IO) { cached(app, next) }
            if (next != release || !found) abandonSession(app)
            pref.edit().putLong("checked", System.currentTimeMillis()).putString("manifest", raw).apply()
            release = next
            ready = found
            status = next?.let(::describe) ?: "已是最新版本"
            if (BuildConfig.FLAVOR == "tv" && next != null && (!automatic || next.code != pref.getInt("later", 0))) prompt(!automatic)
        }
    }

    fun download(context: Context) {
        val update = release ?: return
        val app = context.applicationContext
        dialog = false
        runTask("正在下载…", onSuccess = { install() }) {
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
                    verify(app, temp, update)
                    check(temp.renameTo(target)) { "保存失败，请检查存储空间" }
                } finally {
                    temp.delete()
                }
            }
            ready = true
            status = "已校验 ${update.name}，正在请求安装…"
        }
    }

    fun install(route: InstallRoute = defaultInstallRoute) {
        val update = release ?: return
        if (ready && !busy) {
            dialog = false
            installs.submit(InstallRequest(update.code, route))
        }
    }

    fun options() {
        if (ready && !busy) prompt(true)
    }

    fun saveDenied() {
        status = "没有下载目录写入权限，安装包仍可直接安装"
    }

    fun save(context: Context) {
        val update = release ?: return
        if (!ready || busy) return
        val app = context.applicationContext
        dialog = false
        runTask("正在保存安装包…") {
            val path = withContext(Dispatchers.IO) {
                val file = update.file(app)
                verify(app, file, update)
                exportApk(app, file, update.code, update.hash)
            }
            status = "已保存到 $path，请在文件管理器中打开安装"
            android.widget.Toast.makeText(app, status, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun recovery(reason: String) {
        status = reason
        prompt(true)
    }

    // 即使从授权页返回时系统重新创建了进程，也只恢复经过完整校验的包。
    private val restored = CompletableDeferred<Unit>()
    private fun restore(app: Context) {
        val pref = prefs(app)
        val saved = runCatching { parseRelease(pref.getString("manifest", null) ?: "") }.getOrNull()
        val target = saved?.takeIf { it.code > BuildConfig.VERSION_CODE }
        val installed = pref.getInt("installCode", 0)
        scope.launch {
            busy = true
            try {
                ready = withContext(Dispatchers.IO) { cached(app, target) }
                release = target
                if (ready && target?.code == installed) {
                    sessionId = pref.getInt("session", -1).takeIf { it >= 0 }
                    lastRoute = InstallRoute.entries.firstOrNull { it.name == pref.getString("route", "") }
                        ?: InstallRoute.VIEW
                } else {
                    pref.edit().remove("handoff").remove("installCode").remove("session").apply()
                }
                status = when {
                    installed > 0 && installed <= BuildConfig.VERSION_CODE -> "更新已安装"
                    target != null -> describe(target)
                    saved?.code == BuildConfig.VERSION_CODE -> "已是最新版本"
                    else -> "启动时自动检查，每天一次"
                }
            } finally {
                busy = false
                restored.complete(Unit)
            }
            val failure = pref.getString("installFailure", null)
            pref.edit().remove("installFailure").apply()
            if (ready && failure != null && target?.code == installed) recovery(failure)
            if (!ready || installed == 0) check(app, automatic = true)
        }
    }

    fun observeInstallation(activity: ComponentActivity) {
        if (!initialized) {
            initialized = true
            restore(activity.applicationContext)
        }
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                restored.await()
                resumeHandoff(activity)
                installs.foreground(
                    readyCode = { release?.code?.takeIf { ready } },
                    launch = { launchInstaller(activity, it) }
                )
            }
        }
    }

    private fun rememberHandoff(app: Context, code: Int, route: InstallRoute) {
        lastRoute = route
        prefs(app).edit().putInt("installCode", code).putString("route", route.name)
            .putBoolean("handoff", true).apply()
    }

    private fun resumeHandoff(activity: ComponentActivity) {
        val pref = prefs(activity)
        if (!pref.getBoolean("handoff", false)) return
        pref.edit().remove("handoff").apply()
        val update = release ?: return
        if (!ready || pref.getInt("installCode", 0) != update.code) return
        when {
            lastRoute == InstallRoute.SETTINGS && activity.canInstallUpdates() -> install()
            !activity.canInstallUpdates() -> recovery("请允许本应用安装未知应用。安装包已保留，可授权后重试或保存安装包。")
            else -> recovery("系统安装尚未完成。安装包已保留，可尝试其他安装方式。")
        }
    }

    private fun abandonSession(app: Context) {
        val id = sessionId ?: return
        sessionId = null
        prefs(app).edit().remove("session").apply()
        runCatching { app.packageManager.packageInstaller.abandonSession(id) }
    }

    private fun launchInstaller(activity: ComponentActivity, request: InstallRequest) {
        val app = activity.applicationContext
        val update = release ?: return
        val file = update.file(app)
        if (!file.isFile || file.length() != update.size) {
            ready = false
            status = "安装包已清理，请重新下载"
            return
        }
        if (request.confirmation != null) {
            if (request.sessionId != sessionId) return
            if (activity.tryOpen(request.confirmation)) {
                rememberHandoff(app, update.code, InstallRoute.SESSION)
                status = "请在系统安装程序中确认安装"
            } else {
                abandonSession(app)
                recovery("系统无法打开安装确认界面，请改用普通安装或保存安装包")
            }
            return
        }
        abandonSession(app)
        val route = installRoute(request.route, { mode ->
            runCatching { activity.openApk(file, mode) }
                .onFailure { Log.w("HGTVUpdate", "Cannot open APK", it) }.getOrDefault(false)
        }, activity::canInstallUpdates)
        when (route) {
            InstallRoute.VIEW, InstallRoute.PACKAGE -> {
                rememberHandoff(app, update.code, route)
                status = "请在系统安装程序中确认。没有弹窗时可尝试其他安装方式"
                // 部分电视吞掉 Intent 且不报错。若仍在前台，明确给出另一个入口。
                if (BuildConfig.FLAVOR == "tv") activity.lifecycleScope.launch {
                    delay(2500)
                    if (activity.lifecycle.currentState == Lifecycle.State.RESUMED && release == update &&
                        prefs(app).getBoolean("handoff", false) && lastRoute == route) {
                        resumeHandoff(activity)
                    }
                }
            }
            InstallRoute.SETTINGS -> {
                if (request.route != InstallRoute.SETTINGS && BuildConfig.FLAVOR == "tv") {
                    recovery("系统安装器无法启动，请先允许本应用安装未知应用，或保存安装包")
                } else if (activity.openInstallSettings()) {
                    rememberHandoff(app, update.code, route)
                    status = "请允许本应用安装未知应用，返回后继续安装"
                } else recovery("无法打开授权页，请在系统安全设置中允许本应用安装未知应用")
            }
            InstallRoute.SESSION -> runTask("正在准备系统安装…") {
                try {
                    val id = withContext(Dispatchers.IO) { prepareUpdateSession(app, file) }
                    sessionId = id
                    lastRoute = InstallRoute.SESSION
                    prefs(app).edit().putInt("session", id).putInt("installCode", update.code)
                        .putString("route", lastRoute.name).apply()
                    commitUpdateSession(app, id, update.code)
                    status = "正在等待系统确认。没有弹窗时可保存安装包"
                } catch (e: Exception) {
                    abandonSession(app)
                    Log.w("HGTVUpdate", "Cannot start install session", e)
                    if (BuildConfig.FLAVOR == "phone" && request.route == InstallRoute.SESSION) installs.submit(InstallRequest(update.code, InstallRoute.VIEW))
                    else recovery("系统安装会话不可用，可保存安装包后用文件管理器打开")
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    fun installResult(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pref = prefs(app)
        val code = intent.getIntExtra("targetCode", 0)
        val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        if (id < 0 || id != pref.getInt("session", -1) || code != pref.getInt("installCode", 0)) return
        val result = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (result == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirmation = runCatching {
                if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            }.getOrNull()
            if (confirmation != null) {
                installs.submit(InstallRequest(code, InstallRoute.SESSION, confirmation, id))
                return
            }
            runCatching { app.packageManager.packageInstaller.abandonSession(id) }
        }
        sessionId = null
        pref.edit().remove("session").remove("handoff").apply()
        if (result == PackageInstaller.STATUS_SUCCESS) {
            status = "安装成功"
            dialog = false
            return
        }
        val detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty().take(180)
        val reason = when {
            "INSTALL_FAILED_USER_RESTRICTED" in detail || result == PackageInstaller.STATUS_FAILURE_BLOCKED ->
                "系统限制安装，请检查安装权限和设备安全策略"
            result == PackageInstaller.STATUS_FAILURE_ABORTED -> "安装已取消，可重新安装"
            result == PackageInstaller.STATUS_FAILURE_STORAGE -> "存储空间不足，请清理后重试"
            result == PackageInstaller.STATUS_FAILURE_CONFLICT -> "安装包与已安装版本冲突，请核对版本和签名"
            result == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "此系统不兼容该安装包"
            else -> "系统安装失败（$result），可尝试普通安装或保存安装包"
        }
        val message = if (detail.isBlank()) reason else "$reason\n$detail"
        if (release?.code == code) recovery(message)
        else pref.edit().putString("installFailure", message).apply()
    }
}

@Composable
private fun UpdateAction(label: String, modifier: Modifier = Modifier, action: () -> Unit) {
    var focus by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = action,
        modifier = modifier.onFocusChanged { focus = it.isFocused },
        border = if (focus) BorderStroke(3.dp, Amber) else BorderStroke(1.dp, BorderSubtle),
        shape = RoundedCornerShape(10.dp)
    ) { Text(label, color = if (focus) Amber else TextPrimary) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UpdateDialog(activity: ComponentActivity) {
    val permission = android.Manifest.permission.WRITE_EXTERNAL_STORAGE
    val savePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) Updates.save(activity) else Updates.saveDenied()
    }
    if (!Updates.showDialog || Updates.busy) return
    val focus = remember { FocusRequester() }
    val dismiss = { Updates.dismiss(activity) }
    androidx.compose.ui.window.Dialog(onDismissRequest = dismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = Panel) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text((if (Updates.ready) "继续安装 " else "发现新版本 ") + Updates.version,
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(Updates.status, color = TextPrimary)
                if (Updates.ready) Text("未弹出安装界面时，也可以保存到下载目录，用文件管理器打开 APK。", color = Muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!Updates.ready) {
                        UpdateAction("下载更新", Modifier.focusRequester(focus)) { Updates.download(activity) }
                    } else {
                        val route = Updates.alternate
                        UpdateAction(if (route == InstallRoute.PACKAGE) "尝试备用安装器" else "普通安装",
                            Modifier.focusRequester(focus)) { Updates.install(route) }
                        UpdateAction("安装权限设置") { Updates.install(InstallRoute.SETTINGS) }
                        if (activity.canInstallUpdates()) {
                            UpdateAction("系统安装会话") { Updates.install(InstallRoute.SESSION) }
                        }
                        UpdateAction("保存安装包") {
                            if (Build.VERSION.SDK_INT in 23..28 &&
                                activity.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                                savePermission.launch(permission)
                            } else Updates.save(activity)
                        }
                    }
                    UpdateAction("稍后", action = dismiss)
                }
            }
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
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
                            onClick = {
                                if (BuildConfig.FLAVOR == "tv") Updates.options()
                                else Updates.install(InstallRoute.VIEW)
                            }
                        ) { Text(if (BuildConfig.FLAVOR == "tv") "其他安装方式" else "兼容安装") }
                    }
                }
            }
        }
    }
}
