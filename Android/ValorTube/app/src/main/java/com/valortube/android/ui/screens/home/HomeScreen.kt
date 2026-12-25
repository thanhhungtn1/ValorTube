package com.valortube.android.ui.screens.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.valortube.android.AppContainer
import com.valortube.android.data.ContentFilter
import com.valortube.android.data.Kiosk
import com.valortube.android.data.SearchFilter
import com.valortube.android.data.innertube.YouTubeWeb
import com.valortube.android.data.model.ContentItem
import com.valortube.android.data.model.PagedResult
import com.valortube.android.data.model.VideoItem
import com.valortube.android.ui.FormFactor
import com.valortube.android.ui.ListState
import com.valortube.android.ui.LocalActions
import com.valortube.android.ui.LocalContainer
import com.valortube.android.ui.LocalFormFactor
import com.valortube.android.ui.LocalSettings
import com.valortube.android.ui.Pager
import com.valortube.android.ui.components.ChipRow
import com.valortube.android.ui.components.ContentItemRow
import com.valortube.android.ui.components.ErrorState
import com.valortube.android.ui.components.HideOnScrollScaffold
import com.valortube.android.ui.components.MainTopBar
import com.valortube.android.ui.components.OnNearEnd
import com.valortube.android.ui.components.ShortCard
import com.valortube.android.ui.components.ShortsShelfHeader
import com.valortube.android.ui.components.StateMessage
import com.valortube.android.ui.components.VideoCard
import com.valortube.android.ui.components.VideoCardSkeleton
import com.valortube.android.ui.components.rememberBranding
import com.valortube.android.ui.theme.StreamTubeTheme
import com.valortube.android.util.Format
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import androidx.compose.ui.res.stringResource
import com.valortube.android.R
import com.valortube.android.ui.components.ThickDivider

/** One Home chip and where its videos come from. */
sealed class HomeTab(val label: String) {
    data object ForYou : HomeTab("All")
    data object Recent : HomeTab("Recently uploaded")
    data class Topic(val kiosk: Kiosk, val fallbackQuery: String) : HomeTab(kiosk.label)
    /** An Explore category channel (desktop parity: News/Sports/Fashion/Learning have no kiosk). */
    data class ExploreTopic(val exploreLabel: String, val channelId: String) : HomeTab(exploreLabel)
}

/** The Home Shorts shelf: the feed's Shorts first, then YouTube's Shorts sequence. */
data class ShortsShelfState(
    val videos: List<VideoItem> = emptyList(),
    val loadingMore: Boolean = false,
    val hasMore: Boolean = true,
)

class HomeViewModel(private val c: AppContainer) : ViewModel() {
    val tabs: List<HomeTab> = listOf(
        HomeTab.ForYou, HomeTab.Recent,
        HomeTab.Topic(Kiosk.Gaming, "gaming"),
        HomeTab.Topic(Kiosk.Music, "music"),
        HomeTab.Topic(Kiosk.Podcasts, "podcast"),
        HomeTab.Topic(Kiosk.Live, "live now"),
        HomeTab.Topic(Kiosk.Movies, "official trailer"),
        HomeTab.ExploreTopic("News", "UCYfdidRxbB8Qhf0Nx7ioOYw"),
        HomeTab.ExploreTopic("Sports", "UCEgdi0XIXXZ-qJOFPf4JSKw"),
        HomeTab.ExploreTopic("Fashion & Beauty", "UCrpQ4p1Ql_hG8rKXIKM1MOQ"),
        HomeTab.ExploreTopic("Learning", "UCtFRv9O2AHqOZjjynzrv-xg"),
    )

    private val pagers = HashMap<HomeTab, Pager<ContentItem>>()

    /** Kept here so each chip keeps its scroll position while other tabs are open. */
    val gridStates = HashMap<HomeTab, androidx.compose.foundation.lazy.grid.LazyGridState>()

    val filter = combine(c.settings.settings, c.library.blocked, c.library.history) { s, blocked, history ->
        ContentFilter(s, blocked.map { it.url }.toSet(), history.map { it.videoId }.toSet())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val progress = c.library.progress.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _shortsShelf = MutableStateFlow(ShortsShelfState())
    val shortsShelf: StateFlow<ShortsShelfState> = _shortsShelf.asStateFlow()
    private var shortsToken: String? = null
    private var shortsLoading = false
    private var shortsSeeded = false

    private val personal get() = c.personalFeed
    private var pendingWatchRefresh: String? = null

    /** Adds the feed's Shorts and, while the shelf is still short, tops it up from the Shorts sequence. */
    fun seedShorts(items: List<VideoItem>) {
        if (items.isNotEmpty()) _shortsShelf.update { cur -> cur.copy(videos = appendUniqueShorts(cur.videos, items)) }
        if (!shortsSeeded && _shortsShelf.value.videos.size < SHORTS_SHELF_MIN) {
            shortsSeeded = true
            loadMoreShorts()
        }
    }

    /** Loads the next page of YouTube's Shorts sequence for the shelf. */
    fun loadMoreShorts() {
        if (shortsLoading) return
        shortsLoading = true
        _shortsShelf.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            try {
                val seed = if (shortsToken == null) _shortsShelf.value.videos.lastOrNull()?.id else null
                val (items, next) = fetchShorts(shortsToken, seed)
                shortsToken = next
                _shortsShelf.update { cur ->
                    cur.copy(
                        videos = appendUniqueShorts(cur.videos, items),
                        hasMore = next != null || items.isNotEmpty(),
                    )
                }
            } finally {
                shortsLoading = false
                _shortsShelf.update { it.copy(loadingMore = false) }
            }
        }
    }

    private suspend fun fetchShorts(token: String?, seed: String?): Pair<List<VideoItem>, String?> {
        // Signed in (web session or TV sign-in), the feed is the account's own; if that's refused, the public one.
        val signed = c.account.shortsReader()?.let { (client, auth) ->
            runCatching { YouTubeWeb.shortsFeed(token, seed, auth, client) }.getOrNull()
        }
        return signed
            ?: runCatching { YouTubeWeb.shortsFeed(token, seed, null) }.getOrNull()
            ?: (emptyList<VideoItem>() to null)
    }

    init {
        // Keep "fresh uploads" and the personal Home feed current without blocking first paint.
        viewModelScope.launch { runCatching { c.feed.refreshIfStale() } }
    }

    fun pager(tab: HomeTab): Pager<ContentItem> = pagers.getOrPut(tab) {
        when (tab) {
            HomeTab.ForYou -> {
                lateinit var pager: Pager<ContentItem>
                pager = Pager(
                    viewModelScope,
                    first = {
                        val source = feedSource()
                        forYou { pager.preview(it) }.also { if (it.isNotEmpty()) c.homeCache.save(it, source) }
                            .let { PagedResult(it, morePage()) }
                    },
                    more = { personal.next().let { PagedResult(it, morePage()) } },
                    dedupeKey = { it.key },
                    cached = { c.homeCache.load(feedSource()) },
                )
                pager
            }
            HomeTab.Recent -> Pager(viewModelScope, first = { PagedResult(recent(), null) }, more = { PagedResult(emptyList(), null) }, dedupeKey = { it.key })
            is HomeTab.Topic -> {
                var usingSearch = false
                Pager(
                    viewModelScope,
                    first = {
                        val r = runCatching { c.youtube.kiosk(tab.kiosk) }.getOrNull()
                        if (r != null && r.items.isNotEmpty()) r else {
                            usingSearch = true
                            c.youtube.search(tab.fallbackQuery, SearchFilter.Videos)
                        }
                    },
                    more = { page ->
                        if (usingSearch) c.youtube.searchMore(tab.fallbackQuery, SearchFilter.Videos, page)
                        else c.youtube.kioskMore(tab.kiosk, page)
                    },
                    dedupeKey = { it.key },
                )
            }
            is HomeTab.ExploreTopic -> Pager(
                viewModelScope,
                first = {
                    val items = c.youtube.exploreShelves(tab.channelId).flatMap { it.items }
                    PagedResult(items, null)
                },
                more = { PagedResult(emptyList(), null) },
                dedupeKey = { it.key },
            )
        }
    }

    private fun feedSource(): String {
        val s = c.settings.current
        if (s.homeFeed == "subscriptions") return "subs"
        return when {
            c.account.webAuth() != null -> "web"
            c.account.signedIn -> "account"
            else -> "local"
        }
    }

    /**
     * Rebuilds "All" when something new was watched since it was built (like YouTube's Home after
     * watching), unless the user is reading further down the feed.
     */
    fun refreshIfWatchedSince() {
        val pager = pagers[HomeTab.ForYou] ?: return
        val st = pager.state.value
        if (!st.loaded || st.loading || st.refreshing) return
        val g = gridStates[HomeTab.ForYou]
        if (g != null && g.firstVisibleItemIndex > 1) return
        if (c.settings.current.homeFeed == "subscriptions") return
        viewModelScope.launch {
            val latest = c.db.history().recent(1).firstOrNull()?.videoId
            if (latest != null && latest != personal.builtFrom) {
                pendingWatchRefresh = latest
                pager.load(refresh = true)
            }
        }
    }

    private fun morePage(): org.schabi.newpipe.extractor.Page? =
        if (personal.hasMore) org.schabi.newpipe.extractor.Page("streamtube:home") else null

    private suspend fun forYou(onPartial: ((List<ContentItem>) -> Unit)? = null): List<ContentItem> {
        val s = c.settings.current
        if (s.homeFeed == "subscriptions") {
            val feed = c.db.feed().latest(200)
            if (feed.isNotEmpty()) {
                val avatars = c.db.subscriptions().list().associate { it.channelUrl to it.avatar }
                val items = feed.map { it.toVideo(avatars[it.channelUrl]) }
                onPartial?.let { runCatching { it(items) } }
                return items
            }
        }
        // What the user watched and searched for leads, mixed with the account's recommendations.
        val watchRefresh = pendingWatchRefresh
        pendingWatchRefresh = null
        val mine = if (watchRefresh != null) {
            personal.refreshAfterWatch(watchRefresh, onPartial)
        } else {
            personal.first(onPartial)
        }
        if (mine.size >= 8) return mine
        // New install or little history: YouTube's popular feeds, interleaved.
        val mix = if (mine.isEmpty()) popularMix() else runCatching { popularMix() }.getOrDefault(emptyList())
        val popular = mix.filter { p -> mine.none { it.key == p.key } }.shuffled()
        personal.addShown(popular)
        return mine + popular
    }

    private suspend fun popularMix(): List<ContentItem> = coroutineScope {
        val lists = listOf(Kiosk.Gaming, Kiosk.Podcasts, Kiosk.Music, Kiosk.Live).map { k ->
            async { runCatching { c.youtube.kiosk(k).items }.getOrDefault(emptyList()) }
        }.awaitAll().map { it.toMutableList() }
        if (lists.all { it.isEmpty() }) {
            return@coroutineScope c.youtube.search("popular videos", SearchFilter.Videos).items
        }
        val out = mutableListOf<ContentItem>()
        while (lists.any { it.isNotEmpty() }) lists.forEach { l -> if (l.isNotEmpty()) out += l.removeAt(0) }
        out
    }

    private suspend fun recent(): List<ContentItem> {
        val cutoff = System.currentTimeMillis() - 14L * 86_400_000
        val avatars = c.db.subscriptions().list().associate { it.channelUrl to it.avatar }
        val fromFeed = c.db.feed().latest(300).filter { it.uploadedAt >= cutoff }.map { it.toVideo(avatars[it.channelUrl]) }
        val fromHome = pager(HomeTab.ForYou).state.value.items.filterIsInstance<VideoItem>().filter { (it.uploadedAt ?: 0) >= cutoff }
        return (fromFeed + fromHome).distinctBy { it.id }.sortedByDescending { it.uploadedAt ?: 0 }
    }
}

@Composable
fun HomeScreen() {
    val c = LocalContainer.current
    val vm: HomeViewModel = viewModel { HomeViewModel(c) }
    val settings = LocalSettings.current
    val tabs = if (settings.hideExplore) vm.tabs.take(2) else vm.tabs
    var selected by rememberSaveable { mutableIntStateOf(0) }
    if (selected > tabs.lastIndex) selected = 0
    val tab = tabs[selected]
    val gridStates = vm.gridStates
    val shortsShelf by vm.shortsShelf.collectAsState()
    // Back on Home (or back from the player) after watching something: follow it.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(lifecycle) {
        lifecycle.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { vm.refreshIfWatchedSince() }
    }
    val playing by c.player.state.collectAsState()
    LaunchedEffect(playing.current?.id) { if (playing.current == null) vm.refreshIfWatchedSince() }
    com.valortube.android.ui.OnTabReselect(com.valortube.android.ui.HomeRoute) {
        val g = gridStates[tab]
        if (g == null || (g.firstVisibleItemIndex == 0 && g.firstVisibleItemScrollOffset == 0)) vm.pager(tab).load(refresh = true)
        else if (g.firstVisibleItemIndex > 12) g.scrollToItem(0) else g.animateScrollToItem(0)
    }

    HideOnScrollScaffold(header = {
        Column {
            MainTopBar()
            ChipRow(tabs.map { it.label }, selected, { selected = it }, Modifier.padding(bottom = 8.dp))
        }
    }) { padding ->
        AnimatedContent(
            targetState = tab,
            transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(100)) },
            label = "homeTab",
        ) { t ->
            val pager = vm.pager(t)
            LaunchedEffect(t) { pager.load() }
            val state by pager.state.collectAsState()
            val filter by vm.filter.collectAsState()
            val progress by vm.progress.collectAsState()
            FeedGrid(
                gridState = gridStates.getOrPut(t) { androidx.compose.foundation.lazy.grid.LazyGridState() },
                state = state,
                filter = filter,
                progress = progress,
                padding = padding,
                onRefresh = { pager.load(refresh = true) },
                onMore = { pager.loadMore() },
                onRetryMore = { pager.retryMore() },
                emptyTitle = if (t == HomeTab.Recent) "No recent uploads" else "Nothing here yet",
                emptyMessage = if (t == HomeTab.Recent) "Subscribe to channels and their new videos from the last two weeks show up here." else "Pull down to refresh.",
                shelfShorts = t == HomeTab.ForYou,
                shortsShelf = shortsShelf,
                onSeedShorts = { vm.seedShorts(it) },
                onLoadMoreShorts = { vm.loadMoreShorts() },
            )
        }
    }
}

/** The shared video grid of Home and its chips: pull to refresh, endless scroll, Shorts shelf. */
@Composable
fun FeedGrid(
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    state: ListState<ContentItem>,
    filter: ContentFilter?,
    progress: Map<String, Float>,
    padding: PaddingValues,
    onRefresh: () -> Unit,
    onMore: () -> Unit,
    onRetryMore: () -> Unit,
    emptyTitle: String,
    emptyMessage: String,
    shelfShorts: Boolean,
    shortsShelf: ShortsShelfState = ShortsShelfState(),
    onSeedShorts: (List<VideoItem>) -> Unit = {},
    onLoadMoreShorts: () -> Unit = {},
) {
    val settings = LocalSettings.current
    gridState.OnNearEnd { onMore() }
    // A refresh brings a new first page: start again from its top.
    val firstKey = state.items.firstOrNull()?.key?.toString()
    var seenFirst by rememberSaveable { androidx.compose.runtime.mutableStateOf(firstKey) }
    LaunchedEffect(firstKey) {
        if (firstKey != null && seenFirst != null && firstKey != seenFirst) gridState.scrollToItem(0)
        seenFirst = firstKey
    }
    val visible = remember(state.items, filter) { filter?.apply(state.items, allowShorts = true) ?: state.items }
    val feedShorts = remember(visible, settings.hideShorts) {
        if (settings.hideShorts) emptyList() else visible.filterIsInstance<VideoItem>().filter { it.isShort }
    }
    // "All" shows a real Shorts shelf (the Shorts sequence), topped up from the feed's Shorts.
    val shelfShortsList = remember(shortsShelf.videos, filter, settings.hideShorts, shelfShorts) {
        if (!shelfShorts || settings.hideShorts) emptyList()
        else filter?.apply(shortsShelf.videos, allowShorts = true) ?: shortsShelf.videos
    }
    LaunchedEffect(shelfShorts, state.loaded, feedShorts, settings.hideShorts) {
        if (shelfShorts && state.loaded && !settings.hideShorts) onSeedShorts(feedShorts)
    }
    val shorts = if (shelfShorts) shelfShortsList else feedShorts
    val regular = remember(visible) { visible.filter { !(it is VideoItem && it.isShort) } }
    val columns = if (settings.gridColumns > 0) GridCells.Fixed(settings.gridColumns) else GridCells.Adaptive(300.dp)

    com.valortube.android.ui.components.RefreshBox(state.refreshing, onRefresh, padding.calculateTopPadding(), Modifier.fillMaxSize()) {
        when {
            state.loading && state.items.isEmpty() -> LazyVerticalGrid(columns, contentPadding = padding, userScrollEnabled = false) {
                items(6, span = { GridItemSpan(1) }) { VideoCardSkeleton() }
            }
            state.error != null && state.items.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                ErrorState(state.error, onRetry = onRefresh)
            }
            state.loaded && regular.isEmpty() && shorts.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                StateMessage(Icons.Outlined.Explore, emptyTitle, emptyMessage)
            }
            else -> LazyVerticalGrid(
                columns = columns,
                state = gridState,
                contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                val hero = if (shelfShorts) regular.firstOrNull { it is VideoItem } as? VideoItem else null
                val rest = if (hero != null) regular.filterNot { it.key == hero.key } else regular
                if (hero != null) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "home-hero-${hero.id}") {
                        HomeHero(
                            hero,
                            queue = regular.filterIsInstance<VideoItem>(),
                            progress = progress[hero.id] ?: 0f,
                        )
                    }
                }
                val head = if (shelfShorts && shorts.isNotEmpty()) rest.take(2) else rest
                videoItems(head, progress)
                if (shorts.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "shorts-shelf") {
                        ShortsShelf(
                            shorts,
                            onLoadMore = if (shelfShorts && shortsShelf.hasMore) onLoadMoreShorts else null,
                            loadingMore = shelfShorts && shortsShelf.loadingMore,
                        )
                    }
                }
                if (shelfShorts && shorts.isNotEmpty()) videoItems(rest.drop(2), progress)
                if (state.loadingMore) item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.width(28.dp)) }
                }
                if (state.moreError != null) item(span = { GridItemSpan(maxLineSpan) }) { ErrorState(state.moreError, onRetry = onRetryMore) }
            }
        }
    }
}

private fun LazyGridScope.videoItems(items: List<ContentItem>, progress: Map<String, Float>) {
    items(items.size, key = { items[it].key }, contentType = { items[it]::class }) { i ->
        when (val item = items[i]) {
            is VideoItem -> VideoCard(item, Modifier.animateItem(), progress = progress[item.id] ?: 0f)
            else -> ContentItemRow(item, progress)
        }
    }
}

/** One panoramic pick at the top of Home: resume in-progress art, or tonight's featured video. */
@Composable
private fun HomeHero(video: VideoItem, queue: List<VideoItem>, progress: Float) {
    val actions = LocalActions.current
    val settings = LocalSettings.current
    val wide = LocalFormFactor.current == FormFactor.CarBox
    val branding = rememberBranding(video)
    val resume = progress in 0.02f..0.95f
    val meta = listOfNotNull(
        video.channelName.ifBlank { null },
        if (settings.hideViewCounts) null else if (video.isLive) Format.watching(LocalResources.current, video.viewCount) else Format.views(LocalResources.current, video.viewCount),
    ).joinToString("  ·  ")
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
            .aspectRatio(if (wide) 2.4f else 16f / 10f).clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable { actions.playVideo(video, queue) },
    ) {
        AsyncImage(
            model = branding.thumbnail ?: video.thumbnail,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0.0f to Color.Black.copy(alpha = 0.10f),
                    0.42f to Color.Black.copy(alpha = 0.30f),
                    1.0f to Color.Black.copy(alpha = 0.92f),
                ),
            ),
        )
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(18.dp)) {
            Text(
                if (resume) "Pick up where you left off" else "Featured tonight",
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
                color = StreamTubeTheme.extra.brass,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                branding.title ?: video.title,
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold),
                color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(meta, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = Color.White.copy(alpha = 0.82f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.height(42.dp).clip(RoundedCornerShape(21.dp)).background(StreamTubeTheme.extra.brand).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp), tint = StreamTubeTheme.extra.onBrand)
                Spacer(Modifier.width(4.dp))
                Text(if (resume) "Resume" else "Play now", style = MaterialTheme.typography.labelLarge, color = StreamTubeTheme.extra.onBrand, fontWeight = FontWeight.Bold)
            }
        }
        if (resume) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.White.copy(alpha = 0.25f))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).background(StreamTubeTheme.extra.brand))
            }
        }
    }
}

private const val SHORTS_SHELF_MIN = 10

private fun appendUniqueShorts(existing: List<VideoItem>, incoming: List<VideoItem>): List<VideoItem> {
    if (incoming.isEmpty()) return existing
    val seen = existing.mapTo(HashSet(existing.size + incoming.size)) { it.id }
    val added = incoming.filter { seen.add(it.id) }
    return if (added.isEmpty()) existing else existing + added
}

@Composable
fun ShortsShelf(
    shorts: List<VideoItem>,
    onLoadMore: (() -> Unit)? = null,
    loadingMore: Boolean = false,
) {
    val rowState = rememberLazyListState()
    if (onLoadMore != null) rowState.OnNearEnd(buffer = 4) { onLoadMore() }
    Column(Modifier.padding(top = 4.dp, bottom = 20.dp)) {
        ShortsShelfHeader()
        LazyRow(
            state = rowState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(shorts, key = { it.id }) { ShortCard(it, shorts, Modifier.width(148.dp)) }
            if (loadingMore) item(key = "shorts-loading") {
                Box(Modifier.width(40.dp).fillParentMaxHeight(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp))
                }
            }
        }
    }
}

