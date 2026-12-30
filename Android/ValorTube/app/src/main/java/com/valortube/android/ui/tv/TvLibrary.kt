package com.valortube.android.ui.tv

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.valortube.android.AppContainer
import com.valortube.android.data.Rating
import com.valortube.android.data.account.AccountInfo
import com.valortube.android.data.account.DeviceCode
import com.valortube.android.data.account.PollResult
import com.valortube.android.data.db.AppDatabase
import com.valortube.android.data.model.VideoItem
import com.valortube.android.ui.describe
import com.valortube.android.ui.screens.account.WebSignInScreen
import com.valortube.android.ui.screens.watch.VideoSurface
import com.valortube.android.ui.theme.StreamTubeTheme
import com.valortube.android.util.Format
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key

/** Subscriptions page: channel circles on top, latest uploads below. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun TvSubscriptionsPage(
    container: AppContainer,
    preview: TvPreviewHolder,
    onPlay: (VideoItem, List<VideoItem>) -> Unit,
    onOpenChannel: (String, String?) -> Unit,
) {
    val subs by container.library.subscriptions.collectAsState(initial = emptyList())
    val feed by container.feed.feed.collectAsState(initial = emptyList())
    LaunchedEffect(Unit) { runCatching { container.feed.refresh() } }
    val videos = feed.filter { !it.isShort }
    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(26.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 48.dp),
    ) {
        item(key = "title") {
            Text("Subscriptions", fontSize = 32.sp, fontWeight = FontWeight.Bold)
        }
        if (subs.isNotEmpty()) {
            item(key = "channels") {
                val (rowFocus, firstItem) = remember { FocusRequester.createRefs() }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.focusRequester(rowFocus),
                ) {
                    items(subs, key = { it.channelUrl }) { sub ->
                        TvChannelCircle(
                            name = sub.name, avatar = sub.avatar,
                            modifier = if (subs.first() == sub) Modifier.focusRequester(firstItem) else Modifier,
                            onClick = { onOpenChannel(sub.channelUrl, sub.name) },
                        )
                    }
                }
            }
        }
        if (videos.isNotEmpty()) {
            item(key = "latest") {
                TvShelf(
                    title = "Latest",
                    videos = videos.take(24),
                    shelfKey = "subs",
                    onClick = { v -> onPlay(v, videos) },
                ) { video, modifier, memoryKey, click ->
                    TvCard(video = video, container = container, preview = preview, memoryKey = memoryKey, modifier = modifier, onClick = click)
                }
            }
        } else {
            item(key = "empty") {
                Text(
                    "No subscription videos yet. Subscribe to channels and they will appear here.",
                    fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** You/library page: account header, History, Watch later, Liked, Playlists, Downloads, channels. */
@Composable
fun TvYouPage(
    container: AppContainer,
    preview: TvPreviewHolder,
    onPlay: (VideoItem, List<VideoItem>) -> Unit,
    onPlayOffline: (VideoItem, Uri) -> Unit,
    onOpenChannel: (String, String?) -> Unit,
    onOpenLocalPlaylist: (Long) -> Unit,
    onOpenAccount: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val account by container.account.account.collectAsState(initial = null)
    val history by produceState<List<VideoItem>>(emptyList()) {
        value = runCatching { container.library.recentHistory(36) }.getOrDefault(emptyList()).map { it.toVideo() }
    }
    val progress by container.library.progress.collectAsState(initial = emptyMap())
    val watchLater by produceState<List<VideoItem>>(emptyList()) {
        value = runCatching { container.library.playlistVideos(AppDatabase.WATCH_LATER).first() }.getOrDefault(emptyList()).map { it.toVideo() }
    }
    val liked by produceState<List<VideoItem>>(emptyList()) {
        value = runCatching { container.library.playlistVideos(AppDatabase.LIKED).first() }.getOrDefault(emptyList()).map { it.toVideo() }
    }
    val playlists by container.library.playlists.collectAsState(initial = emptyList())
    val downloads by container.downloads.downloads.collectAsState(initial = emptyList())
    val doneDownloads = downloads.filter { it.status == com.valortube.android.data.db.DownloadEntity.DONE }
    val subs by container.library.subscriptions.collectAsState(initial = emptyList())

    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(28.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 48.dp),
    ) {
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = account?.avatar, contentDescription = null,
                    modifier = Modifier.size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Spacer(Modifier.width(22.dp))
                Column(Modifier.weight(1f)) {
                    Text(account?.name ?: "Signed out", fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(
                        account?.handle ?: "Sign in to sync subscriptions, likes and history across devices.",
                        fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                }
                TvPill(if (account != null) "Account" else "Sign in") { onOpenAccount() }
                Spacer(Modifier.width(12.dp))
                TvPill("Settings") { onOpenSettings() }
            }
        }
        if (history.isNotEmpty()) {
            item(key = "history") {
                TvShelf(
                    title = "History",
                    videos = history,
                    shelfKey = "you",
                    onClick = { v -> onPlay(v, history) },
                ) { video, modifier, memoryKey, click ->
                    TvCard(
                        video = video, container = container, preview = preview,
                        progress = progress[video.id], memoryKey = memoryKey, modifier = modifier, onClick = click,
                    )
                }
            }
        }
        if (watchLater.isNotEmpty()) {
            item(key = "watchlater") {
                TvShelf(
                    title = "Watch later",
                    videos = watchLater,
                    shelfKey = "you:watchlater",
                    onClick = { v -> onPlay(v, watchLater) },
                ) { video, modifier, memoryKey, click ->
                    TvCard(video = video, container = container, preview = preview, memoryKey = memoryKey, modifier = modifier, onClick = click)
                }
            }
        }
        if (liked.isNotEmpty()) {
            item(key = "liked") {
                TvShelf(
                    title = "Liked videos",
                    videos = liked,
                    shelfKey = "you:liked",
                    onClick = { v -> onPlay(v, liked) },
                ) { video, modifier, memoryKey, click ->
                    TvCard(video = video, container = container, preview = preview, memoryKey = memoryKey, modifier = modifier, onClick = click)
                }
            }
        }
        val userPlaylists = playlists.filter { it.system == 0 }
        if (userPlaylists.isNotEmpty()) {
            item(key = "playlists") {
                Column {
                    Text("Playlists", fontSize = 27.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        items(userPlaylists, key = { it.id }) { pl ->
                            var focused by remember { mutableStateOf(false) }
                            Column(
                                Modifier.width(320.dp)
                                    .onFocusChanged { focused = it.isFocused }
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (focused) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                                    .clickable { onOpenLocalPlaylist(pl.id) }
                                    .padding(6.dp),
                            ) {
                                Box(
                                    Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                ) {
                                    AsyncImage(
                                        model = pl.thumbnail, contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    )
                                }
                                Text(pl.name, fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                                Text("${pl.count} videos", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        if (doneDownloads.isNotEmpty()) {
            item(key = "downloads") {
                val vids = doneDownloads.map { VideoItem(id = it.videoId, title = it.title, channelName = it.channelName, thumbnail = it.thumbnail, durationSec = it.durationSec) }
                TvShelf(
                    title = "Downloads",
                    videos = vids,
                    shelfKey = "you:downloads",
                    onClick = { v ->
                        val entity = doneDownloads.first { it.videoId == v.id }
                        val uri = entity.contentUri?.let { Uri.parse(it) }
                            ?: entity.filePath?.let { Uri.fromFile(File(it)) }
                        if (uri != null) onPlayOffline(v, uri)
                    },
                ) { video, modifier, memoryKey, click ->
                    TvCard(video = video, memoryKey = memoryKey, modifier = modifier, onClick = click)
                }
            }
        }
        if (subs.isNotEmpty()) {
            item(key = "channels") {
                Column {
                    Text("Channels", fontSize = 27.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(subs, key = { it.channelUrl }) { sub ->
                            TvChannelCircle(sub.name, sub.avatar) { onOpenChannel(sub.channelUrl, sub.name) }
                        }
                    }
                }
            }
        }
        if (history.isEmpty() && watchLater.isEmpty() && liked.isEmpty()) {
            item(key = "empty") {
                Text("Videos you watch, save and like will gather here.", fontSize = 19.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Full-screen Shorts viewer: Up/Down paging, right action rail, comments panel. */
@Composable
fun TvShortsViewer(
    container: AppContainer,
    videos: List<VideoItem>,
    startIndex: Int,
    onClose: () -> Unit,
    onOpenChannel: (String, String?) -> Unit,
    onToast: (String) -> Unit,
) {
    if (videos.isEmpty()) return
    var index by remember { mutableStateOf(startIndex.coerceIn(videos.indices)) }
    val video = videos[index]
    val settings by container.settings.settings.collectAsState()
    val state by container.player.state.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var commentsOpen by remember { mutableStateOf(false) }
    var focusedZone by remember { mutableStateOf("video") }
    val rootFocus = remember { FocusRequester() }
    val railFocus = remember { FocusRequester() }
    val ratingFlow = remember(video.id) { container.engagement.rating(video.id) }
    val rating by ratingFlow.collectAsState(initial = Rating.None)
    val details = state.details?.takeIf { it.id == video.id }

    LaunchedEffect(index) {
        container.player.play(videos[index], videos)
    }
    LaunchedEffect(Unit) { runCatching { rootFocus.requestFocus() } }
    DisposableEffect(Unit) {
        onDispose { container.player.stop() }
    }
    BackHandler(enabled = commentsOpen) { commentsOpen = false }
    BackHandler(enabled = !commentsOpen && focusedZone != "video") {
        runCatching { rootFocus.requestFocus() }
    }
    BackHandler(enabled = !commentsOpen && focusedZone == "video") { onClose() }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(rootFocus)
            .onFocusChanged { if (it.isFocused) focusedZone = "video" }
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || commentsOpen || focusedZone != "video") return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionDown -> { index = (index + 1) % videos.size; true }
                    Key.DirectionUp -> { index = (index - 1 + videos.size) % videos.size; true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { container.player.togglePlay(); true }
                    Key.DirectionLeft -> { container.player.seekBy(-10_000); true }
                    Key.DirectionRight -> { runCatching { railFocus.requestFocus() }; true }
                    else -> false
                }
            },
    ) {
        Row(Modifier.fillMaxSize().background(Color.Black)) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                VideoSurface(
                    player = container.player.player,
                    modifier = Modifier.fillMaxSize(),
                    // Shorts are portrait: fit the whole vertical frame inside the TV
                    // viewport (letterboxed) instead of zoom-cropping it to fill 16:9.
                    zoom = false,
                    captionScale = settings.captionScale * 1.2f,
                    captionBackground = settings.captionBackground,
                    captionAlign = settings.captionAlign,
                    useSurfaceView = true,
                )

                if (!commentsOpen) {
                    Column(
                        Modifier.align(Alignment.CenterEnd).padding(end = 44.dp)
                            .onFocusChanged { if (it.hasFocus) focusedZone = "rail" }
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                                    runCatching { rootFocus.requestFocus() }
                                    true
                                } else false
                            },
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        TvIconCircle(Icons.Filled.KeyboardArrowUp, "Previous Short", zone = "transport") {
                            index = (index - 1 + videos.size) % videos.size
                        }
                        TvActionPill(
                            label = "Like",
                            icon = Icons.Filled.ThumbUp,
                            active = rating == Rating.Liked,
                            onVideoOverlay = true,
                            modifier = Modifier.focusRequester(railFocus),
                        ) {
                            scope.launch {
                                val msg = container.engagement.rate(video, if (rating == Rating.Liked) Rating.None else Rating.Liked)
                                if (msg != null) onToast(msg)
                            }
                        }
                        TvPill("Comments", onVideoOverlay = true) { commentsOpen = true }
                        TvPill("Share", onVideoOverlay = true) {
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, video.url), "Share"))
                        }
                        TvIconCircle(Icons.Filled.KeyboardArrowDown, "Next Short", zone = "transport") {
                            index = (index + 1) % videos.size
                        }
                    }

                    Column(
                        Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 44.dp, end = 200.dp),
                    ) {
                        Text(details?.title?.takeIf { it.isNotBlank() } ?: video.title, fontSize = 23.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White)
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = details?.channelAvatar, contentDescription = null,
                                modifier = Modifier.size(46.dp).clip(CircleShape).background(Color.DarkGray),
                            )
                            Spacer(Modifier.width(14.dp))
                            Text(
                                details?.channelName?.takeIf { it.isNotBlank() } ?: video.channelName,
                                fontSize = 19.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1,
                            )
                            Spacer(Modifier.width(18.dp))
                            TvPill("Channel", onVideoOverlay = true) {
                                val url = details?.channelUrl?.takeIf { it.isNotBlank() } ?: video.channelUrl
                                if (url.isNotBlank()) onOpenChannel(url, details?.channelName ?: video.channelName)
                            }
                        }
                    }
                }

                TvShortsProgressBar(container, Modifier.align(Alignment.BottomStart))
            }

            AnimatedVisibility(
                visible = commentsOpen,
                enter = slideInHorizontally(tween(180, easing = FastOutSlowInEasing)) { it } +
                    expandHorizontally(tween(180, easing = FastOutSlowInEasing), expandFrom = Alignment.Start),
                exit = slideOutHorizontally(tween(150, easing = FastOutSlowInEasing)) { it } +
                    shrinkHorizontally(tween(150, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Start),
            ) {
                TvCommentsPanel(
                    container = container,
                    videoId = video.id,
                    onClose = { commentsOpen = false },
                    modifier = Modifier.width(380.dp).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun TvShortsProgressBar(container: AppContainer, modifier: Modifier = Modifier) {
    val progress by container.player.progress.collectAsState()
    val frac = if (progress.durationMs > 0) (progress.positionMs.toFloat() / progress.durationMs).coerceIn(0f, 1f) else 0f
    Box(modifier.fillMaxWidth().height(5.dp).background(Color.White.copy(alpha = 0.25f))) {
        Box(Modifier.fillMaxWidth(frac).height(5.dp).background(StreamTubeTheme.extra.brand))
    }
}

/**
 * TV sign-in: device-code flow (type the code on your phone) with a WebView
 * fallback. Laid out for 10-foot viewing: one centered column that scrolls
 * instead of clipping, every control reachable with the D-pad, and the
 * device code shown with its expiry so the screen never sits silent.
 */
@Composable
fun TvAccountPage(container: AppContainer, onToast: (String) -> Unit) {
    val account by container.account.account.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf<DeviceCode?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var left by remember { mutableFloatStateOf(1f) }
    var webOpen by remember { mutableStateOf(false) }

    // D-pad landing: TvApp restores "account:primary" when this page opens.
    val primaryFocus = tvFocusKey("account:primary")
    val secondaryFocus = remember { FocusRequester() }
    val cancelFocus = remember { FocusRequester() }

    fun startCode() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            runCatching { container.account.startTvSignIn() }
                .onSuccess { left = 1f; code = it }
                .onFailure { error = describe(it) }
            busy = false
        }
    }

    // Polls at the interval Google asks for (slowing down when told to) and
    // counts the code down; gives up at expiry so the screen never hangs.
    LaunchedEffect(code) {
        val c = code ?: return@LaunchedEffect
        val started = SystemClock.elapsedRealtime()
        var intervalMs = c.intervalSec * 1000L
        var nextPollMs = intervalMs
        while (true) {
            val elapsed = SystemClock.elapsedRealtime() - started
            left = (1f - elapsed / (c.expiresInSec * 1000f)).coerceIn(0f, 1f)
            if (elapsed >= c.expiresInSec * 1000L) {
                error = "That code expired."
                break
            }
            if (elapsed >= nextPollMs) {
                try {
                    when (val r = container.account.pollTvSignIn(c)) {
                        is PollResult.Approved -> {
                            onToast("Signed in as ${r.account.name}")
                            error = null
                            code = null
                            break
                        }
                        PollResult.Pending -> nextPollMs += intervalMs
                        PollResult.SlowDown -> { intervalMs += 5_000L; nextPollMs += intervalMs }
                    }
                } catch (e: java.io.IOException) {
                    // A dropped connection is retried; Google's own refusals end the attempt.
                    val m = e.message.orEmpty()
                    if (m.startsWith("Sign-in") || m.startsWith("The code")) { error = m; break }
                    nextPollMs += intervalMs
                } catch (e: Exception) {
                    error = describe(e)
                    break
                }
            }
            delay(400)
        }
    }

    // Keep the D-pad on a live control as the page changes shape (entering,
    // showing a code, failing over to retry, finishing a sign-in, coming back
    // from Google's page).
    LaunchedEffect(code, account, error, webOpen) {
        delay(90)
        val target = if (code != null && error == null) cancelFocus else primaryFocus
        runCatching { target.requestFocus() }
    }

    if (webOpen) {
        // null means the user backed out of Google's page — don't claim a sign-in.
        WebSignInScreen { message ->
            webOpen = false
            message?.let(onToast)
        }
        return
    }

    // Fill the viewport so short content centers, but scroll rather than clip
    // when the TV reports a small window height (720p boxes, oversized fonts).
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Column(Modifier.widthIn(max = 860.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                val acc = account
                when {
                    acc != null -> TvSignedInPage(acc, primaryFocus) {
                        scope.launch {
                            container.account.signOutTv()
                            onToast("Signed out on this TV")
                        }
                    }
                    code == null -> TvSignedOutPage(
                        busy = busy,
                        error = error,
                        primaryFocus = primaryFocus,
                        secondaryFocus = secondaryFocus,
                        onStartCode = ::startCode,
                        onWebSignIn = { webOpen = true },
                    )
                    else -> TvDeviceCodePage(
                        code = code!!,
                        error = error,
                        left = left,
                        primaryFocus = primaryFocus,
                        secondaryFocus = secondaryFocus,
                        cancelFocus = cancelFocus,
                        onRetry = { code = null; startCode() },
                        onCancel = { code = null; error = null; left = 1f },
                    )
                }
            }
        }
    }
}

@Composable
private fun TvSignedOutPage(
    busy: Boolean,
    error: String?,
    primaryFocus: FocusRequester,
    secondaryFocus: FocusRequester,
    onStartCode: () -> Unit,
    onWebSignIn: () -> Unit,
) {
    Box(
        Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.Tv, contentDescription = null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
    }
    Spacer(Modifier.height(18.dp))
    Text("Sign in to YouTube", fontSize = 34.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    Spacer(Modifier.height(10.dp))
    Text(
        "Subscriptions, likes and your feed follow the account you sign in with.",
        fontSize = 18.sp, lineHeight = 26.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 620.dp),
    )
    Spacer(Modifier.height(26.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        TvAccountButton(
            label = "Show a sign-in code",
            emphasis = true,
            busy = busy,
            icon = Icons.Outlined.Tv,
            focusRequester = primaryFocus,
            modifier = Modifier.tvRowLeftRight(prev = null, next = secondaryFocus),
            onClick = onStartCode,
        )
        TvAccountButton(
            label = "Sign in with browser",
            icon = Icons.Outlined.Language,
            focusRequester = secondaryFocus,
            modifier = Modifier.tvRowLeftRight(prev = primaryFocus, next = null),
            onClick = onWebSignIn,
        )
    }
    error?.let {
        Spacer(Modifier.height(16.dp))
        Text(it, fontSize = 16.sp, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
    }
    Spacer(Modifier.height(26.dp))
    TvPrivacyNote("You type your password only on Google's own page. The sign-in is stored encrypted on this TV and revoked when you sign out.")
}

@Composable
private fun TvDeviceCodePage(
    code: DeviceCode,
    error: String?,
    left: Float,
    primaryFocus: FocusRequester,
    secondaryFocus: FocusRequester,
    cancelFocus: FocusRequester,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
) {
    val expired = error != null
    Text("Sign in with a code", fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    Spacer(Modifier.height(8.dp))
    Text(
        "On your phone or computer, open this address and enter the code shown:",
        fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(12.dp))
    Text("youtube.com/activate", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(18.dp))
    Column(
        Modifier.clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .padding(horizontal = 40.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            code.userCode, fontFamily = FontFamily.Monospace, fontSize = 44.sp, fontWeight = FontWeight.Bold,
            letterSpacing = 4.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(14.dp))
        LinearProgressIndicator(
            progress = { left },
            modifier = Modifier.width(300.dp).height(6.dp).clip(CircleShape),
            color = if (expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        if (expired) {
            Text(error!!, fontSize = 16.sp, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    "Waiting for approval · ${remainingText(code, left)} left",
                    fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    Spacer(Modifier.height(22.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        if (expired) {
            TvAccountButton(
                label = "Get a new code",
                emphasis = true,
                focusRequester = primaryFocus,
                modifier = Modifier.tvRowLeftRight(prev = null, next = secondaryFocus),
                onClick = onRetry,
            )
            TvAccountButton(
                label = "Cancel",
                focusRequester = secondaryFocus,
                modifier = Modifier.tvRowLeftRight(prev = primaryFocus, next = null),
                onClick = onCancel,
            )
        } else {
            TvAccountButton("Cancel", focusRequester = cancelFocus, onClick = onCancel)
        }
    }
    Spacer(Modifier.height(18.dp))
    Text("This TV never asks for your password.", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun TvSignedInPage(account: AccountInfo, focus: FocusRequester, onSignOut: () -> Unit) {
    AsyncImage(
        model = account.avatar, contentDescription = null,
        modifier = Modifier.size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
    )
    Spacer(Modifier.height(16.dp))
    Text(account.name, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    account.handle?.let {
        Spacer(Modifier.height(4.dp))
        Text(it, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
    Spacer(Modifier.height(12.dp))
    Text(
        "Signed in on this TV. Subscriptions, likes and history sync with your account.",
        fontSize = 17.sp, lineHeight = 24.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 600.dp),
    )
    Spacer(Modifier.height(24.dp))
    TvAccountButton(
        label = "Sign out",
        emphasis = true,
        icon = Icons.AutoMirrored.Outlined.Logout,
        focusRequester = focus,
        onClick = onSignOut,
    )
    Spacer(Modifier.height(20.dp))
    TvPrivacyNote("Signing out forgets the account on this TV and asks Google to revoke its access.")
}

/** 10-foot pill button: filled when focused, so the D-pad always shows where it is. */
@Composable
private fun TvAccountButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasis: Boolean = false,
    busy: Boolean = false,
    icon: ImageVector? = null,
    focusRequester: FocusRequester? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(28.dp)
    val bg = when {
        focused -> StreamTubeTheme.extra.brand
        emphasis -> StreamTubeTheme.extra.brand.copy(alpha = 0.88f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fg = when {
        focused || emphasis -> StreamTubeTheme.extra.onBrand
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier
            .height(56.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(bg)
            .border(2.dp, if (focused) Color.White.copy(alpha = 0.85f) else Color.Transparent, shape)
            .focusable()
            .tvActivateOnCenter(onClick)
            .clickable(onClick = onClick)
            .padding(horizontal = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = fg)
        } else if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = fg)
        }
        Text(label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1)
    }
}

@Composable
private fun TvPrivacyNote(text: String) {
    Row(
        Modifier.widthIn(max = 660.dp).clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(text, fontSize = 14.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun remainingText(code: DeviceCode, left: Float): String {
    val sec = (code.expiresInSec * left).toInt().coerceAtLeast(0)
    return "%d:%02d".format(sec / 60, sec % 60)
}
