package com.valortube.android.ui.tv

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.valortube.android.AppContainer
import com.valortube.android.data.Rating
import com.valortube.android.data.innertube.YouTubeWeb
import com.valortube.android.data.model.Comment
import com.valortube.android.data.model.VideoItem
import com.valortube.android.data.prefs.K
import com.valortube.android.player.QualityOption
import com.valortube.android.player.orderedTranslateLangs
import com.valortube.android.player.translateLangName
import com.valortube.android.ui.screens.watch.LiveChatPanel
import com.valortube.android.ui.screens.watch.VideoSurface
import com.valortube.android.ui.screens.watch.WatchViewModel
import com.valortube.android.ui.theme.StreamTubeTheme
import com.valortube.android.util.Format
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.Page
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.unit.dp

private enum class TvMenu { Settings, Quality, Speed, Captions, CaptionTranslate, Audio, Sleep, AbRepeat }

/** Set by controls when they gain focus, so the root key handler knows
 *  Center/Left/Right belong to a button rather than the video/seekbar. */
private val LocalTvPlayerZone = androidx.compose.runtime.compositionLocalOf<(String) -> Unit> { {} }

private data class TvPlayerActionItem(
    val key: String,
    val label: String,
    val icon: ImageVector? = null,
    val active: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Full-screen TV player with compact YouTube-TV controls:
 * - Top bar: back, video title + channel subtitle with small avatar, autoplay, captions, settings.
 * - Bottom bar: slim seekbar, compact transport line with inline Quality icon, compact actions row.
 * - Pressing Down from the actions row reveals Related videos (and chapters) below.
 * - Opening Comments pushes the video into a smaller 16:9 pane on the left while
 *   the comments drawer slides in from the right without covering the video feed.
 */
@Composable
fun TvPlayer(
    container: AppContainer,
    video: VideoItem,
    onClose: () -> Unit,
    onOpenChannel: (String, String?) -> Unit,
    onPlay: (VideoItem, List<VideoItem>) -> Unit,
    onToast: (String) -> Unit,
) {
    val settings by container.settings.settings.collectAsState()
    val state by container.player.state.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var controlsVisible by remember { mutableStateOf(true) }
    var focusedZone by remember { mutableStateOf("video") }
    var interactionTick by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf<TvMenu?>(null) }
    var menuBackToSettings by remember { mutableStateOf(false) }
    var commentsOpen by remember { mutableStateOf(false) }
    var liveChatOpen by remember { mutableStateOf(false) }
    var relatedExpanded by remember(video.id) { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(false) }
    var stats by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableStateOf<Long?>(null) }

    val seekbarFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val firstActionFocus = remember { FocusRequester() }
    val relatedFirstFocus = remember { FocusRequester() }
    val rootFocus = remember { FocusRequester() }

    var playFocused by remember { mutableStateOf(false) }
    var seekbarFocused by remember { mutableStateOf(false) }
    var actionsFocused by remember { mutableStateOf(false) }
    var relatedFocused by remember { mutableStateOf(false) }
    var rootFocused by remember { mutableStateOf(false) }

    val vm: WatchViewModel = viewModel { WatchViewModel(container) }
    val panelOpen = menu != null || commentsOpen || liveChatOpen

    var focusNonce by remember { mutableIntStateOf(0) }
    var focusRequest by remember { mutableStateOf<Pair<String, Int>?>(null) }
    fun requestZone(zone: String) {
        focusNonce++
        focusRequest = zone to focusNonce
    }
    LaunchedEffect(focusRequest) {
        val target = focusRequest?.first ?: return@LaunchedEffect
        delay(50)
        repeat(12) {
            val landed = when (target) {
                "seekbar" -> seekbarFocused
                "transport" -> playFocused
                "actions" -> actionsFocused
                "related" -> relatedFocused
                "video" -> rootFocused
                else -> false
            }
            if (landed) {
                focusRequest = null
                return@LaunchedEffect
            }
            runCatching {
                when (target) {
                    "seekbar" -> seekbarFocus.requestFocus()
                    "transport" -> playFocus.requestFocus()
                    "actions" -> firstActionFocus.requestFocus()
                    "related" -> relatedFirstFocus.requestFocus()
                    "video" -> rootFocus.requestFocus()
                }
            }
            delay(80)
        }
        focusRequest = null
    }

    val rating by container.engagement.rating(video.id).collectAsState(initial = Rating.None)
    val details = state.details
    val channelUrl = details?.channelUrl?.takeIf { it.isNotBlank() } ?: video.channelUrl
    val channelName = details?.channelName?.takeIf { it.isNotBlank() } ?: video.channelName
    val channelAvatar = details?.channelAvatar ?: video.channelAvatar
    val subscribed by container.library.isSubscribed(channelUrl).collectAsState(initial = false)

    // Related videos: seeded from details + queue + fallback YouTubeWeb.related, with horizontal pagination.
    var extraRelated by remember(video.id) { mutableStateOf<List<VideoItem>>(emptyList()) }
    var loadingMoreRelated by remember(video.id) { mutableStateOf(false) }
    val triedRelatedSeeds = remember(video.id) { HashSet<String>() }

    val baseRelated = remember(details?.related, state.queue, video.id) {
        val fromDetails = details?.related?.filterIsInstance<VideoItem>()?.filter { !it.isShort && it.id != video.id }.orEmpty()
        val fromQueue = state.queue.filter { !it.isShort && it.id != video.id }
        appendUniqueVideos(fromDetails, fromQueue)
    }
    val relatedVideos = remember(baseRelated, extraRelated) {
        appendUniqueVideos(baseRelated, extraRelated)
    }
    LaunchedEffect(video.id, baseRelated.isEmpty()) {
        if (baseRelated.isEmpty() && extraRelated.isEmpty()) {
            triedRelatedSeeds.add(video.id)
            val fetched = runCatching {
                YouTubeWeb.related(video.id).filterIsInstance<VideoItem>().filter { !it.isShort && it.id != video.id }
            }.getOrDefault(emptyList())
            if (fetched.isNotEmpty()) extraRelated = fetched
        }
    }
    fun loadMoreRelated() {
        if (loadingMoreRelated) return
        val nextSeed = (listOf(video.id) + relatedVideos.map { it.id }).firstOrNull { triedRelatedSeeds.add(it) } ?: return
        loadingMoreRelated = true
        scope.launch {
            try {
                val incoming = runCatching {
                    YouTubeWeb.related(nextSeed).filterIsInstance<VideoItem>().filter { !it.isShort && it.id != video.id }
                }.getOrDefault(emptyList())
                if (incoming.isNotEmpty()) {
                    extraRelated = appendUniqueVideos(extraRelated, incoming)
                }
            } finally {
                loadingMoreRelated = false
            }
        }
    }

    LaunchedEffect(state.isPlaying, controlsVisible, interactionTick, panelOpen, scrubMs, relatedExpanded) {
        if (controlsVisible && state.isPlaying && !panelOpen && scrubMs == null && !relatedExpanded) {
            delay(4_000)
            controlsVisible = false
            requestZone("video")
        }
    }
    LaunchedEffect(scrubMs) {
        if (scrubMs != null) {
            delay(1_400)
            scrubMs = null
        }
    }
    LaunchedEffect(Unit) {
        delay(250)
        requestZone("transport")
    }
    var wasPanelOpen by remember { mutableStateOf(false) }
    LaunchedEffect(panelOpen) {
        if (panelOpen) {
            focusedZone = "panel"
        } else if (wasPanelOpen && controlsVisible) {
            interactionTick++
            requestZone("transport")
        }
        wasPanelOpen = panelOpen
    }

    BackHandler(enabled = menu != null) {
        if (menu == TvMenu.CaptionTranslate) {
            menu = TvMenu.Captions
        } else if (menu != TvMenu.Settings && menuBackToSettings) {
            menuBackToSettings = false
            menu = TvMenu.Settings
        } else {
            menuBackToSettings = false
            menu = null
        }
    }
    BackHandler(enabled = commentsOpen) { commentsOpen = false }
    BackHandler(enabled = liveChatOpen) { liveChatOpen = false }
    BackHandler(enabled = !panelOpen && relatedExpanded) {
        relatedExpanded = false
        requestZone("actions")
    }
    BackHandler(enabled = !panelOpen && !relatedExpanded && !controlsVisible) { onClose() }
    BackHandler(enabled = !panelOpen && !relatedExpanded && controlsVisible) {
        controlsVisible = false
        requestZone("video")
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                interactionTick++
                if (event.key == Key.MediaPlayPause) {
                    container.player.togglePlay()
                    return@onPreviewKeyEvent true
                }
                if (panelOpen) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.MediaNext -> { container.player.next(); true }
                    Key.MediaPrevious -> { container.player.previous(); true }
                    Key.Menu -> { controlsVisible = true; menuBackToSettings = false; menu = TvMenu.Settings; true }
                    else -> if (!controlsVisible) {
                        when (event.key) {
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter,
                            Key.DirectionUp, Key.DirectionDown -> {
                                controlsVisible = true
                                requestZone("transport")
                                true
                            }
                            Key.DirectionLeft -> {
                                val pos = container.player.progress.value.positionMs
                                container.player.seekBy(-10_000)
                                scrubMs = (pos - 10_000).coerceAtLeast(0)
                                true
                            }
                            Key.DirectionRight -> {
                                val pos = container.player.progress.value.positionMs
                                container.player.seekBy(10_000)
                                scrubMs = pos + 10_000
                                true
                            }
                            else -> false
                        }
                    } else if (focusedZone == "video" || focusedZone == "panel") {
                        when (event.key) {
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter,
                            Key.DirectionUp, Key.DirectionDown,
                            Key.DirectionLeft, Key.DirectionRight -> {
                                requestZone("transport")
                                true
                            }
                            else -> false
                        }
                    } else false
                }
            }
            .focusRequester(rootFocus)
            .onFocusChanged {
                rootFocused = it.isFocused
                if (it.isFocused) {
                    focusedZone = "video"
                    if (focusRequest?.first == "video") focusRequest = null
                }
            }
            .focusable(),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalTvPlayerZone provides { zone: String -> focusedZone = zone; interactionTick++ }) {
            // Side-by-side split layout: when Comments open, the left pane shrinks to
            // accommodate the comments drawer sliding in from the right so comments never
            // cover the video feed. VideoSurface stays in the same composition slot so
            // the hardware SurfaceView is never destroyed/recreated.
            Row(Modifier.fillMaxSize().background(Color.Black)) {
                Column(
                    Modifier.weight(1f).fillMaxHeight().background(Color.Black),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .then(
                                if (commentsOpen) Modifier.padding(horizontal = 24.dp).aspectRatio(16f / 9f)
                                else Modifier.weight(1f),
                            )
                            .semantics { contentDescription = "VideoContainer" },
                    ) {
                        VideoSurface(
                            player = container.player.player,
                            modifier = Modifier.fillMaxSize(),
                            zoom = zoom && !commentsOpen,
                            captionScale = settings.captionScale * (if (commentsOpen) 0.9f else 1.2f),
                            captionBackground = settings.captionBackground,
                            captionAlign = settings.captionAlign,
                            useSurfaceView = true,
                        )

                        when {
                            state.loading && state.error == null -> {
                                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(Modifier.size(48.dp), color = Color.White)
                                    Spacer(Modifier.height(12.dp))
                                    Text("Loading…", fontSize = 18.sp, color = Color.White.copy(alpha = 0.8f))
                                }
                            }
                            state.error != null -> {
                                val retryFocus = remember { FocusRequester() }
                                LaunchedEffect(state.error) { runCatching { retryFocus.requestFocus() } }
                                Column(
                                    Modifier.align(Alignment.Center).padding(horizontal = 160.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(state.error!!, fontSize = 21.sp, lineHeight = 29.sp, color = Color.White, maxLines = 4, overflow = TextOverflow.Ellipsis)
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        "Signing in helps when YouTube flags this network: open You (left drawer) › Sign in, enter the code on your phone, and playback works as your account.",
                                        fontSize = 16.sp, lineHeight = 24.sp, color = Color.White.copy(alpha = 0.75f), maxLines = 3, overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(22.dp))
                                    TvPill("Retry", modifier = Modifier.focusRequester(retryFocus), onVideoOverlay = true) { container.player.retry() }
                                }
                            }
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = controlsVisible && state.error == null && !commentsOpen,
                            enter = fadeIn(tween(140)),
                            exit = fadeOut(tween(140)),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                Box(
                                    Modifier.align(Alignment.TopCenter).fillMaxWidth().height(108.dp)
                                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent))),
                                )
                                Box(
                                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                        .height(if (relatedExpanded) 430.dp else 205.dp)
                                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)))),
                                )
                                Column(Modifier.fillMaxSize()) {
                                    // Top bar: Back + Title + Channel subtitle with small avatar + Autoplay + Captions + Settings.
                                    val backFocus = remember { FocusRequester() }
                                    val autoplayFocus = remember { FocusRequester() }
                                    val captionsFocus = remember { FocusRequester() }
                                    val settingsFocus = remember { FocusRequester() }
                                    val liveVideo = state.current?.isLive == true || video.isLive
                                    Row(
                                        Modifier.fillMaxWidth().padding(start = 32.dp, end = 36.dp, top = 20.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        TvIconCircle(
                                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                                            label = "Back",
                                            zone = "transport",
                                            size = 42.dp,
                                            iconSize = 22.dp,
                                            modifier = Modifier
                                                .focusRequester(backFocus)
                                                .tvRowLeftRight(null, if (!liveVideo) autoplayFocus else captionsFocus),
                                        ) {
                                            focusedZone = "transport"
                                            onClose()
                                        }
                                        Spacer(Modifier.width(14.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                details?.title?.takeIf { it.isNotBlank() } ?: video.title,
                                                fontSize = 19.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                color = Color.White,
                                            )
                                            val subtitleMeta = listOfNotNull(
                                                channelName.ifBlank { null },
                                                details?.viewCount?.takeIf { it >= 0 }?.let { Format.views(LocalResources.current, it) },
                                                details?.uploadedText,
                                            ).joinToString(" • ")
                                            if (subtitleMeta.isNotBlank() || !channelAvatar.isNullOrBlank()) {
                                                Spacer(Modifier.height(3.dp))
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Box(
                                                        Modifier.size(22.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        if (!channelAvatar.isNullOrBlank()) {
                                                            AsyncImage(
                                                                model = channelAvatar,
                                                                contentDescription = null,
                                                                contentScale = ContentScale.Crop,
                                                                modifier = Modifier.fillMaxSize(),
                                                            )
                                                        } else {
                                                            Icon(Icons.Filled.Person, contentDescription = null, Modifier.size(14.dp), tint = Color.White.copy(alpha = 0.8f))
                                                        }
                                                    }
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(
                                                        subtitleMeta,
                                                        fontSize = 14.sp,
                                                        color = Color.White.copy(alpha = 0.84f),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(Modifier.width(16.dp))
                                        if (!liveVideo) {
                                            var swFocused by remember { mutableStateOf(false) }
                                            val toggleAutoplay = {
                                                val on = !settings.autoplayNext
                                                scope.launch { container.settings.set(K.autoplayNext, on) }
                                                onToast(if (on) "Autoplay is on" else "Autoplay is off")
                                            }
                                            Box(
                                                Modifier
                                                    .focusRequester(autoplayFocus)
                                                    .tvRowLeftRight(backFocus, captionsFocus)
                                                    .clip(RoundedCornerShape(20.dp))
                                                    .border(
                                                        width = if (swFocused) 2.dp else 0.dp,
                                                        color = if (swFocused) Color.White else Color.Transparent,
                                                        shape = RoundedCornerShape(20.dp),
                                                    )
                                                    .onFocusChanged {
                                                        val now = it.isFocused || it.hasFocus
                                                        swFocused = now
                                                        if (now) { focusedZone = "transport"; interactionTick++ }
                                                    }
                                                    .tvActivateOnCenter(toggleAutoplay)
                                                    .focusable()
                                                    .focusProperties { canFocus = false }
                                                    .clickable(onClick = toggleAutoplay)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                                    .semantics { contentDescription = "Autoplay" },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Switch(
                                                    checked = settings.autoplayNext,
                                                    onCheckedChange = null,
                                                    modifier = Modifier.height(36.dp),
                                                )
                                            }
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        TvIconCircle(
                                            icon = Icons.Filled.ClosedCaption,
                                            label = "Captions",
                                            zone = "transport",
                                            active = state.selectedCaption != null,
                                            size = 42.dp,
                                            iconSize = 22.dp,
                                            modifier = Modifier
                                                .focusRequester(captionsFocus)
                                                .tvRowLeftRight(if (!liveVideo) autoplayFocus else backFocus, settingsFocus),
                                        ) {
                                            focusedZone = "transport"; menuBackToSettings = false; menu = TvMenu.Captions
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        TvIconCircle(
                                            icon = Icons.Filled.Settings,
                                            label = "Settings",
                                            zone = "transport",
                                            size = 42.dp,
                                            iconSize = 22.dp,
                                            modifier = Modifier
                                                .focusRequester(settingsFocus)
                                                .tvRowLeftRight(captionsFocus, null),
                                        ) {
                                            focusedZone = "transport"; menuBackToSettings = false; menu = TvMenu.Settings
                                        }
                                    }

                                    if (stats) {
                                        val statsText by produceState("") {
                                            while (true) {
                                                val p = container.player.player
                                                val v = p.videoFormat
                                                val a = p.audioFormat
                                                val dropped = p.videoDecoderCounters?.droppedBufferCount ?: 0
                                                val total = p.videoDecoderCounters?.renderedOutputBufferCount ?: 0
                                                value = buildString {
                                                    appendLine("Video: ${v?.let { "${it.width}x${it.height}@${it.frameRate.takeIf { f -> f > 0 }?.toInt() ?: "?"} ${it.codecs ?: it.sampleMimeType}" } ?: "none"}")
                                                    appendLine("Audio: ${a?.let { "${it.codecs ?: it.sampleMimeType}" } ?: "none"}")
                                                    appendLine("Bitrate: ${((v?.bitrate ?: 0) + (a?.bitrate ?: 0)).takeIf { it > 0 }?.let { it / 1000 } ?: "?"} kbps")
                                                    appendLine("Buffer health: ${"%.1f".format(p.totalBufferedDuration / 1000f)} s")
                                                    appendLine("Frames: $dropped dropped of $total")
                                                    append("Speed: ${p.playbackParameters.speed}x")
                                                }
                                                delay(500)
                                            }
                                        }
                                        Text(
                                            statsText, color = Color.White, fontSize = 13.sp, lineHeight = 18.sp, fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.padding(start = 36.dp, top = 12.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(10.dp),
                                        )
                                    }

                                    // Center remains completely open so the video stays visible!
                                    Spacer(Modifier.weight(1f))

                                    // Bottom controls: slim seekbar + compact control buttons line (including 1 Quality icon) + compact actions + scroll-down Related videos.
                                    Column(Modifier.fillMaxWidth().padding(horizontal = 36.dp)) {
                                        TvSeekbar(
                                            container = container,
                                            seekbarFocus = seekbarFocus,
                                            downFocus = playFocus,
                                            upFocus = null,
                                            onFocusChange = { now ->
                                                seekbarFocused = now
                                                if (now) {
                                                    focusedZone = "seekbar"
                                                    interactionTick++
                                                    if (focusRequest?.first == "seekbar") focusRequest = null
                                                }
                                            },
                                            onScrub = { ms -> scrubMs = ms },
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            TvIconCircle(
                                                icon = Icons.Filled.SkipPrevious,
                                                label = "Previous",
                                                zone = "transport",
                                                size = 42.dp,
                                                iconSize = 22.dp,
                                                modifier = Modifier.focusProperties { up = seekbarFocus; down = firstActionFocus },
                                            ) { focusedZone = "transport"; container.player.previous() }
                                            Spacer(Modifier.width(12.dp))
                                            TvPill(
                                                label = "−10s",
                                                onVideoOverlay = true,
                                                compact = true,
                                                modifier = Modifier.focusProperties { up = seekbarFocus; down = firstActionFocus },
                                            ) { focusedZone = "transport"; container.player.seekBy(-10_000) }
                                            Spacer(Modifier.width(12.dp))
                                            Box(
                                                Modifier.size(52.dp).clip(CircleShape)
                                                    .background(StreamTubeTheme.extra.brand)
                                                    .border(if (playFocused) 2.5.dp else 0.dp, Color.White, CircleShape)
                                                    .focusRequester(playFocus)
                                                    .focusProperties { up = seekbarFocus; down = firstActionFocus }
                                                    .onFocusChanged {
                                                        val now = it.isFocused || it.hasFocus
                                                        playFocused = now
                                                        if (now) {
                                                            focusedZone = "transport"
                                                            interactionTick++
                                                            if (focusRequest?.first == "transport") focusRequest = null
                                                        }
                                                    }
                                                    .tvActivateOnCenter { container.player.togglePlay() }
                                                    .focusable()
                                                    .focusProperties { canFocus = false }
                                                    .clickable { container.player.togglePlay() },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                                                    Modifier.size(28.dp), tint = StreamTubeTheme.extra.onBrand,
                                                )
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            TvPill(
                                                label = "+10s",
                                                onVideoOverlay = true,
                                                compact = true,
                                                modifier = Modifier.focusProperties { up = seekbarFocus; down = firstActionFocus },
                                            ) { focusedZone = "transport"; container.player.seekBy(10_000) }
                                            Spacer(Modifier.width(12.dp))
                                            TvIconCircle(
                                                icon = Icons.Filled.SkipNext,
                                                label = "Next",
                                                zone = "transport",
                                                size = 42.dp,
                                                iconSize = 22.dp,
                                                modifier = Modifier.focusProperties { up = seekbarFocus; down = firstActionFocus },
                                            ) { focusedZone = "transport"; container.player.next() }
                                            Spacer(Modifier.width(12.dp))
                                            TvIconCircle(
                                                icon = Icons.Filled.Repeat,
                                                label = "Loop",
                                                zone = "transport",
                                                active = state.loop,
                                                size = 42.dp,
                                                iconSize = 22.dp,
                                                modifier = Modifier.focusProperties { up = seekbarFocus; down = firstActionFocus },
                                            ) {
                                                focusedZone = "transport"
                                                container.player.setLoop(!state.loop)
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            TvIconCircle(
                                                icon = Icons.Filled.HighQuality,
                                                label = "Quality",
                                                zone = "transport",
                                                active = state.selectedQuality != 0,
                                                size = 42.dp,
                                                iconSize = 22.dp,
                                                modifier = Modifier.focusProperties { up = seekbarFocus; down = firstActionFocus },
                                            ) {
                                                focusedZone = "transport"
                                                menuBackToSettings = false
                                                menu = TvMenu.Quality
                                            }
                                            if (state.current?.isLive == true || state.details?.isLive == true || video.isLive) {
                                                Spacer(Modifier.width(12.dp))
                                                TvLiveEdgePill(
                                                    container = container,
                                                    modifier = Modifier.focusProperties { up = seekbarFocus; down = firstActionFocus },
                                                ) {
                                                    focusedZone = "transport"
                                                    container.player.seekToLiveEdge()
                                                }
                                            }
                                        }

                                        // Compact Actions row (no Queue button; Down reveals Related videos).
                                        Spacer(Modifier.height(10.dp))
                                        val liveNow = details?.isLive == true || video.isLive
                                        val chapters = if (!settings.hideChapters) details?.chapters.orEmpty() else emptyList()
                                        val hasMoreBelow = relatedVideos.isNotEmpty() || chapters.isNotEmpty()
                                        val actionItems = buildList {
                                            add(
                                                TvPlayerActionItem(
                                                    key = "like",
                                                    label = details?.likeCount?.takeIf { it >= 0 }?.let { "Like ${Format.compact(LocalResources.current, it)}" } ?: "Like",
                                                    icon = if (rating == Rating.Liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                                                    active = rating == Rating.Liked,
                                                ) {
                                                    scope.launch {
                                                        val msg = container.engagement.rate(video, if (rating == Rating.Liked) Rating.None else Rating.Liked)
                                                        if (msg != null) onToast(msg)
                                                    }
                                                },
                                            )
                                            add(
                                                TvPlayerActionItem(
                                                    key = "dislike",
                                                    label = "Dislike",
                                                    icon = if (rating == Rating.Disliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                                                    active = rating == Rating.Disliked,
                                                ) {
                                                    scope.launch {
                                                        val msg = container.engagement.rate(video, if (rating == Rating.Disliked) Rating.None else Rating.Disliked)
                                                        if (msg != null) onToast(msg)
                                                    }
                                                },
                                            )
                                            if (channelUrl.isNotBlank()) {
                                                add(
                                                    TvPlayerActionItem(
                                                        key = "subscribe",
                                                        label = if (subscribed) "Subscribed" else "Subscribe",
                                                        icon = if (subscribed) Icons.Filled.Check else null,
                                                        active = subscribed,
                                                    ) {
                                                        scope.launch {
                                                            val msg = container.engagement.subscribe(channelUrl, channelName, channelAvatar, !subscribed)
                                                            if (msg != null) onToast(msg)
                                                        }
                                                    },
                                                )
                                            }
                                            add(
                                                TvPlayerActionItem(
                                                    key = "comments",
                                                    label = if (liveNow) "Live chat" else "Comments",
                                                    icon = Icons.AutoMirrored.Outlined.Comment,
                                                ) {
                                                    if (liveNow) liveChatOpen = true else commentsOpen = true
                                                },
                                            )
                                            add(
                                                TvPlayerActionItem(
                                                    key = "save",
                                                    label = "Save",
                                                    icon = Icons.Filled.Bookmark,
                                                ) {
                                                    scope.launch {
                                                        onToast(container.engagement.toggleWatchLater(video))
                                                    }
                                                },
                                            )
                                            if (channelUrl.isNotBlank()) {
                                                add(
                                                    TvPlayerActionItem(
                                                        key = "channel",
                                                        label = "Channel",
                                                    ) {
                                                        onOpenChannel(channelUrl, channelName.ifBlank { null })
                                                    },
                                                )
                                            }
                                            if (!liveNow) {
                                                add(
                                                    TvPlayerActionItem(
                                                        key = "audio_only",
                                                        label = if (state.audioOnly) "Audio only: on" else "Audio only",
                                                        icon = Icons.Outlined.Headphones,
                                                        active = state.audioOnly,
                                                    ) {
                                                        container.player.setAudioOnly(!state.audioOnly)
                                                    },
                                                )
                                                add(
                                                    TvPlayerActionItem(
                                                        key = "download",
                                                        label = "Download",
                                                        icon = Icons.Outlined.Download,
                                                    ) {
                                                        scope.launch { container.downloads.enqueue(video, settings.dlAudioOnly, settings.dlQuality) }
                                                        onToast("Download started")
                                                    },
                                                )
                                            }
                                            add(
                                                TvPlayerActionItem(
                                                    key = "share",
                                                    label = "Share",
                                                    icon = Icons.Outlined.Share,
                                                ) {
                                                    context.startActivity(
                                                        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, video.url), "Share"),
                                                    )
                                                },
                                            )
                                        }
                                        val actionFocusers = remember(actionItems.map { it.key }) {
                                            actionItems.mapIndexed { idx, _ -> if (idx == 0) firstActionFocus else FocusRequester() }
                                        }
                                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                            Row(
                                                Modifier.horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                actionItems.forEachIndexed { idx, act ->
                                                    val mod = Modifier
                                                        .focusRequester(actionFocusers[idx])
                                                        .onFocusChanged {
                                                            if (it.isFocused || it.hasFocus) {
                                                                focusedZone = "transport"
                                                                interactionTick++
                                                                if (idx == 0) {
                                                                    actionsFocused = true
                                                                    if (focusRequest?.first == "actions") focusRequest = null
                                                                }
                                                            } else if (idx == 0) {
                                                                actionsFocused = false
                                                            }
                                                        }
                                                        .focusProperties { up = playFocus }
                                                        .tvRowLeftRight(actionFocusers.getOrNull(idx - 1), actionFocusers.getOrNull(idx + 1))
                                                        .onPreviewKeyEvent { e ->
                                                            if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown && hasMoreBelow) {
                                                                relatedExpanded = true
                                                                requestZone("related")
                                                                true
                                                            } else false
                                                        }
                                                    if (act.icon != null) {
                                                        TvActionPill(
                                                            label = act.label,
                                                            icon = act.icon,
                                                            active = act.active,
                                                            onVideoOverlay = true,
                                                            compact = true,
                                                            modifier = mod,
                                                            onClick = act.onClick,
                                                        )
                                                    } else {
                                                        TvPill(
                                                            label = act.label,
                                                            onVideoOverlay = true,
                                                            compact = true,
                                                            modifier = mod,
                                                            onClick = act.onClick,
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        if (!relatedExpanded && hasMoreBelow) {
                                            Spacer(Modifier.height(6.dp))
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    Icons.Filled.KeyboardArrowDown,
                                                    contentDescription = null,
                                                    Modifier.size(16.dp),
                                                    tint = Color.White.copy(alpha = 0.72f),
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    "Related videos",
                                                    fontSize = 12.sp,
                                                    color = Color.White.copy(alpha = 0.72f),
                                                )
                                            }
                                        }

                                        AnimatedVisibility(
                                            visible = relatedExpanded && hasMoreBelow,
                                            enter = fadeIn(tween(150)) + expandVertically(tween(160, easing = FastOutSlowInEasing)),
                                            exit = fadeOut(tween(120)) + shrinkVertically(tween(140, easing = FastOutSlowInEasing)),
                                        ) {
                                            Column(
                                                Modifier.fillMaxWidth().padding(top = 12.dp)
                                                    .onPreviewKeyEvent { e ->
                                                        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp) {
                                                            relatedExpanded = false
                                                            requestZone("actions")
                                                            true
                                                        } else false
                                                    },
                                            ) {
                                                if (chapters.isNotEmpty()) {
                                                    val chapterFocusers = remember(chapters.map { it.startSec }) {
                                                        chapters.map { FocusRequester() }
                                                    }
                                                    Row(
                                                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    ) {
                                                        chapters.forEachIndexed { cIdx, ch ->
                                                            TvPill(
                                                                label = "${Format.duration(ch.startSec)}  ${ch.title}",
                                                                onVideoOverlay = true,
                                                                compact = true,
                                                                modifier = Modifier
                                                                    .focusRequester(
                                                                        if (relatedVideos.isEmpty() && cIdx == 0) relatedFirstFocus else chapterFocusers[cIdx],
                                                                    )
                                                                    .tvRowLeftRight(chapterFocusers.getOrNull(cIdx - 1), chapterFocusers.getOrNull(cIdx + 1)),
                                                            ) {
                                                                container.player.seekTo(ch.startSec * 1000)
                                                            }
                                                        }
                                                    }
                                                    Spacer(Modifier.height(10.dp))
                                                }
                                                if (relatedVideos.isNotEmpty()) {
                                                    TvShelf(
                                                        title = "Related videos",
                                                        videos = relatedVideos,
                                                        shelfKey = "watch:related",
                                                        firstItemFocusRequester = relatedFirstFocus,
                                                        onLoadMore = { loadMoreRelated() },
                                                        loadingMore = loadingMoreRelated,
                                                        onClick = { v ->
                                                            relatedExpanded = false
                                                            onPlay(v, relatedVideos)
                                                        },
                                                    ) { v, modifier, memoryKey, click ->
                                                        TvCard(
                                                            video = v,
                                                            cardWidth = 210.dp,
                                                            memoryKey = memoryKey,
                                                            modifier = modifier.onFocusChanged {
                                                                if (it.isFocused || it.hasFocus) {
                                                                    focusedZone = "transport"
                                                                    interactionTick++
                                                                    if (v.id == relatedVideos.firstOrNull()?.id) {
                                                                        relatedFocused = true
                                                                        if (focusRequest?.first == "related") focusRequest = null
                                                                    }
                                                                } else if (v.id == relatedVideos.firstOrNull()?.id) {
                                                                    relatedFocused = false
                                                                }
                                                            },
                                                            onClick = click,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(14.dp))
                                    }
                                }
                            }
                        }

                        // Floating quick-seek timestamp badge (shown even with controls hidden).
                        val overlayLiftBottom = when {
                            !controlsVisible || commentsOpen -> 44.dp
                            relatedExpanded -> 360.dp
                            else -> 168.dp
                        }
                        scrubMs?.let { ms ->
                            Box(
                                Modifier.align(Alignment.BottomCenter)
                                    .padding(bottom = overlayLiftBottom)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.82f))
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                Text(Format.position(ms), fontSize = 18.sp, color = Color.White, fontWeight = FontWeight.Medium)
                            }
                        }

                        // SponsorBlock skip prompt (shown even with controls hidden).
                        state.skipPrompt?.let { seg ->
                            Box(
                                Modifier.align(Alignment.BottomEnd)
                                    .padding(end = 36.dp, bottom = if (controlsVisible && !commentsOpen) overlayLiftBottom else 44.dp)
                                    .clip(RoundedCornerShape(24.dp)).background(Color.Black.copy(alpha = 0.72f))
                                    .onFocusChanged { if (it.isFocused || it.hasFocus) { focusedZone = "transport"; interactionTick++ } }
                                    .tvActivateOnCenter { container.player.skipPrompted() }
                                    .focusable()
                                    .focusProperties { canFocus = false }
                                    .clickable { container.player.skipPrompted() }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(Color(seg.category.color.toInt())))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Skip ${seg.category.label.lowercase()}", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }

                    // Video title + channel subtitle below the shrunk video when Comments are open side-by-side.
                    if (commentsOpen) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 14.dp)) {
                            Text(
                                details?.title?.takeIf { it.isNotBlank() } ?: video.title,
                                fontSize = 18.sp,
                                lineHeight = 24.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                color = Color.White,
                            )
                            if (channelName.isNotBlank() || !channelAvatar.isNullOrBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!channelAvatar.isNullOrBlank()) {
                                        AsyncImage(
                                            model = channelAvatar,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(24.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text(
                                        listOfNotNull(
                                            channelName.ifBlank { null },
                                            details?.viewCount?.takeIf { it >= 0 }?.let { Format.views(LocalResources.current, it) },
                                        ).joinToString(" • "),
                                        fontSize = 14.sp,
                                        color = Color.White.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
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

            menu?.let { current ->
                TvMenuPanel(
                    container = container,
                    menu = current,
                    onClose = { menuBackToSettings = false; menu = null },
                    onToast = onToast,
                    onNavigate = { if (menu == TvMenu.Settings) menuBackToSettings = true; menu = it },
                    zoomed = zoom,
                    onZoomToggle = { zoom = !zoom },
                    showStats = stats,
                    onStatsToggle = { stats = !stats },
                )
            }
            if (liveChatOpen) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
                    Box(
                        Modifier.width(400.dp).fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.98f)),
                    ) {
                        LiveChatPanel(vm, onClose = { liveChatOpen = false })
                    }
                }
            }
        }
    }
}

/** "Auto (1080p)" while automatic ([selectedQuality] 0), else the chosen rung's label. */
internal fun tvQualityLabel(selectedQuality: Int, playingQuality: Int, qualities: List<QualityOption>): String =
    if (selectedQuality == 0) {
        "Auto" + (playingQuality.takeIf { it > 0 }?.let { " (${it}p)" } ?: "")
    } else {
        qualities.firstOrNull { it.height == selectedQuality }?.label ?: "${selectedQuality}p"
    }

@Composable
private fun TvSeekbar(
    container: AppContainer,
    seekbarFocus: FocusRequester,
    downFocus: FocusRequester,
    upFocus: FocusRequester? = null,
    onFocusChange: (Boolean) -> Unit,
    onScrub: (Long) -> Unit,
) {
    val state by container.player.state.collectAsState()
    val progress by container.player.progress.collectAsState()
    var focused by remember { mutableStateOf(false) }
    val total = progress.durationMs.coerceAtLeast(1)
    val posFrac = (progress.positionMs.toFloat() / total).coerceIn(0f, 1f)
    val bufFrac = (progress.bufferedMs.toFloat() / total).coerceIn(0f, 1f)
    Column {
        BoxWithConstraints(
            Modifier.fillMaxWidth()
                // Padding first: a layout modifier after .focusable() breaks
                // programmatic grants to this node.
                .padding(vertical = 8.dp)
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionLeft -> { container.player.seekBy(-10_000); onScrub((progress.positionMs - 10_000).coerceAtLeast(0)); true }
                        Key.DirectionRight -> { container.player.seekBy(10_000); onScrub(progress.positionMs + 10_000); true }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { container.player.togglePlay(); true }
                        Key.DirectionUp -> if (upFocus != null) { upFocus.requestFocus(); true } else false
                        else -> false
                    }
                }
                .focusRequester(seekbarFocus)
                .focusProperties {
                    down = downFocus
                    if (upFocus != null) up = upFocus
                }
                .onFocusChanged {
                    val now = it.isFocused || it.hasFocus
                    focused = now
                    onFocusChange(now)
                }
                .semantics { contentDescription = "Seekbar" }
                .focusable(),
        ) {
            val trackH = if (focused) 6.dp else 4.dp
            Box(Modifier.fillMaxWidth().height(trackH).align(Alignment.CenterStart).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.28f)))
            Box(Modifier.fillMaxWidth(bufFrac).height(trackH).align(Alignment.CenterStart).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.45f)))
            state.segments.forEach { seg ->
                val left = (seg.startMs.toFloat() / total).coerceIn(0f, 1f)
                val wFrac = ((seg.endMs - seg.startMs).toFloat() / total).coerceIn(0f, 1f)
                if (wFrac > 0f) {
                    Box(
                        Modifier.offset(x = maxWidth * left, y = 0.dp)
                            .width(maxWidth * wFrac).height(trackH)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(seg.category.color.toInt())),
                    )
                }
            }
            if (state.repeatA != null && state.repeatB != null && state.repeatB!! > state.repeatA!!) {
                val aFrac = (state.repeatA!!.toFloat() / total).coerceIn(0f, 1f)
                val bFrac = (state.repeatB!!.toFloat() / total).coerceIn(0f, 1f)
                Box(
                    Modifier.offset(x = maxWidth * aFrac, y = 0.dp)
                        .width(maxWidth * (bFrac - aFrac))
                        .height(trackH)
                        .align(Alignment.CenterStart)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0xFF4FC3F7).copy(alpha = 0.55f)),
                )
            }
            Box(Modifier.fillMaxWidth(posFrac).height(trackH).align(Alignment.CenterStart).clip(RoundedCornerShape(3.dp)).background(StreamTubeTheme.extra.brand))
            state.repeatA?.let { a ->
                val frac = (a.toFloat() / total).coerceIn(0f, 1f)
                Box(Modifier.offset(x = maxWidth * frac - 1.5.dp, y = 0.dp).width(3.dp).height(trackH + 6.dp).align(Alignment.CenterStart).background(Color.White))
            }
            state.repeatB?.let { b ->
                val frac = (b.toFloat() / total).coerceIn(0f, 1f)
                Box(Modifier.offset(x = maxWidth * frac - 1.5.dp, y = 0.dp).width(3.dp).height(trackH + 6.dp).align(Alignment.CenterStart).background(Color.White))
            }
            val thumbSize = if (focused) 16.dp else 10.dp
            Box(
                Modifier.offset(x = maxWidth * posFrac - thumbSize / 2, y = 0.dp)
                    .size(thumbSize)
                    .align(Alignment.CenterStart)
                    .clip(CircleShape)
                    .background(StreamTubeTheme.extra.brand)
                    .border(if (focused) 2.5.dp else 0.dp, if (focused) Color.White else Color.Transparent, CircleShape),
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(Format.position(progress.positionMs), fontSize = 13.sp, color = Color.White.copy(alpha = 0.88f))
            Spacer(Modifier.weight(1f))
            if (state.current?.isLive == true || state.details?.isLive == true) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (progress.behindLive) Color.White.copy(alpha = 0.6f) else StreamTubeTheme.extra.live),
                    )
                    Text("LIVE", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.92f))
                }
            } else {
                Text(Format.position(progress.durationMs), fontSize = 13.sp, color = Color.White.copy(alpha = 0.88f))
            }
        }
    }
}

@Composable
private fun TvMenuPanel(
    container: AppContainer,
    menu: TvMenu,
    onClose: () -> Unit,
    onToast: (String) -> Unit,
    onNavigate: (TvMenu) -> Unit = {},
    zoomed: Boolean = false,
    onZoomToggle: () -> Unit = {},
    showStats: Boolean = false,
    onStatsToggle: () -> Unit = {},
) {
    val state by container.player.state.collectAsState()
    val firstFocus = remember(menu) { FocusRequester() }
    LaunchedEffect(menu) {
        delay(50)
        repeat(6) {
            if (runCatching { firstFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            delay(50)
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier.width(400.dp).fillMaxHeight()
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.97f))
                .padding(start = 28.dp, end = 28.dp, top = 36.dp, bottom = 36.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (menu) {
                        TvMenu.Settings -> "Settings"
                        TvMenu.Quality -> "Quality"
                        TvMenu.Speed -> "Playback speed"
                        TvMenu.Captions -> "Captions"
                        TvMenu.CaptionTranslate -> "Auto-translate"
                        TvMenu.Audio -> "Audio track"
                        TvMenu.Sleep -> "Sleep timer"
                        TvMenu.AbRepeat -> "A-B repeat"
                    },
                    fontSize = 26.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close", Modifier.size(28.dp)) }
            }
            Spacer(Modifier.height(16.dp))
            androidx.compose.runtime.key(menu) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    when (menu) {
                        TvMenu.Settings -> {
                            item {
                                TvMenuRow(
                                    "Quality", selected = false, first = firstFocus,
                                    subtitle = if (state.audioOnly) "Audio only"
                                    else tvQualityLabel(state.selectedQuality, state.playingQuality, state.qualities),
                                ) { onNavigate(TvMenu.Quality) }
                            }
                            item { TvMenuRow("Playback speed", selected = false) { onNavigate(TvMenu.Speed) } }
                            item {
                                val capSub = when {
                                    state.captionTranslate.isNotBlank() && state.selectedCaption != null -> "Auto (${translateLangName(state.captionTranslate)})"
                                    else -> state.captions.firstOrNull { it.id == state.selectedCaption }?.label ?: "Off"
                                }
                                TvMenuRow("Captions", selected = state.selectedCaption != null, subtitle = capSub) { onNavigate(TvMenu.Captions) }
                            }
                            item { TvMenuRow("Audio track", selected = false) { onNavigate(TvMenu.Audio) } }
                            item { TvMenuRow("Sleep timer", selected = false) { onNavigate(TvMenu.Sleep) } }
                            item { TvMenuRow("Video zoom", selected = zoomed) { onZoomToggle(); onClose() } }
                            item { TvMenuRow("Loop", selected = state.loop) { container.player.setLoop(!state.loop); onClose() } }
                            if (state.details?.isLive != true && state.current?.isLive != true) item {
                                val abSubtitle = when {
                                    state.repeatA != null && state.repeatB != null -> "${Format.position(state.repeatA!!)} – ${Format.position(state.repeatB!!)}"
                                    state.repeatA != null -> "A: ${Format.position(state.repeatA!!)}"
                                    else -> "Off"
                                }
                                TvMenuRow("A-B repeat", selected = state.repeatA != null || state.repeatB != null, subtitle = abSubtitle) { onNavigate(TvMenu.AbRepeat) }
                            }
                            if (state.details?.isLive != true) item {
                                TvMenuRow("Audio only", selected = state.audioOnly) { container.player.setAudioOnly(!state.audioOnly); onClose() }
                            }
                            item { TvMenuRow("Stats for nerds", selected = showStats) { onStatsToggle(); onClose() } }
                        }
                        TvMenu.Sleep -> {
                            item { TvMenuRow("Off", selected = state.sleepAt == 0L && !state.sleepAtEnd, first = firstFocus) { container.player.setSleepTimer(0); onClose() } }
                            items(listOf(10, 15, 20, 30, 45, 60), key = { it }) { m ->
                                TvMenuRow("$m minutes", selected = false) { container.player.setSleepTimer(m); onClose() }
                            }
                            item { TvMenuRow("End of video", selected = state.sleepAtEnd) { container.player.setSleepTimer(-1); onClose() } }
                        }
                        TvMenu.AbRepeat -> {
                            item {
                                TvMenuRow("Set A (current)", selected = state.repeatA != null, first = firstFocus, subtitle = state.repeatA?.let { Format.position(it) }) {
                                    container.player.setRepeatA()
                                    onToast("A-B repeat: A set")
                                    onClose()
                                }
                            }
                            item {
                                TvMenuRow("Set B (current)", selected = state.repeatB != null, subtitle = state.repeatB?.let { Format.position(it) }) {
                                    container.player.setRepeatB()
                                    onToast("A-B repeat: B set")
                                    onClose()
                                }
                            }
                            if (state.repeatA != null || state.repeatB != null) {
                                item {
                                    TvMenuRow("Clear A-B repeat", selected = false) {
                                        container.player.clearAbRepeat()
                                        onToast("A-B repeat cleared")
                                        onClose()
                                    }
                                }
                            }
                        }
                        TvMenu.Quality -> {
                            item {
                                TvMenuRow(
                                    label = "Auto",
                                    selected = state.selectedQuality == 0,
                                    first = firstFocus,
                                    subtitle = state.playingQuality.takeIf { it > 0 }?.let { "${it}p" },
                                ) {
                                    container.player.applyQuality(0)
                                    onToast("Quality: Auto")
                                    onClose()
                                }
                            }
                            items(state.qualities, key = { it.height }) { q ->
                                TvMenuRow(q.label, selected = state.selectedQuality == q.height) {
                                    container.player.applyQuality(q.height)
                                    onToast("Quality: ${q.label}")
                                    onClose()
                                }
                            }
                        }
                        TvMenu.Speed -> {
                            val speeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
                            items(speeds, key = { it }) { sp ->
                                TvMenuRow("${sp}x", selected = kotlin.math.abs(state.speed - sp) < 0.001f, first = if (sp == 1f) firstFocus else null) {
                                    container.player.setSpeed(sp); onClose()
                                }
                            }
                        }
                        TvMenu.Captions -> {
                            item {
                                TvMenuRow("Off", selected = state.selectedCaption == null, first = firstFocus) {
                                    container.player.selectCaption(null); onClose()
                                }
                            }
                            if (!state.offline && (state.details?.captions?.isNotEmpty() == true || state.captions.isNotEmpty())) {
                                item {
                                    TvMenuRow(
                                        "Auto-translate",
                                        selected = state.captionTranslate.isNotBlank(),
                                        subtitle = state.captionTranslate.takeIf { it.isNotBlank() }?.let(::translateLangName) ?: "Off",
                                    ) { onNavigate(TvMenu.CaptionTranslate) }
                                }
                            }
                            items(state.captions.filter { !it.isTranslated }, key = { it.id }) { c ->
                                TvMenuRow(c.label + c.language?.let { " ($it)" }.orEmpty(), selected = state.selectedCaption == c.id) {
                                    container.player.selectCaption(c.id); onClose()
                                }
                            }
                        }
                        TvMenu.CaptionTranslate -> {
                            item {
                                TvMenuRow("Off", selected = state.captionTranslate.isBlank(), first = firstFocus) {
                                    container.player.selectCaptionTranslate("")
                                    onToast("Auto-translate: Off")
                                    onClose()
                                }
                            }
                            items(orderedTranslateLangs(), key = { it.code }) { lang ->
                                TvMenuRow(lang.name, selected = state.captionTranslate == lang.code, subtitle = lang.code) {
                                    container.player.selectCaptionTranslate(lang.code)
                                    onToast("Auto-translate: ${lang.name}")
                                    onClose()
                                }
                            }
                        }
                        TvMenu.Audio -> {
                            items(state.audioTracks, key = { it.id }) { t ->
                                TvMenuRow(t.label, selected = state.selectedAudio == t.id, first = if (t.id == state.selectedAudio) firstFocus else null) {
                                    container.player.selectAudio(t.id); onClose()
                                }
                            }
                        }
                    }
                }
            }
            if (menu == TvMenu.Quality && state.qualities.isEmpty()) {
                Text("Qualities appear once playback starts.", fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TvMenuRow(label: String, selected: Boolean, first: FocusRequester? = null, subtitle: String? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val zone = LocalTvPlayerZone.current
    Row(
        Modifier.fillMaxWidth()
            .then(if (first != null) Modifier.focusRequester(first) else Modifier)
            .onFocusChanged {
                val now = it.isFocused || it.hasFocus
                focused = now
                if (now) zone("panel")
            }
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .tvActivateOnCenter(onClick)
            .focusable()
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 20.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle != null) {
            Text(subtitle, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(10.dp))
        }
        if (selected) Icon(Icons.Filled.Check, contentDescription = "Selected", Modifier.size(24.dp), tint = StreamTubeTheme.extra.brand)
    }
}

/**
 * Comments drawer designed for side-by-side layout next to the shrunk video pane.
 * Supports pagination and traps Left/Right D-pad keys inside the drawer.
 */
@Composable
fun TvCommentsPanel(
    container: AppContainer,
    videoId: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier.width(380.dp).fillMaxHeight(),
) {
    val scope = rememberCoroutineScope()
    var comments by remember(videoId) { mutableStateOf<List<Comment>>(emptyList()) }
    var nextPage by remember(videoId) { mutableStateOf<Page?>(null) }
    var loading by remember(videoId) { mutableStateOf(true) }
    var loadingMore by remember(videoId) { mutableStateOf(false) }
    var errorMsg by remember(videoId) { mutableStateOf<String?>(null) }

    LaunchedEffect(videoId) {
        loading = true
        errorMsg = null
        try {
            val page = container.youtube.comments(videoId)
            comments = page.items
            nextPage = page.nextPage
        } catch (e: com.valortube.android.data.CommentsDisabledException) {
            errorMsg = "Comments are turned off for this video."
        } catch (e: Exception) {
            errorMsg = "Couldn't load comments."
        } finally {
            loading = false
        }
    }

    fun loadMoreComments() {
        val page = nextPage ?: return
        if (loadingMore) return
        loadingMore = true
        scope.launch {
            try {
                val res = runCatching { container.youtube.commentsMore(videoId, page) }.getOrNull()
                if (res != null) {
                    val seen = comments.mapTo(HashSet()) { it.id }
                    comments = comments + res.items.filter { seen.add(it.id) }
                    nextPage = res.nextPage
                }
            } finally {
                loadingMore = false
            }
        }
    }

    val zone = LocalTvPlayerZone.current
    val closeFocus = remember { FocusRequester() }
    val firstFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        delay(50)
        runCatching { closeFocus.requestFocus() }
    }
    LaunchedEffect(comments.isNotEmpty()) {
        if (comments.isNotEmpty()) {
            delay(50)
            runCatching { firstFocus.requestFocus() }
        }
    }
    LaunchedEffect(listState, comments.size, nextPage) {
        if (nextPage == null) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { last ->
                if (comments.isNotEmpty() && last >= comments.size - 4) {
                    loadMoreComments()
                }
            }
    }

    Column(
        modifier
            .background(MaterialTheme.colorScheme.surface)
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && (e.key == Key.DirectionLeft || e.key == Key.DirectionRight)) {
                    true
                } else false
            }
            .padding(start = 24.dp, end = 24.dp, top = 26.dp, bottom = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Comments", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            var closeFocused by remember { mutableStateOf(false) }
            Box(
                Modifier.size(48.dp)
                    .clip(CircleShape)
                    .background(if (closeFocused) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .focusRequester(closeFocus)
                    .onFocusChanged {
                        val now = it.isFocused || it.hasFocus
                        closeFocused = now
                        if (now) zone("panel")
                    }
                    .tvActivateOnCenter(onClose)
                    .focusable()
                    .focusProperties { canFocus = false }
                    .clickable(onClick = onClose)
                    .semantics { contentDescription = "Close comments" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Close, contentDescription = null, Modifier.size(26.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        when {
            loading -> Text("Loading comments…", fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            errorMsg != null -> Text(errorMsg!!, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            comments.isEmpty() -> Text("No comments yet.", fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(comments, key = { _, it -> it.id }) { idx, comment ->
                    var focused by remember { mutableStateOf(false) }
                    Row(
                        Modifier.fillMaxWidth()
                            .then(if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (focused) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else Color.Transparent)
                            .onFocusChanged {
                                val now = it.isFocused || it.hasFocus
                                focused = now
                                if (now) zone("panel")
                            }
                            .focusable()
                            .padding(10.dp),
                    ) {
                        AsyncImage(
                            model = comment.authorAvatar, contentDescription = null,
                            modifier = Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                listOfNotNull(comment.author, comment.publishedText.takeIf { it.isNotBlank() }).joinToString(" • "),
                                fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(comment.text, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 6, overflow = TextOverflow.Ellipsis)
                            if (comment.likeText != null) {
                                Spacer(Modifier.height(3.dp))
                                Text(comment.likeText, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (loadingMore) {
                    item(key = "comments:loading") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TvIconCircle(
    icon: ImageVector,
    label: String,
    zone: String,
    active: Boolean = false,
    size: Dp = 58.dp,
    iconSize: Dp = 29.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val playerZone = LocalTvPlayerZone.current
    Box(
        modifier = modifier.size(size)
            .clip(CircleShape)
            .background(
                when {
                    focused -> StreamTubeTheme.extra.brand
                    active -> StreamTubeTheme.extra.brand.copy(alpha = 0.85f)
                    else -> Color.White.copy(alpha = 0.16f)
                },
            )
            .border(
                width = if (focused) 2.5.dp else 0.dp,
                color = if (focused) Color.White else Color.Transparent,
                shape = CircleShape,
            )
            .onFocusChanged {
                val now = it.isFocused || it.hasFocus
                focused = now
                if (now) playerZone(zone)
            }
            .tvActivateOnCenter(onClick)
            .focusable()
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            Modifier.size(iconSize),
            tint = if (focused) StreamTubeTheme.extra.onBrand else Color.White,
        )
    }
}

@Composable
fun TvActionPill(
    label: String,
    icon: ImageVector? = null,
    active: Boolean = false,
    onVideoOverlay: Boolean = false,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val playerZone = LocalTvPlayerZone.current
    val bg = when {
        focused -> StreamTubeTheme.extra.brand
        active -> if (onVideoOverlay) StreamTubeTheme.extra.brand.copy(alpha = 0.9f) else MaterialTheme.colorScheme.primaryContainer
        onVideoOverlay -> Color.White.copy(alpha = 0.18f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fg = when {
        focused -> StreamTubeTheme.extra.onBrand
        active && onVideoOverlay -> StreamTubeTheme.extra.onBrand
        onVideoOverlay -> Color.White
        active -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val corner = if (compact) 20.dp else 24.dp
    val hPad = if (compact) 12.dp else 18.dp
    val vPad = if (compact) 7.dp else 11.dp
    val iconSz = if (compact) 16.dp else 20.dp
    val fontSz = if (compact) 14.sp else 17.sp
    Row(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(bg)
            .border(
                width = if (focused && onVideoOverlay) 2.dp else 0.dp,
                color = if (focused && onVideoOverlay) Color.White else Color.Transparent,
                shape = RoundedCornerShape(corner),
            )
            .onFocusChanged {
                val now = it.isFocused || it.hasFocus
                focused = now
                if (now) playerZone("transport")
            }
            .tvActivateOnCenter(onClick)
            .focusable()
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick)
            .padding(horizontal = hPad, vertical = vPad),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, Modifier.size(iconSz), tint = fg)
            Spacer(Modifier.width(if (compact) 6.dp else 8.dp))
        }
        Text(label, fontSize = fontSz, fontWeight = FontWeight.Medium, color = fg, maxLines = 1)
    }
}

@Composable
private fun TvLiveEdgePill(
    container: AppContainer,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val progress by container.player.progress.collectAsState()
    var focused by remember { mutableStateOf(false) }
    val playerZone = LocalTvPlayerZone.current
    val behindLive = progress.behindLive
    val bg = when {
        focused -> StreamTubeTheme.extra.brand
        behindLive -> Color.White.copy(alpha = 0.22f)
        else -> Color.White.copy(alpha = 0.14f)
    }
    val fg = if (focused) StreamTubeTheme.extra.onBrand else Color.White
    val dotColor = when {
        focused -> StreamTubeTheme.extra.onBrand
        behindLive -> Color.White.copy(alpha = 0.65f)
        else -> StreamTubeTheme.extra.live
    }
    Row(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = if (focused) Color.White else Color.Transparent,
                shape = RoundedCornerShape(20.dp),
            )
            .onFocusChanged {
                val now = it.isFocused || it.hasFocus
                focused = now
                if (now) playerZone("transport")
            }
            .tvActivateOnCenter(onClick)
            .focusable()
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick)
            .semantics { contentDescription = if (behindLive) "Jump to live" else "Live" }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
        Text("LIVE", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
    }
}

@Composable
fun TvPill(
    label: String,
    modifier: Modifier = Modifier,
    onVideoOverlay: Boolean = false,
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val playerZone = LocalTvPlayerZone.current
    val bg = when {
        focused -> StreamTubeTheme.extra.brand
        onVideoOverlay -> Color.White.copy(alpha = 0.18f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fg = when {
        focused -> StreamTubeTheme.extra.onBrand
        onVideoOverlay -> Color.White
        else -> MaterialTheme.colorScheme.onSurface
    }
    val corner = if (compact) 20.dp else 24.dp
    val hPad = if (compact) 12.dp else 18.dp
    val vPad = if (compact) 7.dp else 11.dp
    val fontSz = if (compact) 14.sp else 17.sp
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(bg)
            .border(
                width = if (focused && onVideoOverlay) 2.dp else 0.dp,
                color = if (focused && onVideoOverlay) Color.White else Color.Transparent,
                shape = RoundedCornerShape(corner),
            )
            .onFocusChanged {
                val now = it.isFocused || it.hasFocus
                focused = now
                if (now) playerZone("transport")
            }
            .tvActivateOnCenter(onClick)
            .focusable()
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick)
            .padding(horizontal = hPad, vertical = vPad),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = fontSz, fontWeight = FontWeight.Medium, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
