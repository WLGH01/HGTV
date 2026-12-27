package com.wlgh.hgtv.data

data class Channel(val title: String, val path: String, val filter: String = "")

enum class Site(val code: String, val title: String, val url: String, val channels: List<Channel>) {
    HG("HG", "黄果短剧", "https://huangguoai.io", listOf(
        Channel("短剧", "ai-duanju"), Channel("漫剧", "ai-manju")
    )),
    NINE("91", "91成人短剧", "https://91crdjai.com", listOf(
        Channel("成人短剧", "duanju", "duanju"), Channel("成人漫剧", "manju", "dongman-sm"),
        Channel("真人剧", "zhenrenju", "zhibo-huifang"), Channel("成人视频", "shipin", "videos")
    )),
    PEACH("HT", "黄桃短剧", "https://aihuangdou.com", listOf(
        Channel("AI短剧", "ai-duanju", "duanju"), Channel("AI漫剧", "ai-manju", "dongman-sm"),
        Channel("AI魔改", "ai-mogai", "videos"), Channel("AI美女", "ai-meinv", "zhibo-huifang")
    ));

    val sorts get() = when (this) {
        HG -> listOf("最近更新" to "latest", "当前热播" to "hot", "精选推荐" to "featured")
        NINE -> listOf("最新" to "new", "最热" to "hot")
        PEACH -> listOf("最新更新" to "new", "当前热播" to "hot", "高分推荐" to "score", "最多收藏" to "collect")
    }
    val ranks get() = when (this) {
        NINE -> listOf("热播榜" to "hot")
        else -> listOf("热播榜" to "hot", (if (this == PEACH) "精选榜" else "推荐榜") to "recommend", "潜力榜" to "potential")
    }
    val books get() = when (this) {
        HG -> emptyList()
        NINE -> listOf(Channel("漫画", "manhua"), Channel("小说", "xiaoshuo"))
        PEACH -> listOf(Channel("成人小说", "novels"))
    }
    fun storageKey(key: String) = if (this == HG) key else code + "_" + key

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: HG
    }
}

data class Shelf(val title: String, val videos: List<Video>)
data class SiteHome(
    val picks: List<Video>,
    val shelves: List<Shelf>,
    val days: List<Shelf> = emptyList(),
    val today: Int = 0
)
