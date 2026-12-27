package com.wlgh.hgtv.data

import android.content.Context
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

    fun history(context: Context): List<History> {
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
        val list = history(context).filter { it.id != video.id }.toMutableList()
        list.add(
            0,
            History(
                id = video.id,
                title = video.title,
                cover = video.cover,
                ep = ep,
                time = System.currentTimeMillis(),
                positionMs = positionMs.coerceAtLeast(0L)
            )
        )
        while (list.size > 40) list.removeAt(list.lastIndex)
        saveHistory(context, list)
    }

    fun updateHistoryPosition(context: Context, id: String, ep: Int, positionMs: Long) {
        val list = history(context).toMutableList()
        val index = list.indexOfFirst { it.id == id }
        if (index < 0) return
        val item = list[index]
        list[index] = item.copy(
            ep = ep,
            positionMs = positionMs.coerceAtLeast(0L),
            time = System.currentTimeMillis()
        )
        saveHistory(context, list)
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
        prefs(context).edit().remove(historyKey).apply()
    }

    companion object {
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
