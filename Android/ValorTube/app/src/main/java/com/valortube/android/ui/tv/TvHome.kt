package com.valortube.android.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.valortube.android.ui.components.shimmer
import com.valortube.android.ui.theme.StreamTubeTheme
import com.valortube.android.util.Format
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.valortube.android.AppContainer
import com.valortube.android.data.Kiosk
import com.valortube.android.data.SearchFilter
import com.valortube.android.data.innertube.SearchFilters
import com.valortube.android.data.innertube.YouTubeWeb
import com.valortube.android.data.model.VideoItem
import com.valortube.android.ui.screens.home.HomeTab
import com.valortube.android.ui.screens.home.HomeViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.Page
import androidx.compose.ui.focus.focusRequester

/** One TV Home category chip: a kiosk feed, an Explore channel, or a special (All / Recently uploaded). */
private data class TvHomeChipDef(
    val label: String,
    val kiosk: Kiosk?,
    val exploreId: String?,
    val fallbackQuery: String,
)

/** One shelf row displayed on TV Home (supports horizontal infinite scroll). */
data class TvShelfData(
    val key: String,
    val title: String,
    val videos: List<VideoItem>,
    val isShorts: Boolean = false,
    val loadingMore: Boolean = false,
    val hasMore: Boolean = true,
)

/** State for one non-"All" category tab on TV Home (vertical + horizontal pagination). */
data class TvCategoryPageState(
    val shelves: List<TvShelfData> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val hasMore: Boolean = true,
    val error: String? = null,
)

/** Appends [incoming] videos after [existing] while deduplicating by video id. */
internal fun appendUniqueVideos(existing: List<VideoItem>, incoming: List<VideoItem>): List<VideoItem> {
    if (incoming.isEmpty()) return existing
    val seen = existing.mapTo(HashSet(existing.size + incoming.size)) { it.id }
    val added = incoming.filter { seen.add(it.id) }
    return if (added.isEmpty()) existing else existing + added
}

/** Splits a flat video list into clean horizontal shelves for category browse pages. */
internal fun splitIntoShelves(
    videos: List<VideoItem>,
    baseKey: String,
    titles: List<String>,
    chunkSize: Int = 14,
): List<TvShelfData> {
    if (videos.isEmpty()) return emptyList()
    val chunks = videos.chunked(chunkSize)
    return chunks.mapIndexed { idx, chunk ->
        val title = titles.getOrElse(idx) { "${titles.firstOrNull().orEmpty()} • More ${idx + 1}" }
        TvShelfData(
            key = "$baseKey:$idx",
            title = title,
            videos = chunk,
            isShorts = chunk.all { it.isShort },
            hasMore = true,
        )
    }
}

private val TV_HOME_CHIPS = listOf(
    TvHomeChipDef("All", null, null, "popular videos"),
    TvHomeChipDef("Recently uploaded", null, null, "new videos today"),
    TvHomeChipDef("Music", Kiosk.Music, null, "music"),
    TvHomeChipDef("Gaming", Kiosk.Gaming, null, "gaming"),
    TvHomeChipDef("News", null, "UCYfdidRxbB8Qhf0Nx7ioOYw", "breaking news"),
    TvHomeChipDef("Sports", null, "UCEgdi0XIXXZ-qJOFPf4JSKw", "sports highlights"),
    TvHomeChipDef("Live", Kiosk.Live, null, "live now"),
    TvHomeChipDef("Fashion & Beauty", null, "UCrpQ4p1Ql_hG8rKXIKM1MOQ", "fashion beauty"),
    TvHomeChipDef("Learning", null, "UCtFRv9O2AHqOZjjynzrv-xg", "science education"),
    TvHomeChipDef("Podcasts", Kiosk.Podcasts, null, "podcast"),
    TvHomeChipDef("Movies & trailers", Kiosk.Movies, null, "official trailer"),
)

private sealed interface ShelfFeedSource {
    data class KioskTopic(val kiosk: Kiosk, val fallbackQuery: String) : ShelfFeedSource
    data class ExploreTopic(val channelId: String, val fallbackQuery: String) : ShelfFeedSource
    data class SearchTopic(val query: String, val filters: SearchFilters? = null) : ShelfFeedSource
    data class RelatedSeed(val seedVideoId: String) : ShelfFeedSource
}

private class ShelfCursor(val source: ShelfFeedSource) {
    var kioskPage: Page? = null
    var kioskExhausted = false
    var exploreCont: String? = null
    var exploreExhausted = false
    var searchPage: Page? = null
    var webSearchCont: String? = null
    var searchStarted = false
    var relatedIndex = 0
    val triedSeeds = HashSet<String>()
    var inFlight = false
    var exhausted = false
}

private data class ExtraSectionSpec(
    val key: String,
    val title: String,
    val source: ShelfFeedSource,
)

private val EXTRA_ALL_SECTIONS = listOf(
    ExtraSectionSpec("all:learning", "Learning", ShelfFeedSource.ExploreTopic("UCtFRv9O2AHqOZjjynzrv-xg", "science education")),
    ExtraSectionSpec("all:fashion", "Fashion & Beauty", ShelfFeedSource.ExploreTopic("UCrpQ4p1Ql_hG8rKXIKM1MOQ", "fashion beauty")),
    ExtraSectionSpec("all:trending", "Trending now", ShelfFeedSource.SearchTopic("trending videos today")),
    ExtraSectionSpec("all:tech", "Technology & Gadgets", ShelfFeedSource.SearchTopic("technology review gadgets")),
    ExtraSectionSpec("all:comedy", "Comedy", ShelfFeedSource.SearchTopic("stand up comedy funny sketches")),
    ExtraSectionSpec("all:cooking", "Cooking & Food", ShelfFeedSource.SearchTopic("cooking recipes street food")),
    ExtraSectionSpec("all:documentary", "Documentaries", ShelfFeedSource.SearchTopic("full documentary")),
    ExtraSectionSpec("all:science", "Science & Space", ShelfFeedSource.SearchTopic("science space documentary")),
    ExtraSectionSpec("all:travel", "Travel & Adventure", ShelfFeedSource.SearchTopic("travel vlog destinations")),
    ExtraSectionSpec("all:cars", "Cars & Motors", ShelfFeedSource.SearchTopic("car review supercars")),
    ExtraSectionSpec("all:fitness", "Fitness & Health", ShelfFeedSource.SearchTopic("home workout fitness")),
    ExtraSectionSpec("all:diy", "DIY & Crafts", ShelfFeedSource.SearchTopic("diy woodworking builds")),
)

/**
 * Manages TV Home shelves with horizontal and vertical infinite scrolling
 * across "All" and every category chip.
 */
class TvHomeViewModel(private val c: AppContainer) : ViewModel() {
    private val _continueWatching = MutableStateFlow<List<Pair<VideoItem, Float>>>(emptyList())
    val continueWatching: StateFlow<List<Pair<VideoItem, Float>>> = _continueWatching.asStateFlow()

    private val _watchAgain = MutableStateFlow<List<VideoItem>>(emptyList())
    val watchAgain: StateFlow<List<VideoItem>> = _watchAgain.asStateFlow()

    private val _shortsShelf = MutableStateFlow(TvShelfData("shorts", "Shorts", emptyList(), isShorts = true, hasMore = true))
    val shortsShelf: StateFlow<TvShelfData> = _shortsShelf.asStateFlow()

    private val _allShelves = MutableStateFlow<List<TvShelfData>>(emptyList())
    val allShelves: StateFlow<List<TvShelfData>> = _allShelves.asStateFlow()

    private val _allLoadingMore = MutableStateFlow(false)
    val allLoadingMore: StateFlow<Boolean> = _allLoadingMore.asStateFlow()

    private val _categoryStates = MutableStateFlow<Map<String, TvCategoryPageState>>(emptyMap())
    val categoryStates: StateFlow<Map<String, TvCategoryPageState>> = _categoryStates.asStateFlow()

    private val shelfCursors = HashMap<String, ShelfCursor>()
    private val categoryCursors = HashMap<String, ShelfCursor>()
    private var shortsToken: String? = null
    private var shortsLoading = false
    private var shortsSeeded = false
    private var allInitialized = false
    private var nextExtraIndex = 0
    private val usedRelatedSeeds = HashSet<String>()
    private var dynamicShelfCount = 0

    init {
        loadInitialAll()
    }

    private fun loadInitialAll() {
        if (allInitialized) return
        allInitialized = true
        viewModelScope.launch {
            val history = runCatching { c.library.recentHistory(40) }.getOrDefault(emptyList())
            val cw = history
                .filter { it.positionMs > 5_000 && it.durationSec > 0 }
                .map { entry ->
                    entry.toVideo() to (entry.positionMs.toFloat() / (entry.durationSec * 1000f)).coerceIn(0f, 1f)
                }
            _continueWatching.value = cw
            val cwIds = cw.mapTo(HashSet()) { it.first.id }

            val again = history
                .filter { !it.isShort && it.videoId !in cwIds }
                .map { it.toVideo() }
                .distinctBy { it.id }
            _watchAgain.value = again

            val seedVideos = history.filter { !it.isShort && it.title.isNotBlank() }.distinctBy { it.videoId }.take(2)
            seedVideos.forEach { usedRelatedSeeds.add(it.videoId) }

            val initialSpecs = buildList {
                seedVideos.forEach { h ->
                    add(
                        ExtraSectionSpec(
                            key = "all:because:${h.videoId}",
                            title = "Because you watched ${h.title}",
                            source = ShelfFeedSource.RelatedSeed(h.videoId),
                        ),
                    )
                }
                add(ExtraSectionSpec("all:music", "Music", ShelfFeedSource.KioskTopic(Kiosk.Music, "music")))
                add(ExtraSectionSpec("all:gaming", "Gaming", ShelfFeedSource.KioskTopic(Kiosk.Gaming, "gaming")))
                add(ExtraSectionSpec("all:live", "Live now", ShelfFeedSource.KioskTopic(Kiosk.Live, "live now")))
                add(ExtraSectionSpec("all:news", "News", ShelfFeedSource.ExploreTopic("UCYfdidRxbB8Qhf0Nx7ioOYw", "breaking news")))
                add(ExtraSectionSpec("all:sports", "Sports", ShelfFeedSource.ExploreTopic("UCEgdi0XIXXZ-qJOFPf4JSKw", "sports highlights")))
                add(ExtraSectionSpec("all:podcasts", "Podcasts", ShelfFeedSource.KioskTopic(Kiosk.Podcasts, "podcast")))
                add(ExtraSectionSpec("all:movies", "Movies & trailers", ShelfFeedSource.KioskTopic(Kiosk.Movies, "official trailer")))
            }

            val loaded = coroutineScope {
                initialSpecs.map { spec ->
                    async { loadSpecShelf(spec) }
                }.awaitAll().filterNotNull()
            }
            _allShelves.value = loaded
        }
        loadMoreShorts()
    }

    fun seedShortsFromHome(homeShorts: List<VideoItem>) {
        if (homeShorts.isEmpty()) return
        _shortsShelf.update { cur ->
            cur.copy(videos = appendUniqueVideos(cur.videos, homeShorts))
        }
        if (!shortsSeeded && homeShorts.size < 10) {
            shortsSeeded = true
            loadMoreShorts()
        }
    }

    fun loadMoreShorts() {
        if (shortsLoading) return
        shortsLoading = true
        _shortsShelf.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            try {
                val seed = if (shortsToken == null) _shortsShelf.value.videos.lastOrNull()?.id else null
                // Signed in (web session or TV sign-in), the feed is the account's own; if that's refused, the public one.
                val signedIn = c.account.shortsReader()?.let { (client, auth) ->
                    runCatching { YouTubeWeb.shortsFeed(shortsToken, seed, auth, client) }.getOrNull()
                }
                val fetched: Pair<List<VideoItem>, String?> = signedIn
                    ?: runCatching { YouTubeWeb.shortsFeed(shortsToken, seed) }
                        .getOrElse { emptyList<VideoItem>() to null }
                val (items, nextToken) = fetched
                shortsToken = nextToken
                _shortsShelf.update { cur ->
                    val merged = appendUniqueVideos(cur.videos, items)
                    cur.copy(
                        videos = merged,
                        loadingMore = false,
                        hasMore = nextToken != null || items.isNotEmpty(),
                    )
                }
            } finally {
                shortsLoading = false
            }
        }
    }

    fun loadMoreAllShelf(shelfKey: String) {
        val cursor = shelfCursors[shelfKey] ?: return
        if (cursor.inFlight || cursor.exhausted) return
        cursor.inFlight = true
        updateAllShelf(shelfKey) { it.copy(loadingMore = true) }
        viewModelScope.launch {
            try {
                val current = _allShelves.value.firstOrNull { it.key == shelfKey }?.videos.orEmpty()
                val incoming = fetchNextForCursor(cursor, current)
                updateAllShelf(shelfKey) { shelf ->
                    val merged = appendUniqueVideos(shelf.videos, incoming)
                    shelf.copy(videos = merged, loadingMore = false, hasMore = !cursor.exhausted)
                }
            } finally {
                cursor.inFlight = false
            }
        }
    }

    fun loadMoreAllSections(seedCandidates: List<VideoItem>) {
        if (_allLoadingMore.value) return
        _allLoadingMore.value = true
        viewModelScope.launch {
            try {
                val specs = ArrayList<ExtraSectionSpec>(2)
                while (specs.size < 2 && nextExtraIndex < EXTRA_ALL_SECTIONS.size) {
                    specs += EXTRA_ALL_SECTIONS[nextExtraIndex++]
                }
                while (specs.size < 2) {
                    val candidate = seedCandidates.firstOrNull { !it.isShort && it.title.isNotBlank() && usedRelatedSeeds.add(it.id) }
                    if (candidate != null) {
                        specs += ExtraSectionSpec(
                            key = "all:more:${candidate.id}",
                            title = "More like ${candidate.title}",
                            source = ShelfFeedSource.RelatedSeed(candidate.id),
                        )
                    } else {
                        val fallbackQueries = listOf(
                            "music live performance", "gaming walkthrough", "science explained",
                            "nature wildlife 4k", "world news today", "indie film short",
                        )
                        val q = fallbackQueries[dynamicShelfCount % fallbackQueries.size]
                        val idx = dynamicShelfCount++
                        specs += ExtraSectionSpec(
                            key = "all:discover:$idx",
                            title = q.replaceFirstChar { it.uppercase() },
                            source = ShelfFeedSource.SearchTopic(q),
                        )
                    }
                }
                val fetched = coroutineScope {
                    specs.map { spec -> async { loadSpecShelf(spec) } }.awaitAll().filterNotNull()
                }
                if (fetched.isNotEmpty()) {
                    _allShelves.update { existing ->
                        val keys = existing.mapTo(HashSet()) { it.key }
                        existing + fetched.filter { keys.add(it.key) }
                    }
                }
            } finally {
                _allLoadingMore.value = false
            }
        }
    }

    fun ensureCategoryLoaded(chipLabel: String) {
        val def = TV_HOME_CHIPS.firstOrNull { it.label == chipLabel } ?: return
        if (def.label == "All") return
        val current = _categoryStates.value[chipLabel]
        if (current != null && (current.loading || current.shelves.isNotEmpty())) return

        updateCategory(chipLabel) { TvCategoryPageState(loading = true, error = null) }
        viewModelScope.launch {
            try {
                when {
                    chipLabel == "Recently uploaded" -> {
                        val cursor = categoryCursors.getOrPut(chipLabel) {
                            ShelfCursor(ShelfFeedSource.SearchTopic("new videos", SearchFilters(date = 2)))
                        }
                        val local = loadLocalRecent()
                        val initial = if (local.size >= 12) {
                            local
                        } else {
                            val fresh = fetchNextForCursor(cursor, local)
                            appendUniqueVideos(local, fresh)
                        }
                        val shelves = splitIntoShelves(
                            initial,
                            baseKey = "cat:recent",
                            titles = listOf("Recently uploaded", "Uploaded today"),
                            chunkSize = 14,
                        )
                        shelves.forEach { s -> shelfCursors[s.key] = cursor }
                        updateCategory(chipLabel) {
                            TvCategoryPageState(shelves = shelves, loading = false, hasMore = true)
                        }
                    }
                    def.exploreId != null -> {
                        val cursor = categoryCursors.getOrPut(chipLabel) {
                            ShelfCursor(ShelfFeedSource.ExploreTopic(def.exploreId, def.fallbackQuery))
                        }
                        val page = runCatching { c.youtube.exploreShelvesPage(def.exploreId) }.getOrNull()
                        cursor.exploreCont = page?.continuation
                        if (page?.continuation == null) cursor.exploreExhausted = true
                        var shelves = page?.shelves.orEmpty().mapIndexedNotNull { idx, shelf ->
                            val vids = shelf.items.filterIsInstance<VideoItem>()
                            if (vids.isEmpty()) null
                            else TvShelfData(
                                key = "cat:${def.label}:$idx",
                                title = shelf.title.ifBlank { def.label },
                                videos = vids,
                                isShorts = shelf.shorts,
                                hasMore = true,
                            )
                        }
                        if (shelves.isEmpty()) {
                            val fallback = fetchNextForCursor(cursor, emptyList())
                            shelves = splitIntoShelves(fallback, "cat:${def.label}", listOf(def.label, "Popular in ${def.label}"))
                        }
                        shelves.forEach { s ->
                            shelfCursors[s.key] = ShelfCursor(ShelfFeedSource.SearchTopic("${def.label} ${s.title}".trim()))
                        }
                        updateCategory(chipLabel) {
                            TvCategoryPageState(shelves = shelves, loading = false, hasMore = true)
                        }
                    }
                    def.kiosk != null -> {
                        val cursor = categoryCursors.getOrPut(chipLabel) {
                            ShelfCursor(ShelfFeedSource.KioskTopic(def.kiosk, def.fallbackQuery))
                        }
                        val items = fetchNextForCursor(cursor, emptyList())
                        val shelves = splitIntoShelves(
                            items,
                            baseKey = "cat:${def.label}",
                            titles = listOf("Top in ${def.label}", "Popular in ${def.label}", "Trending ${def.label}"),
                            chunkSize = 14,
                        )
                        shelves.forEach { s -> shelfCursors[s.key] = ShelfCursor(ShelfFeedSource.KioskTopic(def.kiosk, def.fallbackQuery)) }
                        updateCategory(chipLabel) {
                            TvCategoryPageState(shelves = shelves, loading = false, hasMore = true)
                        }
                    }
                }
            } catch (e: Exception) {
                updateCategory(chipLabel) {
                    TvCategoryPageState(loading = false, hasMore = false, error = e.message ?: "Couldn't load $chipLabel right now.")
                }
            }
        }
    }

    fun loadMoreCategory(chipLabel: String) {
        val state = _categoryStates.value[chipLabel] ?: return
        if (state.loading || state.loadingMore || !state.hasMore) return
        val cursor = categoryCursors[chipLabel] ?: return
        if (cursor.inFlight || cursor.exhausted) return
        cursor.inFlight = true
        updateCategory(chipLabel) { it.copy(loadingMore = true) }

        viewModelScope.launch {
            try {
                val existingVideos = state.shelves.flatMap { it.videos }
                if (cursor.source is ShelfFeedSource.ExploreTopic && !cursor.exploreExhausted) {
                    val cont = cursor.exploreCont
                    if (cont != null) {
                        val page = runCatching { c.youtube.exploreShelvesPage(cursor.source.channelId, cont) }.getOrNull()
                        cursor.exploreCont = page?.continuation
                        if (page?.continuation == null) cursor.exploreExhausted = true
                        val newShelves = page?.shelves.orEmpty().mapIndexedNotNull { idx, s ->
                            val vids = s.items.filterIsInstance<VideoItem>()
                            if (vids.isEmpty()) null
                            else {
                                val shelfIndex = state.shelves.size + idx
                                TvShelfData(
                                    key = "cat:$chipLabel:$shelfIndex",
                                    title = s.title.ifBlank { "More in $chipLabel" },
                                    videos = vids,
                                    isShorts = s.shorts,
                                    hasMore = true,
                                ).also { shelfCursors[it.key] = ShelfCursor(ShelfFeedSource.SearchTopic("$chipLabel ${it.title}".trim())) }
                            }
                        }
                        if (newShelves.isNotEmpty()) {
                            updateCategory(chipLabel) { cur ->
                                cur.copy(shelves = cur.shelves + newShelves, loadingMore = false, hasMore = true)
                            }
                            return@launch
                        }
                    } else {
                        cursor.exploreExhausted = true
                    }
                }

                val incoming = fetchNextForCursor(cursor, existingVideos)
                val seenIds = existingVideos.mapTo(HashSet()) { it.id }
                val fresh = incoming.filter { seenIds.add(it.id) }
                if (fresh.isNotEmpty()) {
                    val shelfIdx = state.shelves.size
                    val title = if (chipLabel == "Recently uploaded") "More recent uploads" else "More in $chipLabel"
                    val newShelf = TvShelfData(
                        key = "cat:$chipLabel:$shelfIdx",
                        title = title,
                        videos = fresh,
                        hasMore = true,
                    )
                    val def = TV_HOME_CHIPS.firstOrNull { it.label == chipLabel }
                    shelfCursors[newShelf.key] = ShelfCursor(ShelfFeedSource.SearchTopic(def?.fallbackQuery ?: chipLabel))
                    updateCategory(chipLabel) { cur ->
                        cur.copy(shelves = cur.shelves + newShelf, loadingMore = false, hasMore = !cursor.exhausted)
                    }
                } else {
                    updateCategory(chipLabel) { it.copy(loadingMore = false, hasMore = !cursor.exhausted) }
                }
            } finally {
                cursor.inFlight = false
            }
        }
    }

    fun loadMoreCategoryShelf(chipLabel: String, shelfKey: String) {
        val state = _categoryStates.value[chipLabel] ?: return
        val shelf = state.shelves.firstOrNull { it.key == shelfKey } ?: return
        val cursor = shelfCursors[shelfKey] ?: return
        if (cursor.inFlight || cursor.exhausted) return
        cursor.inFlight = true
        updateCategoryShelf(chipLabel, shelfKey) { it.copy(loadingMore = true) }

        viewModelScope.launch {
            try {
                val incoming = fetchNextForCursor(cursor, shelf.videos)
                updateCategoryShelf(chipLabel, shelfKey) { cur ->
                    val merged = appendUniqueVideos(cur.videos, incoming)
                    cur.copy(videos = merged, loadingMore = false, hasMore = !cursor.exhausted)
                }
            } finally {
                cursor.inFlight = false
            }
        }
    }

    private suspend fun loadLocalRecent(): List<VideoItem> {
        val cutoff = System.currentTimeMillis() - 14L * 86_400_000
        val avatars = runCatching { c.db.subscriptions().list().associate { it.channelUrl to it.avatar } }.getOrDefault(emptyMap())
        val fromFeed = runCatching { c.db.feed().latest(300) }.getOrDefault(emptyList())
            .filter { it.uploadedAt >= cutoff }
            .map { it.toVideo(avatars[it.channelUrl]) }
        return fromFeed.distinctBy { it.id }.sortedByDescending { it.uploadedAt ?: 0 }
    }

    private suspend fun loadSpecShelf(spec: ExtraSectionSpec): TvShelfData? {
        val cursor = shelfCursors.getOrPut(spec.key) { ShelfCursor(spec.source) }
        val items = fetchNextForCursor(cursor, emptyList())
        if (items.isEmpty()) return null
        return TvShelfData(
            key = spec.key,
            title = spec.title,
            videos = items,
            isShorts = items.all { it.isShort },
            hasMore = !cursor.exhausted,
        )
    }

    private suspend fun fetchNextForCursor(cursor: ShelfCursor, existing: List<VideoItem>): List<VideoItem> {
        return when (val src = cursor.source) {
            is ShelfFeedSource.KioskTopic -> {
                if (!cursor.kioskExhausted) {
                    val res = if (cursor.kioskPage == null) {
                        runCatching { c.youtube.kiosk(src.kiosk) }.getOrNull()
                    } else {
                        runCatching { c.youtube.kioskMore(src.kiosk, cursor.kioskPage!!) }.getOrNull()
                    }
                    cursor.kioskPage = res?.nextPage
                    if (res == null || res.nextPage == null) cursor.kioskExhausted = true
                    val vids = res?.items?.filterIsInstance<VideoItem>().orEmpty()
                    if (vids.isNotEmpty()) return vids
                }
                fetchSearchNext(cursor, src.fallbackQuery, null)
            }
            is ShelfFeedSource.ExploreTopic -> {
                if (!cursor.exploreExhausted) {
                    val page = runCatching { c.youtube.exploreShelvesPage(src.channelId, cursor.exploreCont) }.getOrNull()
                    cursor.exploreCont = page?.continuation
                    if (page == null || page.continuation == null) cursor.exploreExhausted = true
                    val vids = page?.shelves?.flatMap { it.items }?.filterIsInstance<VideoItem>().orEmpty()
                    if (vids.isNotEmpty()) return vids
                }
                fetchSearchNext(cursor, src.fallbackQuery, null)
            }
            is ShelfFeedSource.SearchTopic -> fetchSearchNext(cursor, src.query, src.filters)
            is ShelfFeedSource.RelatedSeed -> {
                val seed = if (cursor.triedSeeds.isEmpty()) {
                    src.seedVideoId
                } else {
                    existing.drop(cursor.relatedIndex).firstOrNull { it.id !in cursor.triedSeeds }?.id
                }
                if (seed == null) {
                    cursor.exhausted = true
                    return emptyList()
                }
                cursor.triedSeeds.add(seed)
                cursor.relatedIndex = (cursor.relatedIndex + 1).coerceAtMost(existing.size)
                runCatching { YouTubeWeb.related(seed).filterIsInstance<VideoItem>().filter { !it.isShort } }
                    .getOrDefault(emptyList())
            }
        }
    }

    private suspend fun fetchSearchNext(cursor: ShelfCursor, query: String, filters: SearchFilters?): List<VideoItem> {
        if (filters != null) {
            val page = if (!cursor.searchStarted) {
                cursor.searchStarted = true
                runCatching { YouTubeWeb.search(query, filters) }.getOrNull()
            } else {
                val tok = cursor.webSearchCont ?: run { cursor.exhausted = true; return emptyList() }
                runCatching { YouTubeWeb.searchMore(tok) }.getOrNull()
            }
            cursor.webSearchCont = page?.continuation
            if (page?.continuation == null) cursor.exhausted = true
            return page?.items?.filterIsInstance<VideoItem>().orEmpty()
        }
        val res = if (!cursor.searchStarted) {
            cursor.searchStarted = true
            runCatching { c.youtube.search(query, SearchFilter.Videos) }.getOrNull()
        } else {
            val page = cursor.searchPage ?: run { cursor.exhausted = true; return emptyList() }
            runCatching { c.youtube.searchMore(query, SearchFilter.Videos, page) }.getOrNull()
        }
        cursor.searchPage = res?.nextPage
        if (res?.nextPage == null) cursor.exhausted = true
        return res?.items?.filterIsInstance<VideoItem>().orEmpty()
    }

    private fun updateAllShelf(key: String, transform: (TvShelfData) -> TvShelfData) {
        _allShelves.update { list -> list.map { if (it.key == key) transform(it) else it } }
    }

    private fun updateCategory(label: String, transform: (TvCategoryPageState) -> TvCategoryPageState) {
        _categoryStates.update { map -> map + (label to transform(map[label] ?: TvCategoryPageState())) }
    }

    private fun updateCategoryShelf(label: String, shelfKey: String, transform: (TvShelfData) -> TvShelfData) {
        updateCategory(label) { state ->
            state.copy(shelves = state.shelves.map { if (it.key == shelfKey) transform(it) else it })
        }
    }
}

/**
 * TV Home, YouTube-TV style shelf stack under a category chip row:
 * All = Continue watching → Recommended for you (infinite) → Your channels →
 * Latest from your subscriptions → Shorts (infinite) → Because you watched →
 * Watch again → Topic & Discovery shelves (infinite vertically & horizontally);
 * category chips also support both vertical and horizontal infinite scroll.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun TvHome(
    container: AppContainer,
    preview: TvPreviewHolder,
    onPlay: (VideoItem, List<VideoItem>) -> Unit,
    onOpenShorts: (List<VideoItem>, Int) -> Unit,
    onOpenChannel: (String, String?) -> Unit,
) {
    val homeVm: HomeViewModel = viewModel { HomeViewModel(container) }
    val tvHomeVm: TvHomeViewModel = viewModel { TvHomeViewModel(container) }

    LaunchedEffect(Unit) { homeVm.pager(HomeTab.ForYou).load() }
    val forYou by homeVm.pager(HomeTab.ForYou).state.collectAsState()
    val subscriptions by container.library.subscriptions.collectAsState(initial = emptyList())
    val subsFeed by container.feed.feed.collectAsState(initial = emptyList())

    val continueWatching by tvHomeVm.continueWatching.collectAsState()
    val watchAgain by tvHomeVm.watchAgain.collectAsState()
    val shortsShelf by tvHomeVm.shortsShelf.collectAsState()
    val allShelves by tvHomeVm.allShelves.collectAsState()
    val allLoadingMore by tvHomeVm.allLoadingMore.collectAsState()
    val categoryStates by tvHomeVm.categoryStates.collectAsState()

    val chips = TV_HOME_CHIPS
    var chipLabel by rememberSaveable { mutableStateOf("All") }
    val chipFocusers = remember(chips) { chips.map { FocusRequester() } }
    val chip = chips.firstOrNull { it.label == chipLabel } ?: chips.first()
    val showAll = chipLabel == "All"

    LaunchedEffect(chipLabel) {
        if (chipLabel != "All") tvHomeVm.ensureCategoryLoaded(chipLabel)
    }

    val forYouVideos = remember(forYou.items) { forYou.items.filterIsInstance<VideoItem>() }
    val homeShorts = remember(forYouVideos) { forYouVideos.filter { it.isShort } }
    LaunchedEffect(homeShorts) { tvHomeVm.seedShortsFromHome(homeShorts) }

    val regular = remember(forYouVideos) { forYouVideos.filter { !it.isShort } }
    val subsVideos = remember(subsFeed) { subsFeed.filter { !it.isShort } }

    // Featured Stage: resume the most recent episode in progress, otherwise
    // spotlight the first recommendation. Categories keep their own shelves.
    val featuredPair = if (showAll) {
        continueWatching.firstOrNull() ?: regular.firstOrNull()?.let { it to null }
    } else null
    val featuredVideo = featuredPair?.first
    val featuredProgress = featuredPair?.second

    val firstShelfKey = when {
        featuredVideo != null -> "hero"
        subsVideos.isNotEmpty() -> "subs"
        shortsShelf.videos.isNotEmpty() -> "shorts"
        watchAgain.isNotEmpty() -> "watch_again"
        else -> allShelves.firstOrNull()?.key
    }

    val memory = LocalTvFocusMemory.current
    LaunchedEffect(continueWatching.isNotEmpty(), regular.isNotEmpty(), allShelves.isNotEmpty()) {
        if ((continueWatching.isNotEmpty() || regular.isNotEmpty() || allShelves.isNotEmpty()) && memory?.lastKey == null) {
            memory?.request("home:first")
        }
    }

    val listState = rememberLazyListState()
    val catState = categoryStates[chipLabel]

    LaunchedEffect(listState, chipLabel, allShelves.size, catState?.shelves?.size) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            last to info.totalItemsCount
        }.collect { (last, total) ->
            if (total > 1 && last >= total - 2) {
                if (chipLabel == "All") {
                    tvHomeVm.loadMoreAllSections(regular + watchAgain)
                } else {
                    tvHomeVm.loadMoreCategory(chipLabel)
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (showAll && forYou.loading && regular.isEmpty() && continueWatching.isEmpty() && allShelves.isEmpty()) {
            TvHomeLoading()
            return@Box
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(30.dp),
            contentPadding = PaddingValues(bottom = 48.dp),
        ) {
            item(key = "chips") {
                // Non-lazy Row: every chip stays composed so explicit tvRowLeftRight
                // requesters are always attached.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    // Keep the chip viewport clear of the floating account pill
                    // in the top-right corner; padding must sit outside the scroll.
                    modifier = Modifier.fillMaxWidth().padding(end = 72.dp).horizontalScroll(rememberScrollState()),
                ) {
                    chips.forEachIndexed { index, def ->
                        TvChip(
                            def.label,
                            selected = def.label == chipLabel,
                            modifier = Modifier
                                .focusRequester(chipFocusers[index])
                                .tvRowLeftRight(
                                    prev = chipFocusers.getOrNull(index - 1),
                                    next = chipFocusers.getOrNull(index + 1),
                                    memory = memory,
                                ),
                        ) { chipLabel = def.label }
                    }
                }
            }

            if (showAll && featuredVideo != null) {
                item(key = "featured") {
                    val queue = when {
                        continueWatching.any { it.first.id == featuredVideo.id } -> continueWatching.map { it.first }
                        else -> regular
                    }
                    TvFeatured(
                        video = featuredVideo,
                        progress = featuredProgress,
                        memoryKey = if (firstShelfKey == "hero") "home:first" else "home:hero",
                        onClick = { onPlay(featuredVideo, queue) },
                    )
                }
            }

            if (showAll && continueWatching.isNotEmpty()) {
                item(key = "continue") {
                    TvShelf(
                        title = "Continue watching",
                        videos = continueWatching.map { it.first },
                        shelfKey = if (firstShelfKey == "continue") "home" else "continue",
                        onClick = { v -> onPlay(v, continueWatching.map { it.first }) },
                    ) { video, modifier, memoryKey, click ->
                        val p = continueWatching.firstOrNull { it.first.id == video.id }?.second
                        TvCard(
                            video = video, container = container, preview = preview,
                            progress = p, memoryKey = memoryKey, modifier = modifier, onClick = click,
                        )
                    }
                }
            }

            if (showAll && regular.isNotEmpty()) {
                item(key = "foryou") {
                    TvShelf(
                        title = "Recommended for you",
                        videos = regular,
                        shelfKey = if (firstShelfKey == "foryou") "home" else "home:foryou",
                        onClick = { v -> onPlay(v, regular) },
                        onLoadMore = { homeVm.pager(HomeTab.ForYou).loadMore() },
                        loadingMore = forYou.loadingMore,
                    ) { video, modifier, memoryKey, click ->
                        TvCard(
                            video = video, container = container, preview = preview,
                            memoryKey = memoryKey, modifier = modifier, onClick = click,
                        )
                    }
                }
            }

            if (showAll && subscriptions.isNotEmpty()) {
                item(key = "channels") {
                    Column {
                        Row(
                            Modifier.padding(bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.width(4.dp).height(20.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(StreamTubeTheme.extra.brand),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("Your channels", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        }
                        val circlesState = rememberLazyListState()
                        val circlesScope = rememberCoroutineScope()
                        val circleFocuserMap = remember { mutableMapOf<String, FocusRequester>() }
                        val circleFocusers = subscriptions.map { circleFocuserMap.getOrPut(it.channelUrl) { FocusRequester() } }
                        LazyRow(state = circlesState, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(subscriptions, key = { _, s -> s.channelUrl }) { index, sub ->
                                TvChannelCircle(
                                    name = sub.name,
                                    avatar = sub.avatar,
                                    modifier = Modifier
                                        .focusRequester(circleFocusers[index])
                                        .tvRowLeftRight(
                                            prev = circleFocusers.getOrNull(index - 1),
                                            next = circleFocusers.getOrNull(index + 1),
                                            memory = memory,
                                            onUnattachedPrev = if (index > 0) {
                                                {
                                                    circlesScope.launch {
                                                        circlesState.scrollToItem(index - 1)
                                                        delay(16)
                                                        runCatching { circleFocusers[index - 1].requestFocus() }
                                                    }
                                                }
                                            } else null,
                                            onUnattachedNext = if (index < subscriptions.lastIndex) {
                                                {
                                                    circlesScope.launch {
                                                        circlesState.scrollToItem(index + 1)
                                                        delay(16)
                                                        runCatching { circleFocusers[index + 1].requestFocus() }
                                                    }
                                                }
                                            } else null,
                                        ),
                                    onClick = { onOpenChannel(sub.channelUrl, sub.name) },
                                )
                            }
                        }
                    }
                }
            }

            if (showAll && subsVideos.isNotEmpty()) {
                item(key = "subs") {
                    TvShelf(
                        title = "Latest from your subscriptions",
                        videos = subsVideos,
                        shelfKey = if (firstShelfKey == "subs") "home" else "subs",
                        onClick = { v -> onPlay(v, subsVideos) },
                    ) { video, modifier, memoryKey, click ->
                        TvCard(video = video, container = container, preview = preview, memoryKey = memoryKey, modifier = modifier, onClick = click)
                    }
                }
            }

            if (showAll && shortsShelf.videos.isNotEmpty()) {
                item(key = "shorts") {
                    TvShelf(
                        title = "Shorts",
                        videos = shortsShelf.videos,
                        shelfKey = if (firstShelfKey == "shorts") "home" else "shorts",
                        onClick = { v ->
                            onOpenShorts(
                                shortsShelf.videos,
                                shortsShelf.videos.indexOfFirst { it.id == v.id }.coerceAtLeast(0),
                            )
                        },
                        onLoadMore = { tvHomeVm.loadMoreShorts() },
                        loadingMore = shortsShelf.loadingMore,
                    ) { video, modifier, memoryKey, click ->
                        TvShortCard(video = video, memoryKey = memoryKey, modifier = modifier, onClick = click)
                    }
                }
            }

            if (showAll && watchAgain.isNotEmpty()) {
                item(key = "watch_again") {
                    TvShelf(
                        title = "Watch again",
                        videos = watchAgain,
                        shelfKey = if (firstShelfKey == "watch_again") "home" else "watch_again",
                        onClick = { v -> onPlay(v, watchAgain) },
                    ) { video, modifier, memoryKey, click ->
                        TvCard(video = video, container = container, preview = preview, memoryKey = memoryKey, modifier = modifier, onClick = click)
                    }
                }
            }

            if (showAll) {
                items(allShelves, key = { it.key }) { shelf ->
                    TvShelf(
                        title = shelf.title,
                        videos = shelf.videos,
                        shelfKey = if (firstShelfKey == shelf.key) "home" else shelf.key,
                        onClick = { v -> onPlay(v, shelf.videos) },
                        onLoadMore = if (shelf.hasMore) { { tvHomeVm.loadMoreAllShelf(shelf.key) } } else null,
                        loadingMore = shelf.loadingMore,
                    ) { video, modifier, memoryKey, click ->
                        TvCard(video = video, container = container, preview = preview, memoryKey = memoryKey, modifier = modifier, onClick = click)
                    }
                }
                if (allLoadingMore) {
                    item(key = "all-loading-more") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(30.dp), strokeWidth = 3.dp)
                        }
                    }
                }
            } else {
                val state = catState ?: TvCategoryPageState(loading = true)
                when {
                    state.loading && state.shelves.isEmpty() -> {
                        item(key = "cat-loading") {
                            Column(verticalArrangement = Arrangement.spacedBy(30.dp)) {
                                repeat(3) { TvShelfSkeleton() }
                            }
                        }
                    }
                    state.error != null && state.shelves.isEmpty() -> {
                        item(key = "cat-error") {
                            Text(state.error, fontSize = 19.sp, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    state.shelves.isEmpty() -> {
                        item(key = "cat-empty") {
                            val emptyMsg = if (chipLabel == "Recently uploaded") {
                                "Nothing uploaded in the last two weeks from your subscriptions yet."
                            } else {
                                "Couldn't load ${chip.label} right now."
                            }
                            Text(emptyMsg, fontSize = 19.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    else -> {
                        items(state.shelves, key = { it.key }) { shelf ->
                            TvShelf(
                                title = shelf.title,
                                videos = shelf.videos,
                                shelfKey = shelf.key,
                                onClick = { v ->
                                    if (shelf.isShorts) {
                                        onOpenShorts(
                                            shelf.videos,
                                            shelf.videos.indexOfFirst { it.id == v.id }.coerceAtLeast(0),
                                        )
                                    } else {
                                        onPlay(v, shelf.videos)
                                    }
                                },
                                onLoadMore = if (shelf.hasMore) { { tvHomeVm.loadMoreCategoryShelf(chipLabel, shelf.key) } } else null,
                                loadingMore = shelf.loadingMore,
                            ) { video, modifier, memoryKey, click ->
                                if (shelf.isShorts) {
                                    TvShortCard(video = video, memoryKey = memoryKey, modifier = modifier, onClick = click)
                                } else {
                                    TvCard(video = video, container = container, preview = preview, memoryKey = memoryKey, modifier = modifier, onClick = click)
                                }
                            }
                        }
                        if (state.loadingMore) {
                            item(key = "cat-loading-more") {
                                Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(Modifier.size(30.dp), strokeWidth = 3.dp)
                                }
                            }
                        }
                    }
                }
            }

            if (showAll && forYou.error != null && regular.isEmpty() && allShelves.isEmpty()) {
                item(key = "error") {
                    Text(forYou.error!!, fontSize = 19.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/** Wide featured stage at the top of TV Home: panoramic art, scrim and an ember play CTA. */
@Composable
private fun TvFeatured(
    video: VideoItem,
    progress: Float?,
    memoryKey: String,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val memory = LocalTvFocusMemory.current
    val focusRequester = tvFocusKey(memoryKey)
    val resuming = progress != null && progress in 0.02f..0.95f
    val meta = listOfNotNull(
        video.channelName.ifBlank { null },
        video.viewCount.takeIf { it >= 0 }?.let { Format.views(LocalResources.current, it) },
        video.uploadedText,
    ).joinToString("  •  ")
    Box(
        Modifier
            .fillMaxWidth()
            .height(320.dp)
            .focusRequester(focusRequester)
            .onFocusChanged {
                val now = it.isFocused || it.hasFocus
                focused = now
                if (now) memory?.lastKey = memoryKey
            }
            .clip(RoundedCornerShape(24.dp))
            .border(
                width = if (focused) 3.dp else 0.dp,
                color = if (focused) StreamTubeTheme.extra.brand else Color.Transparent,
                shape = RoundedCornerShape(24.dp),
            )
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .tvActivateOnCenter(onClick)
            .focusable()
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = video.thumbnail,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = 0.88f),
                    0.48f to Color.Black.copy(alpha = 0.46f),
                    1f to Color.Black.copy(alpha = 0.12f),
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.10f),
                    1f to Color.Black.copy(alpha = 0.72f),
                ),
            ),
        )
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth(0.66f).padding(start = 36.dp, end = 16.dp, bottom = 30.dp),
        ) {
            Text(
                if (resuming) "Continue watching" else "Featured tonight",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = StreamTubeTheme.extra.brass,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                video.title,
                fontSize = 36.sp,
                lineHeight = 42.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    meta,
                    fontSize = 16.sp,
                    color = Color.White.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier
                    .height(46.dp)
                    .clip(RoundedCornerShape(23.dp))
                    .background(StreamTubeTheme.extra.brand)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = StreamTubeTheme.extra.onBrand,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (resuming) "Resume" else "Play now",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = StreamTubeTheme.extra.onBrand,
                )
            }
        }
        if (resuming) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.White.copy(alpha = 0.25f))) {
                Box(Modifier.fillMaxWidth(progress!!.coerceIn(0f, 1f)).height(4.dp).background(StreamTubeTheme.extra.brand))
            }
        }
    }
}

@Composable
private fun TvHomeLoading() {
    Column(
        Modifier.fillMaxSize().padding(bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(30.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(6) {
                Box(Modifier.width(128.dp).height(38.dp).shimmer(RoundedCornerShape(19.dp)))
            }
        }
        Box(Modifier.fillMaxWidth().height(320.dp).shimmer(RoundedCornerShape(24.dp)))
        TvShelfSkeleton()
        TvShelfSkeleton()
    }
}
