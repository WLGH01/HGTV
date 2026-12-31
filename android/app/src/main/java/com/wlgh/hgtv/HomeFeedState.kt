package com.wlgh.hgtv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wlgh.hgtv.data.Api
import com.wlgh.hgtv.data.Tag
import com.wlgh.hgtv.data.Topic
import com.wlgh.hgtv.data.Video
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class HomeFeedState {
    var featured by mutableStateOf(emptyList<Video>())
        private set
    var latest by mutableStateOf(emptyList<Video>())
        private set
    var hot by mutableStateOf(emptyList<Video>())
        private set
    var original by mutableStateOf(emptyList<Video>())
        private set
    var tags by mutableStateOf(emptyList<Tag>())
        private set
    var topics by mutableStateOf(emptyList<Topic>())
        private set
    var complete = false
        private set

    val hasContent get() = featured.isNotEmpty() || latest.isNotEmpty() || original.isNotEmpty() ||
        hot.isNotEmpty() || topics.isNotEmpty() || tags.isNotEmpty()

    suspend fun load(api: Api, tagLimit: Int, knownTopics: List<Topic>? = null) {
        coroutineScope {
            // 离开首页会取消未完成的请求，返回后只补齐缺少的分区。
            fun <T> section(current: List<T>, request: suspend () -> List<T>, publish: (List<T>) -> Unit) {
                if (current.isNotEmpty()) return
                launch {
                    val items = try {
                        withContext(Dispatchers.IO) { request() }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        return@launch
                    }
                    publish(items)
                }
            }
            section(featured, { api.featured(20) }) { featured = it }
            section(latest, { api.category("ai-duanju", 1, 20, "latest").items }) { latest = it }
            section(original, { api.original(1, 20).items }) { original = it }
            section(hot, { api.category("ai-duanju", 1, 20, "hot").items }) { hot = it }
            section(topics, { knownTopics ?: api.topics() }) { topics = it }
            section(tags, { api.tagCategories().flatMap { it.tags }.take(tagLimit) }) { tags = it }
        }
        complete = hasContent
    }
}
