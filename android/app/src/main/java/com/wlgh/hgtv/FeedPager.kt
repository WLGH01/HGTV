package com.wlgh.hgtv

import com.wlgh.hgtv.data.FeedPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

internal data class PageState<T>(
    val items: List<T> = emptyList(),
    val nextPage: Int? = 1,
    val loading: Boolean = false,
    val error: String? = null
)

/** 一个列表只允许一个在途请求。成功后才推进页码，取消或失败都能从原页继续。 */
internal class FeedPager<T>(private val id: (T) -> String) {
    private val current = MutableStateFlow(PageState<T>())
    val state = current.asStateFlow()

    suspend fun loadNext(request: suspend (Int) -> FeedPage<T>) {
        val before = current.value
        val page = before.nextPage ?: return
        if (before.loading || !current.compareAndSet(before, before.copy(loading = true, error = null))) return
        try {
            current.value = withContext(Dispatchers.IO) {
                val result = request(page)
                val seen = before.items.mapTo(HashSet()) { id(it) }
                val added = result.items.filter { id(it).isNotBlank() && seen.add(id(it)) }
                // 部分源站越界会重复返回上一页，避免滚到底时不断发请求。
                val more = page < result.pages && added.isNotEmpty()
                PageState(before.items + added, if (more) page + 1 else null)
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
