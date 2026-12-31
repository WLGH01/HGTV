package com.wlgh.hgtv.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * 本地收藏 / 观看历史。纯 SharedPreferences，不依赖账号。
 */
class Store(site: Site) {
    private val favoritesKey = site.storageKey("favorites")
    private val historyKey = site.storageKey("history")

    data class Favorite(
        val id: String,
        val title: String,
        val cover: String
    )

    data class History(
        val id: String,
        val title: String,
        val cover: String,
        val ep: Int,
        val time: Long,
        val positionMs: Long = 0L
    )

    fun favorites(context: Context): List<Favorite> {
        val raw = prefs(context).getString(favoritesKey, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val o = array.optJSONObject(index) ?: return@mapNotNull null
                val id = o.optString("id")
                if (id.isBlank()) return@mapNotNull null
                Favorite(
                    id = id,
                    title = o.optString("title"),
                    cover = o.optString("cover")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun isFavorite(context: Context, id: String): Boolean =
        favorites(context).any { it.id == id }

    fun toggleFavorite(context: Context, video: Video): Boolean {
        val list = favorites(context).toMutableList()
        val existing = list.indexOfFirst { it.id == video.id }
        val added = existing < 0
        if (added) {
            list.add(0, Favorite(video.id, video.title, video.cover))
        } else {
            list.removeAt(existing)
        }
        val array = JSONArray()
        list.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("cover", item.cover)
            )
        }
        prefs(context).edit().putString(favoritesKey, array.toString()).apply()
        return added
    }

    // 同站点的 Api 可以重建，历史快照和写入队列在进程内共享。
    private fun buffer(context: Context): HistoryBuffer = synchronized(histories) {
        histories.getOrPut(historyKey) {
            val app = context.applicationContext
            HistoryBuffer(readHistory(app), writer) { saveHistory(app, it) }
        }
    }

    fun history(context: Context): List<History> = buffer(context).items

    private fun readHistory(context: Context): List<History> {
        val raw = prefs(context).getString(historyKey, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val o = array.optJSONObject(index) ?: return@mapNotNull null
                val id = o.optString("id")
                if (id.isBlank()) return@mapNotNull null
                History(
                    id = id,
                    title = o.optString("title"),
                    cover = o.optString("cover"),
                    ep = o.optInt("ep", 1),
                    time = o.optLong("time", 0L),
                    positionMs = o.optLong("pos", 0L)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun historyFor(context: Context, id: String): History? =
        history(context).firstOrNull { it.id == id }

    fun addHistory(context: Context, video: Video, ep: Int, positionMs: Long = 0L) {
        buffer(context).add(History(
            video.id, video.title, video.cover, ep, System.currentTimeMillis(), positionMs.coerceAtLeast(0L)
        ))
    }

    fun updateHistoryPosition(context: Context, id: String, ep: Int, positionMs: Long, flush: Boolean = true) {
        buffer(context).update(id, ep, positionMs, flush)
    }

    private fun saveHistory(context: Context, list: List<History>) {
        val array = JSONArray()
        list.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("cover", item.cover)
                    .put("ep", item.ep)
                    .put("time", item.time)
                    .put("pos", item.positionMs)
            )
        }
        prefs(context).edit().putString(historyKey, array.toString()).apply()
    }

    fun clearHistory(context: Context) {
        buffer(context).clear()
    }

    companion object {
        private val histories = mutableMapOf<String, HistoryBuffer>()
        private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        fun speed(context: Context) = prefs(context).getFloat("speed", 1f)
        fun setSpeed(context: Context, value: Float) = prefs(context).edit().putFloat("speed", value).apply()
        private fun prefs(context: Context) = context.getSharedPreferences("hgtv_store", Context.MODE_PRIVATE)
        fun site(context: Context) = Site.fromCode(prefs(context).getString("site", null))
        fun setSite(context: Context, site: Site) = prefs(context).edit().putString("site", site.code).apply()
        fun preload(context: Context) = prefs(context).getBoolean("preload", true)
        fun setPreload(context: Context, enabled: Boolean) = prefs(context).edit().putBoolean("preload", enabled).apply()
        fun uiScale(context: Context): Float = prefs(context).getFloat("ui_scale_v3", 1.2f)
        fun setUiScale(context: Context, scale: Float) {
            prefs(context).edit().putFloat("ui_scale_v3", scale.coerceIn(0.6f, 1.5f)).apply()
        }
    }
}

// 单写入者按顺序落盘，快速切集或清空时仅保留最后一份待写快照。
internal class HistoryBuffer(
    initial: List<Store.History>,
    scope: CoroutineScope,
    save: (List<Store.History>) -> Unit
) {
    @Volatile var items = initial
        private set
    private val pending = Channel<List<Store.History>>(Channel.CONFLATED)

    init {
        scope.launch {
            for (snapshot in pending) save(snapshot)
        }
    }

    @Synchronized fun add(item: Store.History) {
        items = (listOf(item) + items.filterNot { it.id == item.id }).take(40)
        pending.trySend(items)
    }

    @Synchronized fun update(id: String, ep: Int, position: Long, flush: Boolean) {
        val index = items.indexOfFirst { it.id == id && it.ep == ep }
        if (index < 0) return
        items = items.toMutableList().apply {
            this[index] = this[index].copy(positionMs = position.coerceAtLeast(0L), time = System.currentTimeMillis())
        }
        if (flush) pending.trySend(items)
    }

    @Synchronized fun clear() {
        items = emptyList()
        pending.trySend(items)
    }
}
