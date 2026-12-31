package com.wlgh.hgtv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wlgh.hgtv.data.*
import com.wlgh.hgtv.ui.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun <T : Any> SiteContent(
    request: suspend () -> T,
    content: @Composable (T) -> Unit
) {
    var result by remember { mutableStateOf<T?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) {
        failure = null
        try {
            result = request()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = e.message ?: "加载失败"
        }
    }
    val value = result
    if (value != null) content(value)
    else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (failure == null) CircularProgressIndicator(color = Amber)
        else Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(failure.orEmpty(), color = Danger, maxLines = 2)
            Button(onClick = { retry++ }) { Text("重新加载") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SiteTags(onTag: (String, String) -> Unit) {
    val api = LocalApi.current
    SiteContent({ api.tagCategories() }) { categories ->
        LazyColumn(contentPadding = PaddingValues(14.dp)) {
            items(categories) { group ->
                Text(group.name, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.tags.forEach { tag ->
                        FilterChip(false, { onTag(tag.slug, tag.name) }, { Text(tag.name) })
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

internal data class Reading(val path: String, val title: String)

internal fun Channel.openBook(book: Video) =
    Reading((if (path == "novels") "novel" else path) + "/" + book.id, book.title)

@Composable
internal fun Reader(book: Reading, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val api = LocalApi.current
    var chapter by remember { mutableIntStateOf(1) }
    val tv = BuildConfig.FLAVOR == "tv"
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = if (tv) 44.dp else 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("返回") }
            Text(book.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("第 $chapter " + if (book.path.startsWith("manhua")) "话" else "章", color = Amber)
        }
        key(chapter) {
            SiteContent({ api.chapter(book.path, chapter) }) { data ->
                val list = rememberLazyListState()
                val scope = rememberCoroutineScope()
                val focus = remember { FocusRequester() }
                val navigation = if (!tv) Modifier else Modifier.focusRequester(focus).onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionDown, Key.DirectionUp -> {
                            val delta = if (event.key == Key.DirectionDown) 1 else -1
                            scope.launch { list.scroll { scrollBy(delta * list.layoutInfo.viewportSize.height * 0.65f) } }
                        }
                        Key.DirectionRight -> if (chapter + 1 in data.chapters) chapter++
                        Key.DirectionLeft -> if (chapter > 1) chapter--
                        else -> return@onPreviewKeyEvent false
                    }
                    true
                }.focusable()
                LaunchedEffect(Unit) { if (tv) focus.requestFocus() }
                LazyColumn(Modifier.weight(1f).fillMaxWidth().then(navigation), state = list) {
                    items(data.paragraphs) { Text(it, Modifier.padding(vertical = 6.dp), fontSize = 18.sp, lineHeight = 31.sp) }
                    items(data.images) { (url, ratio) ->
                        CoverImage(url, Modifier.fillMaxWidth().aspectRatio(ratio), ContentScale.Fit)
                    }
                }
                if (tv) Text("上下翻页 · 左右切章", color = Muted, modifier = Modifier.padding(10.dp))
                else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton({ chapter-- }, enabled = chapter > 1) { Text("上一章") }
                    TextButton({ chapter++ }, enabled = chapter + 1 in data.chapters) { Text("下一章") }
                }
            }
        }
    }
}

@Composable
internal fun CacheSettings(button: @Composable (Boolean, () -> Unit) -> Unit) {
    var size by remember { mutableStateOf<CoverLoader.CacheSize?>(null) }
    var status by remember { mutableStateOf("正在统计…") }
    var busy by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    suspend fun refresh(clear: Boolean) {
        try {
            val current = CoverLoader.cacheSize(clear)
            size = current
            status = when {
                !clear -> ""
                current.disk == 0L -> "已清理"
                else -> "部分文件未能清理"
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            status = "缓存操作失败，请重试"
        } finally {
            busy = false
        }
    }

    LaunchedEffect(Unit) { refresh(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("封面缓存", fontSize = 15.sp)
            size?.let {
                Text("磁盘 %.1f / 48 MB · 内存 %.1f MB".format(it.disk / 1048576.0, it.memory / 1048576.0),
                    color = Muted, fontSize = 12.sp)
            }
            if (status.isNotBlank()) Text(status, color = Muted, fontSize = 12.sp)
        }
        button(!busy) {
            if (!busy) {
                busy = true
                status = "正在清理…"
                scope.launch { refresh(true) }
            }
        }
    }
}
