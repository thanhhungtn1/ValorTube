package com.valortube.android.ui

import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import com.valortube.android.R
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import com.valortube.android.ui.components.pressScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.valortube.android.AppContainer
import com.valortube.android.data.ResolvedLink
import com.valortube.android.data.location.DeviceRegion
import com.valortube.android.data.prefs.K
import com.valortube.android.data.model.VideoItem
import com.valortube.android.player.PlayerEvent
import com.valortube.android.ui.components.DownloadDialog
import com.valortube.android.ui.components.SaveToPlaylistSheet
import com.valortube.android.ui.components.VideoMenuSheet
import com.valortube.android.ui.icons.AppIcons
import com.valortube.android.ui.screens.channel.ChannelScreen
import com.valortube.android.ui.screens.downloads.DownloadsScreen
import com.valortube.android.ui.screens.home.HomeScreen
import com.valortube.android.ui.screens.library.ChannelsScreen
import com.valortube.android.ui.screens.library.HistoryScreen
import com.valortube.android.ui.screens.library.LibraryScreen
import com.valortube.android.ui.screens.library.LocalPlaylistScreen
import com.valortube.android.ui.screens.playlist.PlaylistScreen
import com.valortube.android.ui.screens.search.SearchScreen
import com.valortube.android.ui.screens.settings.SettingsScreen
import com.valortube.android.ui.screens.shorts.ShortsScreen
import com.valortube.android.ui.screens.subscriptions.SubscriptionsScreen
import com.valortube.android.ui.screens.watch.PlayerSheet
import com.valortube.android.ui.screens.watch.PlayerSheetState
import com.valortube.android.ui.screens.watch.VideoSurface
import com.valortube.android.ui.theme.OverVideoTheme
import com.valortube.android.ui.theme.StatusBarOverVideo
import com.valortube.android.ui.theme.StreamTubeTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.valortube.android.ui.focusRing
import com.valortube.android.ui.theme.OverVideoTheme

/** What the activity does for the UI: fullscreen, picture-in-picture, the media session. */
interface ActivityHooks {
    val isInPictureInPicture: Boolean
    fun setFullscreen(on: Boolean, portraitVideo: Boolean)
    fun ensureMediaSession()
    fun setPipSourceRect(rect: android.graphics.Rect?) {}
    fun onFormFactorChanged(formFactor: FormFactor) {}
    /** Emits when the device is turned upright during landscape fullscreen (#488). */
    val exitFullscreen: kotlinx.coroutines.flow.Flow<Unit> get() = kotlinx.coroutines.flow.emptyFlow()
}

private data class MenuTarget(val video: VideoItem, val playlistId: Long?, val fromHistory: Boolean)

data class ShortsSession(val list: List<VideoItem>, val start: Int)

private data class Tab(val route: Any, @param:StringRes val label: Int, val icon: ImageVector, val iconSelected: ImageVector)

@Composable
fun StreamTubeRoot(container: AppContainer, hooks: ActivityHooks, links: Flow<String>, openPlayer: Flow<Unit>, openDownloads: Flow<Unit>) {
    val settings by container.settings.settings.collectAsState()
    // Artwork supplies the ambient backdrop glow and player wash, never the
    // whole theme accent: bright thumbnails must not recolor buttons or focus.
    val currentThumb by remember(container.player) {
        container.player.state.map { it.current?.thumbnail }.distinctUntilChanged()
    }.collectAsState(initial = null)
    val artworkColors = com.valortube.android.ui.components.rememberArtworkColors(currentThumb)
    StreamTubeTheme(settings) {
        // One APK, three shells (ytm-rs workflow): TV gets its own remote-first
        // root; car boxes get the dedicated car shell; phones this root.
        val formFactor = rememberFormFactor(settings.formFactorOverride)
        LaunchedEffect(formFactor) { hooks.onFormFactorChanged(formFactor) }
        // Region ▸ Automatic reads the device's current country; ask once
        // (fine+coarse: coarse-only grants get no fix on some old Androids,
        // and Android 12+ still offers "approximate" in the dialog), here so
        // phone/TV/car all share it.
        val rootContext = LocalContext.current
        val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            if (granted.values.any { it }) container.refreshDeviceRegion()
        }
        LaunchedEffect(settings.region, settings.locationAsked) {
            if (settings.region.isBlank() && !settings.locationAsked && !DeviceRegion.hasPermission(rootContext)) {
                container.settings.set(K.locationAsked, true)
                locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
        }
        CompositionLocalProvider(LocalFormFactor provides formFactor, LocalAmbientColors provides artworkColors) {
        com.valortube.android.ui.components.UpdateHost(container, hooks)
        if (formFactor == FormFactor.Tv) {
            com.valortube.android.ui.tv.TvApp(container, hooks, links, openPlayer, openDownloads)
            return@CompositionLocalProvider
        }
        if (formFactor == FormFactor.CarBox) {
            com.valortube.android.ui.car.CarBoxApp(container, hooks, links, openPlayer, openDownloads)
            return@CompositionLocalProvider
        }
        val context = LocalContext.current
        val nav = rememberNavController()
                val sheet = remember { PlayerSheetState() }
        val snackbar = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        var menuFor by remember { mutableStateOf<MenuTarget?>(null) }
        var saveFor by remember { mutableStateOf<VideoItem?>(null) }
        var downloadFor by remember { mutableStateOf<VideoItem?>(null) }
        var shortsSession by remember { mutableStateOf<ShortsSession?>(null) }
        val reselect = remember { kotlinx.coroutines.flow.MutableSharedFlow<Any>(extraBufferCapacity = 4) }
        var activeTab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
        val manager = container.player
        val playerState by manager.state.collectAsState()

        val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

        val actions = remember(nav, focusManager, keyboard) {
            fun dismissKeyboard() {
                focusManager.clearFocus()
                keyboard?.hide()
            }
            object : AppActions {
                override fun playVideo(video: VideoItem, queue: List<VideoItem>?, queueTitle: String?, startMs: Long?) {
                    dismissKeyboard()
                    manager.play(video, queue, queueTitle, startMs)
                    sheet.panel = null
                    scope.launch { sheet.expand() }
                }
                override fun playOffline(video: VideoItem, uri: android.net.Uri) {
                    dismissKeyboard()
                    manager.playOffline(video, uri)
                    sheet.panel = null
                    scope.launch { sheet.expand() }
                }
                override fun openShort(video: VideoItem, list: List<VideoItem>) {
                    dismissKeyboard()
                    val shorts = list.filter { it.isShort }.ifEmpty { listOf(video) }
                    shortsSession = ShortsSession(shorts, shorts.indexOfFirst { it.id == video.id }.coerceAtLeast(0))
                    collapsePlayer()
                    nav.navigate(ShortsViewerRoute)
                }
                override fun openChannel(url: String, name: String?) { dismissKeyboard(); collapsePlayer(); nav.navigate(ChannelRoute(url, name)) }
                override fun openPlaylist(url: String) { dismissKeyboard(); collapsePlayer(); nav.navigate(PlaylistRoute(url)) }
                override fun openLocalPlaylist(id: Long) { dismissKeyboard(); collapsePlayer(); nav.navigate(LocalPlaylistRoute(id)) }
                override fun openWatchLater() { dismissKeyboard(); collapsePlayer(); nav.navigate(WatchLaterRoute) }
                override fun openSearch(query: String?) { collapsePlayer(); nav.navigate(SearchRoute(query)) }
                override fun openSettings(category: String?) { dismissKeyboard(); collapsePlayer(); nav.navigate(SettingsRoute(category)) }
                override fun openHistory() { dismissKeyboard(); nav.navigate(HistoryRoute) }
                override fun openAccount() { dismissKeyboard(); collapsePlayer(); nav.navigate(AccountRoute) { launchSingleTop = true } }
                override fun openDownloads() { dismissKeyboard(); collapsePlayer(); nav.navigate(DownloadsRoute) }
                override fun openSubscriptionsManager() { dismissKeyboard(); nav.navigate(ChannelsRoute) }
                override fun showVideoMenu(video: VideoItem, playlistId: Long?, fromHistory: Boolean) { dismissKeyboard(); menuFor = MenuTarget(video, playlistId, fromHistory) }
                override fun share(title: String, url: String) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url).putExtra(Intent.EXTRA_SUBJECT, title)
                    context.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                override fun openUrl(url: String) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
                override fun toast(message: String, actionLabel: String?, action: (() -> Unit)?) {
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        val r = snackbar.showSnackbar(message, actionLabel, duration = SnackbarDuration.Short)
                        if (r == SnackbarResult.ActionPerformed) action?.invoke()
                    }
                }
                override fun back() { nav.popBackStack() }
                override fun handleLink(url: String): Boolean {
                    if (!Regex("(youtube\\.com|youtu\\.be|youtube-nocookie\\.com)", RegexOption.IGNORE_CASE).containsMatchIn(url)) return false
                    scope.launch {
                        when (val r = container.youtube.resolveLink(url)) {
                            is ResolvedLink.Video -> playVideo(VideoItem(r.id, ""), startMs = r.startSec * 1000)
                            is ResolvedLink.Channel -> openChannel(r.url)
                            is ResolvedLink.Playlist -> if (com.valortube.android.ui.screens.library.isWatchLaterPlaylistUrl(r.url)) openWatchLater() else openPlaylist(r.url)
                            null -> openInBrowser(url)
                        }
                    }
                    return true
                }
                /**
                 * For YouTube links the app has no page for. A plain VIEW intent could come straight back
                 * here, over and over, when this app is the one that opens YouTube links.
                 */
                private fun openInBrowser(url: String) {
                    val uri = android.net.Uri.parse(url.trim())
                    if (uri.scheme?.lowercase() !in setOf("http", "https")) return openSearch(url)
                    val browser = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)
                        .setData(uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(browser) }.onFailure { toast("Couldn't open this link") }
                }
                private fun collapsePlayer() {
                    if (sheet.progress.value > 0.5f && manager.state.value.current != null) scope.launch { sheet.collapse() }
                }
            }
        }

        LaunchedEffect(Unit) { links.collect { if (!actions.handleLink(it)) actions.openSearch(it) } }
        LaunchedEffect(Unit) { openPlayer.collect { if (manager.state.value.current != null) if (sheet.progress.value < 0.5f) sheet.expandToFullscreen() else sheet.expand() } }
        LaunchedEffect(Unit) { openDownloads.collect { actions.openDownloads() } }
        LaunchedEffect(Unit) { container.accountSync.results.collect { actions.toast(it.summary()) } }
        LaunchedEffect(Unit) {
            manager.events.collect { e ->
                when (e) {
                    is PlayerEvent.Skipped -> actions.toast("Skipped ${e.segment.category.label.lowercase()}", "Undo") { manager.undoSkip(e) }
                    is PlayerEvent.Message -> actions.toast(e.text)
                }
            }
        }
        val hasPlayer = playerState.current != null
        LaunchedEffect(hasPlayer) {
            if (hasPlayer) {
                hooks.ensureMediaSession()
                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            } else {
                sheet.fullscreen = false
                sheet.progress.snapTo(1f)
            }
        }
        // Fullscreen follows the sheet; rotating to landscape opens it (Settings â€º Player).
        val portraitVideo = playerState.aspectRatio < 0.95f
        LaunchedEffect(sheet.fullscreen, portraitVideo) { hooks.setFullscreen(sheet.fullscreen, portraitVideo) }
        val orientation = LocalConfiguration.current.orientation
        var autoFullscreen by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { hooks.exitFullscreen.collect { if (sheet.fullscreen) { sheet.fullscreen = false; autoFullscreen = false } } }
        LaunchedEffect(orientation, hasPlayer) {
            if (orientation == Configuration.ORIENTATION_LANDSCAPE && hasPlayer && sheet.progress.value > 0.5f && settings.rotateToFullscreen && !sheet.fullscreen) {
                sheet.fullscreen = true; autoFullscreen = true
            } else if (orientation == Configuration.ORIENTATION_PORTRAIT && sheet.fullscreen && autoFullscreen && !portraitVideo) {
                sheet.fullscreen = false; autoFullscreen = false
            }
        }

        CompositionLocalProvider(LocalContainer provides container, LocalSettings provides settings, LocalActions provides actions, LocalTabReselect provides reselect) {
            if (hooks.isInPictureInPicture && hasPlayer) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    VideoSurface(manager.player, Modifier.fillMaxSize(), captionScale = settings.captionScale * 0.8f, captionBackground = settings.captionBackground, captionAlign = settings.captionAlign)
                }
                return@CompositionLocalProvider
            }
            val backStack by nav.currentBackStackEntryAsState()
            val dest = backStack?.destination
            val showBottomBar = dest != null && !(dest.hasRoute<SearchRoute>() || dest.hasRoute<SettingsRoute>() || dest.hasRoute<ShortsViewerRoute>() || (settings.shortsFullscreen && dest.hasRoute<ShortsRoute>()) || dest.hasRoute<WebSignInRoute>() || dest.hasRoute<AccountRoute>())
            val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val barHeight = if (showBottomBar) 76.dp + navInset else navInset
            // Shorts is dark with its bottom bar in either theme, and the open player has black behind the status bar.
            val inShorts = dest != null && (dest.hasRoute<ShortsRoute>() || dest.hasRoute<ShortsViewerRoute>())
            val playerOpen by remember { derivedStateOf { sheet.progress.value > 0.5f } }
            StatusBarOverVideo(settings, overVideo = inShorts || (hasPlayer && playerOpen), navBarToo = inShorts && !(hasPlayer && playerOpen))
            // Shorts has no mini player over it, as on YouTube. It's back on the next page.
            val minimized by remember { derivedStateOf { sheet.progress.targetValue < 0.5f && sheet.progress.value < 0.02f } }
            val showPlayer = hasPlayer && !(inShorts && minimized)
            // The floating mini player sits over the page, as on YouTube; the docked bar takes its own row.
            val miniSpace = if (showPlayer && !sheet.fullscreen && settings.miniPlayerStyle != "youtube") 64.dp else 0.dp
            val sheetExpanded by remember(hasPlayer) { derivedStateOf { hasPlayer && sheet.progress.value > 0.5f } }
            val density = LocalDensity.current

            val tabs = buildList {
                add(Tab(HomeRoute, R.string.nav_home, AppIcons.HomeOutlined, AppIcons.Home))
                if (!settings.hideShortsNavButton) add(Tab(ShortsRoute, R.string.nav_shorts, AppIcons.ShortsOutlined, AppIcons.Shorts))
                add(Tab(SubscriptionsRoute, R.string.nav_subs, AppIcons.SubsOutlined, AppIcons.Subs))
                add(Tab(LibraryRoute, R.string.nav_you, AppIcons.LibraryOutlined, AppIcons.Library))
            }
            val start: Any = remember {
                when (settings.startPage) {
                    "shorts" -> ShortsRoute
                    "subscriptions" -> SubscriptionsRoute
                    "library" -> LibraryRoute
                    else -> HomeRoute
                }
            }

            // The tab whose pages are showing: the last tab root on the way to the current page.
            LaunchedEffect(dest) {
                val d = dest ?: return@LaunchedEffect
                tabs.firstOrNull { d.hasRoute(it.route::class) }?.let { activeTab = it.route::class.qualifiedName }
            }
            val currentTab = activeTab ?: start::class.qualifiedName

            Box(Modifier.fillMaxSize()) {
                com.valortube.android.ui.components.GlassBackdrop(
                    ambientColors = artworkColors,
                    dimProvider = { if (hasPlayer) sheet.progress.value else 0f },
                    paused = sheet.fullscreen,
                    modifier = Modifier.fillMaxSize(),
                )
                NavHost(
                    navController = nav,
                    startDestination = start,
                    modifier = Modifier.fillMaxSize().padding(bottom = barHeight + miniSpace),
                    enterTransition = { pushEnter() },
                    exitTransition = { pushExit() },
                    popEnterTransition = { popEnter() },
                    popExitTransition = { popExit() },
                ) {
                    composable<HomeRoute>(enterTransition = { tabEnter() }, exitTransition = { tabExit() }, popEnterTransition = { tabEnter() }, popExitTransition = { tabExit() }) { HomeScreen() }
                    composable<ShortsRoute>(enterTransition = { tabEnter() }, exitTransition = { tabExit() }, popEnterTransition = { tabEnter() }, popExitTransition = { tabExit() }) { ShortsScreen(session = null) }
                    composable<SubscriptionsRoute>(enterTransition = { tabEnter() }, exitTransition = { tabExit() }, popEnterTransition = { tabEnter() }, popExitTransition = { tabExit() }) { SubscriptionsScreen() }
                    composable<LibraryRoute>(enterTransition = { tabEnter() }, exitTransition = { tabExit() }, popEnterTransition = { tabEnter() }, popExitTransition = { tabExit() }) { LibraryScreen() }
                    composable<SearchRoute> { SearchScreen(it.toRoute<SearchRoute>().query) }
                    composable<ChannelRoute> { val r = it.toRoute<ChannelRoute>(); ChannelScreen(r.url, r.name) }
                    composable<PlaylistRoute> { PlaylistScreen(it.toRoute<PlaylistRoute>().url) }
                    composable<LocalPlaylistRoute> { LocalPlaylistScreen(it.toRoute<LocalPlaylistRoute>().id) }
                    composable<WatchLaterRoute> { com.valortube.android.ui.screens.library.WatchLaterScreen() }
                    composable<HistoryRoute> { HistoryScreen() }
                    composable<DownloadsRoute> { DownloadsScreen() }
                    composable<ChannelsRoute> { ChannelsScreen() }
                    composable<SettingsRoute> { SettingsScreen(it.toRoute<SettingsRoute>().category) }
                    composable<ShortsViewerRoute> { ShortsScreen(session = shortsSession) }
                    composable<AccountRoute> { com.valortube.android.ui.screens.account.AccountScreen(onWebSignIn = { nav.navigate(WebSignInRoute) }) }
                    composable<WebSignInRoute>(enterTransition = { slideInVertically(tween(DURATION)) { it / 6 } + fadeIn(tween(DURATION)) }, popExitTransition = { slideOutVertically(tween(DURATION)) { it / 6 } + fadeOut(tween(DURATION / 2)) }) {
                        com.valortube.android.ui.screens.account.WebSignInScreen { message ->
                            nav.popBackStack()
                            message?.let { actions.toast(it) }
                        }
                    }
                }

                // Floating bottom navigation: 64dp bar inset by 12dp. Nearly
                // opaque warm surface so labels stay legible over bright art.
                // Slides away as the player opens.
                if (showBottomBar && !sheet.fullscreen) {
                    OverVideoTheme(settings, active = inShorts) {
                    val barHeightPx = with(density) { barHeight.toPx() }
                    Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .graphicsLayer { translationY = barHeightPx * (if (hasPlayer) sheet.progress.value else 0f) },
                    ) {
                        Row(
                            Modifier.fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                                .padding(bottom = navInset)
                                .height(64.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(20.dp)),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            tabs.forEach { t ->
                                val name = t.route::class.qualifiedName
                                val selected = currentTab == name
                                BottomItem(t, selected, settings.showNavLabels, Modifier.weight(1f)) {
                                    val onRoot = dest?.hasRoute(t.route::class) == true
                                    when {
                                        // Already on the tab's main page: scroll it to the top (or refresh), like YouTube.
                                        onRoot -> reselect.tryEmit(t.route)
                                        // Deeper inside the same tab: back to its main page.
                                        selected -> {
                                            if (!nav.popBackStack(t.route, inclusive = false)) {
                                                nav.navigate(t.route) {
                                                    popUpTo(nav.graph.findStartDestination().id)
                                                    launchSingleTop = true
                                                }
                                            }
                                        }
                                        else -> {
                                            activeTab = name
                                            nav.navigate(t.route) {
                                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }
                }

                if (showPlayer) {
                    PlayerSheet(
                        manager, sheet, bottomBarHeight = barHeight,
                        autoFullscreenOnOpen = settings.rotateToFullscreen,
                        onDownload = { playerState.current?.let { downloadFor = it } },
                        onSave = { playerState.current?.let { saveFor = it } },
                        onClosed = { hooks.setPipSourceRect(null) },
                        onPipRectChanged = { rect -> hooks.setPipSourceRect(rect) },
                    )
                }

                SnackbarHost(
                    snackbar,
                    Modifier.align(Alignment.BottomCenter).padding(bottom = if (sheetExpanded) navInset + 8.dp else barHeight + miniSpace + 8.dp),
                ) { data ->
                    Snackbar(
                        shape = RoundedCornerShape(10.dp),
                        containerColor = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        modifier = Modifier.padding(horizontal = 12.dp),
                        action = data.visuals.actionLabel?.let { label -> { TextButton(onClick = { data.performAction() }) { Text(label, color = MaterialTheme.colorScheme.secondary) } } },
                    ) { Text(data.visuals.message, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
            }

            menuFor?.let { (v, pid, fromHistory) ->
                VideoMenuSheet(v, pid, fromHistory = fromHistory, onDismiss = { menuFor = null }, onSave = { saveFor = v }, onDownload = { downloadFor = v })
            }
            saveFor?.let { v -> SaveToPlaylistSheet(v) { saveFor = null } }
            downloadFor?.let { v -> DownloadDialog(v) { downloadFor = null } }
        }
        }
    }
}

@Composable
private fun BottomItem(tab: Tab, selected: Boolean, showLabel: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    // Becoming the selected tab gives the icon a small pop, as the filled icon comes in.
    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(selected) {
        if (selected && !first) {
            pop.snapTo(0.82f)
            pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.42f, stiffness = 500f))
        }
        first = false
    }
    Column(
        modifier.fillMaxSize().focusRing().clickable(interactionSource = source, indication = androidx.compose.material3.ripple(bounded = false, radius = 32.dp), onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        val labelText = stringResource(tab.label)
        val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        androidx.compose.animation.Crossfade(selected, Modifier.pressScale(source, 0.86f).graphicsLayer { scaleX = pop.value; scaleY = pop.value }, label = "navIcon") { sel ->
            Icon(if (sel) tab.iconSelected else tab.icon, labelText, Modifier.size(if (showLabel) 24.dp else 26.dp), tint = tint)
        }
        if (showLabel) Text(
            labelText, fontSize = 10.sp, lineHeight = 14.sp, style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
            maxLines = 1,
        )
    }
}

// Material motion: fade through between tabs, shared X axis for pushed pages.
private const val DURATION = 220
private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabEnter(): EnterTransition =
    fadeIn(tween(DURATION - 70, delayMillis = 70)) + scaleIn(tween(DURATION - 70, delayMillis = 70), initialScale = 0.96f)
private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabExit(): ExitTransition = fadeOut(tween(90))
private fun AnimatedContentTransitionScope<NavBackStackEntry>.pushEnter(): EnterTransition =
    slideInHorizontally(tween(DURATION, easing = FastOutSlowInEasing)) { it / 8 } + fadeIn(tween(DURATION))
private fun AnimatedContentTransitionScope<NavBackStackEntry>.pushExit(): ExitTransition =
    slideOutHorizontally(tween(DURATION, easing = FastOutSlowInEasing)) { -it / 8 } + fadeOut(tween(DURATION / 2))
private fun AnimatedContentTransitionScope<NavBackStackEntry>.popEnter(): EnterTransition =
    slideInHorizontally(tween(DURATION, easing = FastOutSlowInEasing)) { -it / 8 } + fadeIn(tween(DURATION))
private fun AnimatedContentTransitionScope<NavBackStackEntry>.popExit(): ExitTransition =
    slideOutHorizontally(tween(DURATION, easing = FastOutSlowInEasing)) { it / 8 } + fadeOut(tween(DURATION / 2))
