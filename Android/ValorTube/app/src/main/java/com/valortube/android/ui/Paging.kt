package com.valortube.android.ui

import androidx.compose.runtime.Immutable
import com.valortube.android.data.model.PagedResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.Page

@Immutable
data class ListState<T>(
    val items: List<T> = emptyList(),
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val moreError: String? = null,
    val endReached: Boolean = false,
    val loaded: Boolean = false,
)

/** First page, more pages and pull-to-refresh for one list from NewPipe. */
class Pager<T>(
    private val scope: CoroutineScope,
    private val first: suspend () -> PagedResult<T>,
    private val more: suspend (Page) -> PagedResult<T>,
    private val dedupeKey: (T) -> Any = { it as Any },
    private val cached: (suspend () -> List<T>?)? = null,
) {
    private val _state = MutableStateFlow(ListState<T>())
    val state: StateFlow<ListState<T>> = _state.asStateFlow()
    private var next: Page? = null
    private var job: Job? = null
    private var previewing = false

    fun load(refresh: Boolean = false) {
        val cur = _state.value
        if (!refresh && (cur.loading || cur.loaded || job?.isActive == true)) return
        job?.cancel()
        previewing = false
        _state.update { it.copy(loading = !refresh || it.items.isEmpty(), refreshing = refresh && it.items.isNotEmpty(), error = null, moreError = null) }
        job = scope.launch {
            var seeded = false
            if (!refresh && _state.value.items.isEmpty() && cached != null) {
                val seed = runCatching { cached() }.getOrNull().orEmpty().distinctBy(dedupeKey)
                if (seed.isNotEmpty()) {
                    seeded = true
                    _state.value = ListState(items = seed, loaded = true, refreshing = true)
                }
            }
            try {
                val r = first()
                next = r.nextPage
                _state.value = ListState(
                    items = r.items.distinctBy(dedupeKey), loaded = true,
                    endReached = r.nextPage == null || !Page.isValid(r.nextPage),
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (seeded) _state.update { it.copy(loading = false, refreshing = false) }
                else _state.update { it.copy(loading = false, refreshing = false, error = describe(e)) }
            }
        }
    }

    /**
     * Shows a partial first page while the rest of its sources are still loading
     * (ignored once a cache or a full page is on screen).
     */
    fun preview(items: List<T>) {
        if (items.isEmpty()) return
        _state.update { st ->
            if (st.loading && (previewing || st.items.isEmpty())) {
                previewing = true
                st.copy(items = items.distinctBy(dedupeKey), loaded = true)
            } else st
        }
    }

    fun loadMore() {
        val s = _state.value
        val page = next
        if (s.loading || s.loadingMore || s.endReached || page == null || s.moreError != null) return
        _state.update { it.copy(loadingMore = true) }
        job = scope.launch {
            try {
                val r = more(page)
                next = r.nextPage
                _state.update {
                    val keys = it.items.map(dedupeKey).toHashSet()
                    it.copy(
                        items = it.items + r.items.filter { x -> keys.add(dedupeKey(x)) },
                        loadingMore = false,
                        endReached = r.nextPage == null || !Page.isValid(r.nextPage),
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loadingMore = false, moreError = describe(e)) }
            }
        }
    }

    fun retryMore() {
        _state.update { it.copy(moreError = null) }
        loadMore()
    }
}

/** YouTube's own words out of the extractor's `Got error UNPLAYABLE: "This video is not available"`. */
fun youTubeReason(message: String): String =
    Regex("^Got error \\w+: \"(.*)\"$", RegexOption.DOT_MATCHES_ALL).find(message)?.groupValues?.get(1) ?: message

fun describe(e: Throwable): String {
    val name = e::class.java.simpleName
    return when {
        e is java.net.UnknownHostException || e is java.net.ConnectException -> "You're offline. Check your connection and try again."
        e is java.net.SocketTimeoutException -> "YouTube took too long to answer. Try again."
        name.contains("ReCaptcha") -> "YouTube is asking to confirm you're not a bot. Try again later or on another network."
        name.contains("ContentNotAvailable") || name.contains("NotAvailable") -> youTubeReason(e.message.orEmpty()).ifBlank { "This content isn't available." }
        e is java.io.IOException -> "Couldn't reach YouTube. Check your connection."
        else -> e.message?.takeIf { it.length < 160 } ?: "Something went wrong."
    }
}
