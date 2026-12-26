package com.wlgh.hgtv

import com.wlgh.hgtv.data.Video
import com.wlgh.hgtv.data.VideoPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

internal data class TvPageState(
    val videos: List<Video> = emptyList(),
    val nextPage: Int? = 1,
    val loading: Boolean = false,
    val error: String? = null
)

/** 一个列表只允许一个在途请求。成功后才推进页码，取消或失败都能从原页继续。 */
internal class TvVideoPager(private val request: suspend (Int) -> VideoPage) {
    private val current = MutableStateFlow(TvPageState())
    val state = current.asStateFlow()

    suspend fun loadNext() {
        val before = current.value
        val page = before.nextPage ?: return
        if (before.loading || !current.compareAndSet(before, before.copy(loading = true, error = null))) return
        try {
            current.value = withContext(Dispatchers.IO) {
                val result = request(page)
                val seen = before.videos.mapTo(HashSet()) { it.id }
                val added = result.items.filter { it.id.isNotBlank() && seen.add(it.id) }
                // 部分源站越界会重复返回上一页，避免滚到底时不断发请求。
                val more = page < result.pages && added.isNotEmpty()
                TvPageState(before.videos + added, if (more) page + 1 else null)
            }
        } catch (cancelled: CancellationException) {
            current.value = before
            throw cancelled
        } catch (failure: Exception) {
            current.value = before.copy(error = failure.message ?: "加载失败")
        }
    }
}

internal fun nearGridEnd(lastVisible: Int, count: Int, columns: Int): Boolean =
    count == 0 || (lastVisible >= 0 && count - 1 - lastVisible <= columns * 2)
