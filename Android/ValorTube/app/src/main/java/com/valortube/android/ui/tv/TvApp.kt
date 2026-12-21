package com.valortube.android.ui.tv

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.valortube.android.AppContainer
import com.valortube.android.data.model.VideoItem
import com.valortube.android.ui.ActivityHooks
import com.valortube.android.ui.AppActions
import com.valortube.android.ui.FormFactor
import com.valortube.android.ui.LocalActions
import com.valortube.android.ui.LocalContainer
import com.valortube.android.ui.LocalFormFactor
import com.valortube.android.ui.LocalSettings
import com.valortube.android.ui.screens.settings.SettingsScreen
import com.valortube.android.ui.theme.StreamTubeTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/** Destinations in the TV shell. Back stack lives in [TvApp]. */
sealed interface TvDestination {
    data object Home : TvDestination
    data class Search(val query: String? = null) : TvDestination
    data object Subs : TvDestination
    data object You : TvDestination
    data class Settings(val category: String? = null) : TvDestination
    data object Account : TvDestination
    data class Channel(val url: String, val name: String? = null) : TvDestination
    data class Playlist(val url: String) : TvDestination
    data class LocalPlaylist(val id: Long) : TvDestination
    data class Shorts(val videos: List<VideoItem>, val index: Int) : TvDestination
}

/** ytm-rs logo tile: black rounded box filled with the launcher foreground. */
@Composable
private fun TvLogoTile(size: androidx.compose.ui.unit.Dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size / 4f)).background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(com.valortube.android.R.mipmap.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private fun TvDestination.stateKey(): String = when (this) {
    TvDestination.Home -> "home"
    is TvDestination.Search -> "search:${query.orEmpty()}"
    TvDestination.Subs -> "subs"
    TvDestination.You -> "you"
    is TvDestination.Settings -> "settings:${category.orEmpty()}"
    TvDestination.Account -> "account"
    is TvDestination.Channel -> "channel:$url"
    is TvDestination.Playlist -> "playlist:$url"
    is TvDestination.LocalPlaylist -> "local:$id"
    is TvDestination.Shorts -> "shorts"
}

private fun TvDestination.drawerLabel(): String = when (this) {
    TvDestination.Home -> "Home"
    is TvDestination.Search -> "Search"
    TvDestination.Subs -> "Subscriptions"
    TvDestination.You -> "You"
    is TvDestination.Settings -> "Settings"
    TvDestination.Account -> "Account"
    else -> "Home"
}

private fun TvDestination.landingKey(): String? = when (this) {
    TvDestination.Home -> "home:first"
    is TvDestination.Search -> "search:field"
    TvDestination.Subs -> "subs:first"
    TvDestination.You -> "you:first"
    is TvDestination.Settings -> if (category == null) "settings:root:first" else "settings:cat:$category:first"
    TvDestination.Account -> "account:primary"
    is TvDestination.Channel -> "channel:subscribe"
    is TvDestination.Playlist, is TvDestination.LocalPlaylist -> "playlist:play"
    else -> null
}

/**
 * Google TV shell: non-focusable collapsed icon rail + overlay drawer
 * panel (slides by offset like ytm-rs, so browse content never relayouts),
 * focus-memory landing/restore, splash, account pill, and a destination
 * back stack. Back on Home or Left at the browse edge opens the drawer;
 * focus stays trapped inside the drawer until Right closes it; a second
 * Back while the drawer is open opens an exit confirmation dialog.
 */
@Composable
fun TvApp(
    container: AppContainer,
    hooks: ActivityHooks,
    links: Flow<String>,
    openPlayer: Flow<Unit> = emptyFlow(),
    openDownloads: Flow<Unit> = emptyFlow(),
    onExit: (() -> Unit)? = null,
) {
    val settings by container.settings.settings.collectAsState()
    val playerState by container.player.state.collectAsState()
    val account by container.account.account.collectAsState(initial = null)
    val preview = rememberTvPreviewHolder()
    val context = LocalContext.current
    val memory = remember { TvFocusMemory() }

    var route by remember { mutableStateOf<TvDestination>(TvDestination.Home) }
    val backStack = remember { mutableStateListOf<TvDestination>() }
    var watchVideo by remember { mutableStateOf<VideoItem?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    var shortsCache by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var splash by remember { mutableStateOf(true) }
    var drawerOpen by remember { mutableStateOf(false) }
    var drawerPanelMounted by remember { mutableStateOf(false) }
    var exitDialogOpen by remember { mutableStateOf(false) }
    val saveableHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var drawerRestore by remember { mutableStateOf(true) }
    val drawerProgress = remember { Animatable(0f) }

    fun nav(dest: TvDestination) {
        if (dest == route) return
        backStack.add(route)
        route = dest
    }
    fun pop(): Boolean {
        if (backStack.isNotEmpty()) {
            route = backStack.removeAt(backStack.lastIndex)
            return true
        }
        if (route != TvDestination.Home) {
            route = TvDestination.Home
            return true
        }
        return false
    }
    fun closeWatch() {
        watchVideo = null
        container.player.stop()
    }

    val actionsScope = androidx.compose.runtime.rememberCoroutineScope()
    val actions = remember(container) {
        object : AppActions {
            override fun playVideo(video: VideoItem, queue: List<VideoItem>?, queueTitle: String?, startMs: Long?) {
                container.player.play(video, queue, queueTitle, startMs)
                watchVideo = video
            }
            override fun playOffline(video: VideoItem, uri: android.net.Uri) {
                container.player.playOffline(video, uri)
                watchVideo = video
            }
            override fun openShort(video: VideoItem, list: List<VideoItem>) {
                val shorts = list.filter { it.isShort }.ifEmpty { listOf(video) }
                shortsCache = shorts
                nav(TvDestination.Shorts(shorts, shorts.indexOfFirst { it.id == video.id }.coerceAtLeast(0)))
            }
            override fun openChannel(url: String, name: String?) { nav(TvDestination.Channel(url, name)) }
            override fun openPlaylist(url: String) { nav(TvDestination.Playlist(url)) }
            override fun openLocalPlaylist(id: Long) { nav(TvDestination.LocalPlaylist(id)) }
            override fun openSearch(query: String?) { nav(TvDestination.Search(query)) }
            override fun openSettings(category: String?) { nav(TvDestination.Settings(category)) }
            override fun openHistory() { nav(TvDestination.You) }
            override fun openAccount() { nav(TvDestination.Account) }
            override fun openDownloads() { nav(TvDestination.You) }
            override fun openSubscriptionsManager() { nav(TvDestination.Subs) }
            override fun showVideoMenu(video: VideoItem, playlistId: Long?, fromHistory: Boolean) {
                toast = video.title
            }
            override fun share(title: String, url: String) {
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), "Share"))
            }
            override fun openUrl(url: String) { toast = url }
            override fun toast(message: String, actionLabel: String?, action: (() -> Unit)?) { toast = message }
            override fun back() { if (!pop()) closeWatch() }
            override fun handleLink(url: String): Boolean {
                if (!Regex("(youtube\\.com|youtu\\.be|youtube-nocookie\\.com)", RegexOption.IGNORE_CASE).containsMatchIn(url)) return false
                actionsScope.launch {
                    when (val r = container.youtube.resolveLink(url)) {
                        is com.valortube.android.data.ResolvedLink.Video -> playVideo(VideoItem(r.id, ""), null, null, r.startSec * 1000)
                        is com.valortube.android.data.ResolvedLink.Channel -> nav(TvDestination.Channel(r.url, null))
                        is com.valortube.android.data.ResolvedLink.Playlist -> nav(TvDestination.Playlist(r.url))
                        null -> toast = url
                    }
                }
                return true
            }
        }
    }

    LaunchedEffect(Unit) {
        delay(850)
        splash = false
    }
    LaunchedEffect(links) {
        links.collect { actions.handleLink(it) }
    }
    LaunchedEffect(openPlayer) {
        openPlayer.collect { container.player.state.value.current?.let { watchVideo = it } }
    }
    LaunchedEffect(openDownloads) {
        openDownloads.collect { nav(TvDestination.You) }
    }
    LaunchedEffect(playerState.current) {
        if (playerState.current != null) hooks.ensureMediaSession()
    }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(3_500)
            toast = null
        }
    }
    LaunchedEffect(drawerOpen) {
        if (drawerOpen) {
            drawerPanelMounted = true
            launch { drawerProgress.animateTo(1f, tween(180, easing = FastOutSlowInEasing)) }
            delay(50)
            repeat(10) {
                if (memory.request("drawer:${route.drawerLabel()}") || memory.request("drawer:Home")) {
                    return@LaunchedEffect
                }
                delay(40)
            }
        } else {
            drawerProgress.animateTo(0f, tween(160, easing = FastOutSlowInEasing))
            drawerPanelMounted = false
            if (drawerRestore && watchVideo == null && !exitDialogOpen) {
                delay(80)
                if (!memory.request(memory.lastKey)) {
                    memory.request(route.landingKey())
                }
            }
        }
    }
    var wasExitDialogOpen by remember { mutableStateOf(false) }
    LaunchedEffect(exitDialogOpen) {
        if (wasExitDialogOpen && !exitDialogOpen && drawerOpen) {
            delay(50)
            if (!memory.request("drawer:${route.drawerLabel()}")) {
                memory.request("drawer:Home")
            }
        }
        wasExitDialogOpen = exitDialogOpen
    }
    LaunchedEffect(route, watchVideo, drawerOpen) {
        if (watchVideo != null || drawerOpen) return@LaunchedEffect
        val previous = memory.lastKey
        // Shelves load async; retry the remembered/landing item for a few seconds.
        repeat(12) { attempt ->
            delay(if (attempt == 0) 60L else 300L)
            if (drawerOpen || watchVideo != null) return@LaunchedEffect
            if (memory.lastKey != previous && memory.lastKey != null) return@LaunchedEffect
            if (memory.request(previous) || memory.request(route.landingKey())) return@LaunchedEffect
        }
    }

    BackHandler(enabled = watchVideo == null) {
        when {
            exitDialogOpen -> exitDialogOpen = false
            drawerOpen -> exitDialogOpen = true
            backStack.isNotEmpty() || route != TvDestination.Home -> pop()
            else -> {
                drawerRestore = true
                drawerOpen = true
            }
        }
    }

    CompositionLocalProvider(
        LocalTvFocusMemory provides memory,
        LocalBringIntoViewSpec provides TvBringIntoViewSpec,
        LocalFormFactor provides FormFactor.Tv,
        LocalContainer provides container,
        LocalSettings provides settings,
        LocalActions provides actions,
    ) {
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    if (exitDialogOpen) return@onPreviewKeyEvent false
                    if (event.key == Key.Menu) {
                        drawerRestore = true
                        drawerOpen = !drawerOpen
                        true
                    } else false
                }
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    // Bottom-up so horizontal shelves/chips/search consume Left first;
                    // only open the drawer when focus hits the left edge of browse.
                    if (event.key == Key.DirectionLeft && watchVideo == null && !drawerOpen && !exitDialogOpen && route !is TvDestination.Shorts) {
                        if (memory.shouldBlockEdgeLeft(event.nativeKeyEvent.repeatCount, event.nativeKeyEvent.eventTime)) {
                            return@onKeyEvent true
                        }
                        drawerRestore = true
                        drawerOpen = true
                        true
                    } else false
                },
        ) {
            Row(Modifier.fillMaxSize()) {
                TvRail(current = route)
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .padding(start = 32.dp, end = 48.dp, top = 27.dp, bottom = 27.dp),
                ) {
                    // Per-destination saveable state (scroll positions survive
                    // navigating away and back, like ytm-rs's holder).
                    saveableHolder.SaveableStateProvider(route.stateKey()) {
                    when (val dest = route) {
                        TvDestination.Home -> TvHome(
                            container = container,
                            preview = preview,
                            onPlay = { v, q -> actions.playVideo(v, q) },
                            onOpenShorts = { list, i ->
                                shortsCache = list
                                nav(TvDestination.Shorts(list, i))
                            },
                            onOpenChannel = { u, n -> nav(TvDestination.Channel(u, n)) },
                        )
                        is TvDestination.Search -> TvSearch(
                            container = container,
                            preview = preview,
                            initialQuery = dest.query,
                            onPlay = { v, q -> actions.playVideo(v, q) },
                            onOpenChannel = { u, n -> nav(TvDestination.Channel(u, n)) },
                            onOpenPlaylist = { nav(TvDestination.Playlist(it)) },
                            onOpenDrawer = {
                                drawerRestore = true
                                drawerOpen = true
                            },
                        )
                        TvDestination.Subs -> TvSubscriptionsPage(
                            container = container,
                            preview = preview,
                            onPlay = { v, q -> actions.playVideo(v, q) },
                            onOpenChannel = { u, n -> nav(TvDestination.Channel(u, n)) },
                        )
                        TvDestination.You -> TvYouPage(
                            container = container,
                            preview = preview,
                            onPlay = { v, q -> actions.playVideo(v, q) },
                            onPlayOffline = { v, uri -> actions.playOffline(v, uri) },
                            onOpenChannel = { u, n -> nav(TvDestination.Channel(u, n)) },
                            onOpenLocalPlaylist = { nav(TvDestination.LocalPlaylist(it)) },
                            onOpenAccount = { nav(TvDestination.Account) },
                            onOpenSettings = { nav(TvDestination.Settings()) },
                        )
                        is TvDestination.Settings -> Box(Modifier.widthIn(max = 1040.dp).fillMaxSize()) {
                            SettingsScreen(dest.category)
                        }
                        TvDestination.Account -> TvAccountPage(container) { toast = it }
                        is TvDestination.Channel -> TvChannelPage(
                            container = container,
                            url = dest.url,
                            preview = preview,
                            onPlay = { v, q -> actions.playVideo(v, q) },
                            onOpenChannel = { u, n -> nav(TvDestination.Channel(u, n)) },
                            onOpenPlaylist = { nav(TvDestination.Playlist(it)) },
                            onToast = { toast = it },
                        )
                        is TvDestination.Playlist -> TvPlaylistPage(
                            container = container,
                            url = dest.url,
                            onPlay = { v, q -> actions.playVideo(v, q) },
                            onOpenChannel = { u, n -> nav(TvDestination.Channel(u, n)) },
                            onToast = { toast = it },
                        )
                        is TvDestination.LocalPlaylist -> TvLocalPlaylistPage(
                            container = container,
                            id = dest.id,
                            onPlay = { v, q -> actions.playVideo(v, q) },
                        )
                        is TvDestination.Shorts -> TvShortsViewer(
                            container = container,
                            videos = dest.videos,
                            startIndex = dest.index,
                            onClose = { pop() },
                            onOpenChannel = { u, n ->
                                pop()
                                nav(TvDestination.Channel(u, n))
                            },
                            onToast = { toast = it },
                        )
                    }
                    }
                }
            }

            // Account pill, top-right (YouTube TV header pattern). Shown on
            // Home and Subscriptions so it never overlaps Search preview or subpages.
            if (watchVideo == null && (route == TvDestination.Home || route == TvDestination.Subs)) {
                var pillFocused by remember { mutableStateOf(false) }
                Box(
                    Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = 48.dp)
                        .size(52.dp).clip(CircleShape)
                        .onFocusChanged { pillFocused = it.isFocused }
                        .background(if (pillFocused) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceVariant)
                        .border(2.dp, if (pillFocused) StreamTubeTheme.extra.brand else Color.Transparent, CircleShape)
                        .focusable()
                        .tvActivateOnCenter { nav(TvDestination.Account) }
                        .clickable { nav(TvDestination.Account) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (account?.avatar.isNullOrBlank()) {
                        Icon(Icons.Outlined.Person, contentDescription = "Account", Modifier.size(28.dp))
                    } else {
                        AsyncImage(
                            model = account!!.avatar, contentDescription = "Account",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        )
                    }
                }
            }

            if (drawerPanelMounted) {
                Box(
                    Modifier.fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f * drawerProgress.value)),
                )
                TvDrawerPanel(
                    progress = drawerProgress,
                    current = route,
                    accountName = account?.name,
                    accountAvatar = account?.avatar,
                    onSelect = { dest ->
                        drawerRestore = true
                        drawerOpen = false
                        nav(dest)
                    },
                    onCloseToMain = {
                        drawerRestore = true
                        drawerOpen = false
                    },
                )
            }

            if (exitDialogOpen) {
                TvExitConfirmDialog(
                    onConfirm = {
                        exitDialogOpen = false
                        onExit?.invoke() ?: (context as? android.app.Activity)?.finish()
                    },
                    onDismiss = { exitDialogOpen = false },
                )
            }

            watchVideo?.let { video ->
                TvPlayer(
                    container = container,
                    video = video,
                    onClose = { closeWatch() },
                    onOpenChannel = { u, n ->
                        closeWatch()
                        nav(TvDestination.Channel(u, n))
                    },
                    onPlay = { v, q ->
                        container.player.play(v, q)
                        watchVideo = v
                    },
                    onToast = { toast = it },
                )
            }

            AnimatedVisibility(
                visible = splash,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        TvLogoTile(104.dp)
                        Spacer(Modifier.height(22.dp))
                        Text(
                            buildAnnotatedString {
                                withStyle(androidx.compose.ui.text.SpanStyle(color = MaterialTheme.colorScheme.onBackground)) { append("Valor") }
                                withStyle(androidx.compose.ui.text.SpanStyle(color = StreamTubeTheme.extra.brand)) { append(" Tube") }
                            },
                            fontSize = 42.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp,
                        )
                    }
                }
            }

            toast?.let { msg ->
                Box(
                    Modifier.align(Alignment.BottomStart).padding(start = 124.dp, bottom = 36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.inverseSurface)
                        .padding(horizontal = 20.dp, vertical = 13.dp),
                ) {
                    Text(msg, fontSize = 18.sp, color = MaterialTheme.colorScheme.inverseOnSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private data class TvRailEntry(val dest: TvDestination, val label: String, val icon: ImageVector)

@Composable
private fun TvRail(current: TvDestination) {
    val entries = listOf(
        TvRailEntry(TvDestination.Home, "Home", Icons.Outlined.Home),
        TvRailEntry(TvDestination.Search(), "Search", Icons.Outlined.Search),
        TvRailEntry(TvDestination.Subs, "Subs", Icons.Outlined.Subscriptions),
        TvRailEntry(TvDestination.You, "You", Icons.Outlined.Person),
    )
    Column(
        Modifier.width(72.dp).fillMaxHeight().padding(top = 27.dp, bottom = 27.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        entries.forEach { entry ->
            TvRailItem(
                entry = entry,
                selected = entry.dest::class == current::class,
            )
            Spacer(Modifier.height(10.dp))
        }
        Spacer(Modifier.weight(1f))
        TvRailItem(
            entry = TvRailEntry(TvDestination.Settings(), "Settings", Icons.Outlined.Settings),
            selected = current is TvDestination.Settings,
        )
    }
}

@Composable
private fun TvRailItem(
    entry: TvRailEntry,
    selected: Boolean,
) {
    Box(
        Modifier.size(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                Modifier.align(Alignment.CenterStart).padding(start = 0.dp)
                    .width(3.dp).height(20.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(StreamTubeTheme.extra.brand),
            )
        }
        Icon(
            entry.icon,
            contentDescription = null,
            Modifier.size(26.dp),
            tint = if (selected) StreamTubeTheme.extra.brand else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Expanded drawer: composed at final size and slid by layout offset, so
 * opening it never relayouts the browse content underneath (ytm-rs's
 * Chromecast perf lesson). Up/Down/Left stay trapped inside the drawer;
 * only Right closes the drawer and returns focus to the main page.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun TvDrawerPanel(
    progress: Animatable<Float, *>,
    current: TvDestination,
    accountName: String?,
    accountAvatar: String?,
    onSelect: (TvDestination) -> Unit,
    onCloseToMain: () -> Unit,
) {
    val entries = listOf(
        TvRailEntry(TvDestination.Home, "Home", Icons.Outlined.Home),
        TvRailEntry(TvDestination.Search(), "Search", Icons.Outlined.Search),
        TvRailEntry(TvDestination.Subs, "Subscriptions", Icons.Outlined.Subscriptions),
        TvRailEntry(TvDestination.You, "You", Icons.Outlined.Person),
        TvRailEntry(TvDestination.Settings(), "Settings", Icons.Outlined.Settings),
    )
    val itemFocusers = entries.map { tvFocusKey("drawer:${it.label}") } + tvFocusKey("drawer:Account")

    fun Modifier.drawerItemKeys(index: Int): Modifier = this
        .onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (e.key) {
                Key.DirectionUp -> {
                    if (index > 0) runCatching { itemFocusers[index - 1].requestFocus() }
                    true
                }
                Key.DirectionDown -> {
                    if (index < itemFocusers.lastIndex) runCatching { itemFocusers[index + 1].requestFocus() }
                    true
                }
                Key.DirectionLeft -> true
                Key.DirectionRight -> {
                    onCloseToMain()
                    true
                }
                else -> false
            }
        }
        .focusProperties {
            up = if (index > 0) itemFocusers[index - 1] else FocusRequester.Cancel
            down = if (index < itemFocusers.lastIndex) itemFocusers[index + 1] else FocusRequester.Cancel
            left = FocusRequester.Cancel
            right = FocusRequester.Cancel
        }

    Box(
        Modifier.fillMaxHeight().width(300.dp)
            // Read here, not in TvApp, so only the panel recomposes per frame.
            .offset(x = (-300 * (1f - progress.value)).dp)
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp, vertical = 27.dp),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.padding(start = 16.dp, bottom = 26.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvLogoTile(36.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    buildAnnotatedString {
                        withStyle(androidx.compose.ui.text.SpanStyle(color = MaterialTheme.colorScheme.onSurface)) { append("Valor") }
                        withStyle(androidx.compose.ui.text.SpanStyle(color = StreamTubeTheme.extra.brand)) { append(" Tube") }
                    },
                    fontSize = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp,
                )
            }
            entries.forEachIndexed { index, entry ->
                var focused by remember { mutableStateOf(false) }
                val selected = entry.dest::class == current::class
                Row(
                    Modifier.fillMaxWidth().height(62.dp)
                        .focusRequester(itemFocusers[index])
                        .drawerItemKeys(index)
                        .onFocusChanged { focused = it.isFocused || it.hasFocus }
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            when {
                                focused -> MaterialTheme.colorScheme.surfaceContainerHigh
                                selected -> MaterialTheme.colorScheme.surfaceVariant
                                else -> Color.Transparent
                            },
                        )
                        .border(
                            width = if (focused) 2.dp else 0.dp,
                            color = if (focused) StreamTubeTheme.extra.brand else Color.Transparent,
                            shape = RoundedCornerShape(14.dp),
                        )
                        .focusable()
                        .tvActivateOnCenter { onSelect(entry.dest) }
                        .clickable { onSelect(entry.dest) }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        entry.icon, contentDescription = entry.label,
                        Modifier.size(27.dp),
                        tint = if (selected || focused) StreamTubeTheme.extra.brand else MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.width(18.dp))
                    Text(
                        entry.label, fontSize = 20.sp, maxLines = 1,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.weight(1f))
            val accountIndex = entries.size
            var accountFocused by remember { mutableStateOf(false) }
            val accountSelected = current == TvDestination.Account
            Row(
                Modifier.fillMaxWidth().height(62.dp)
                    .focusRequester(itemFocusers[accountIndex])
                    .drawerItemKeys(accountIndex)
                    .onFocusChanged { accountFocused = it.isFocused || it.hasFocus }
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        when {
                            accountFocused -> MaterialTheme.colorScheme.surfaceContainerHigh
                            accountSelected -> MaterialTheme.colorScheme.surfaceVariant
                            else -> Color.Transparent
                        },
                    )
                    .border(
                        width = if (accountFocused) 2.dp else 0.dp,
                        color = if (accountFocused) StreamTubeTheme.extra.brand else Color.Transparent,
                        shape = RoundedCornerShape(14.dp),
                    )
                    .focusable()
                    .tvActivateOnCenter { onSelect(TvDestination.Account) }
                    .clickable { onSelect(TvDestination.Account) }
                    .padding(horizontal = 16.dp)
                    .semantics { contentDescription = "Account" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AsyncImage(
                    model = accountAvatar, contentDescription = null,
                    modifier = Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Spacer(Modifier.width(16.dp))
                Text(
                    accountName ?: "Sign in",
                    fontSize = 19.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                "Right to return • Back to exit",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp),
            )
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun TvExitConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val exitFocus = remember { FocusRequester() }
    val cancelFocus = remember { FocusRequester() }
    var exitFocused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        repeat(10) {
            if (exitFocused) return@LaunchedEffect
            runCatching { exitFocus.requestFocus() }
            delay(40)
        }
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.width(420.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                .padding(28.dp),
        ) {
            Text("Exit Valor Tube?", fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Text(
                "Do you want to close the app?",
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.End),
            ) {
                Box(
                    Modifier
                        .focusRequester(exitFocus)
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                Key.DirectionRight -> { runCatching { cancelFocus.requestFocus() }; true }
                                Key.DirectionLeft, Key.DirectionUp, Key.DirectionDown -> true
                                else -> false
                            }
                        }
                        .focusProperties {
                            right = cancelFocus
                            left = FocusRequester.Cancel
                            up = FocusRequester.Cancel
                            down = FocusRequester.Cancel
                        }
                        .onFocusChanged { exitFocused = it.isFocused || it.hasFocus }
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (exitFocused) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.surfaceVariant)
                        .border(if (exitFocused) 2.dp else 0.dp, Color.White, RoundedCornerShape(24.dp))
                        .tvActivateOnCenter(onConfirm)
                        .focusable()
                        .focusProperties { canFocus = false }
                        .clickable(onClick = onConfirm),
                ) {
                    Text(
                        "Exit",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (exitFocused) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 11.dp),
                    )
                }

                var cancelFocused by remember { mutableStateOf(false) }
                Box(
                    Modifier
                        .focusRequester(cancelFocus)
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                Key.DirectionLeft -> { runCatching { exitFocus.requestFocus() }; true }
                                Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> true
                                else -> false
                            }
                        }
                        .focusProperties {
                            left = exitFocus
                            right = FocusRequester.Cancel
                            up = FocusRequester.Cancel
                            down = FocusRequester.Cancel
                        }
                        .onFocusChanged { cancelFocused = it.isFocused || it.hasFocus }
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (cancelFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                        .border(if (cancelFocused) 2.dp else 0.dp, Color.White, RoundedCornerShape(24.dp))
                        .tvActivateOnCenter(onDismiss)
                        .focusable()
                        .focusProperties { canFocus = false }
                        .clickable(onClick = onDismiss),
                ) {
                    Text(
                        "Cancel",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (cancelFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 11.dp),
                    )
                }
            }
        }
    }
}
