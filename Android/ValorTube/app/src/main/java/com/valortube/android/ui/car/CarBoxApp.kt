package com.valortube.android.ui.car

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuOpen
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.valortube.android.AppContainer
import com.valortube.android.data.ResolvedLink
import com.valortube.android.data.model.VideoItem
import com.valortube.android.player.PlayerEvent
import com.valortube.android.ui.ActivityHooks
import com.valortube.android.ui.AppActions
import com.valortube.android.ui.HomeRoute
import com.valortube.android.ui.LibraryRoute
import com.valortube.android.ui.LocalActions
import com.valortube.android.ui.LocalContainer
import com.valortube.android.ui.LocalSettings
import com.valortube.android.ui.LocalTabReselect
import com.valortube.android.ui.ShortsSession
import com.valortube.android.ui.SubscriptionsRoute
import com.valortube.android.ui.components.DownloadDialog
import com.valortube.android.ui.components.SaveToPlaylistSheet
import com.valortube.android.ui.components.VideoMenuSheet
import com.valortube.android.ui.icons.AppIcons
import com.valortube.android.ui.screens.account.AccountScreen
import com.valortube.android.ui.screens.account.WebSignInScreen
import com.valortube.android.ui.screens.channel.ChannelScreen
import com.valortube.android.ui.screens.library.ChannelsScreen
import com.valortube.android.ui.screens.downloads.DownloadsScreen
import com.valortube.android.ui.screens.home.HomeScreen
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

private sealed interface CarDest {
    data object Home : CarDest
    data object Subs : CarDest
    data object You : CarDest
    data class Search(val query: String? = null) : CarDest
    data class Settings(val category: String? = null) : CarDest
    data class Channel(val url: String, val name: String? = null) : CarDest
    data class Playlist(val url: String) : CarDest
    data class LocalPlaylist(val id: Long) : CarDest
    data object WatchLater : CarDest
    data object History : CarDest
    data object Downloads : CarDest
    data object Channels : CarDest
    data object Account : CarDest
    data object WebSignIn : CarDest
    data class Shorts(val session: ShortsSession?) : CarDest
}

private fun CarDest.stateKey(): String = when (this) {
    CarDest.Home -> "home"
    CarDest.Subs -> "subs"
    CarDest.You -> "you"
    is CarDest.Search -> "search"
    is CarDest.Settings -> "settings:${category.orEmpty()}"
    is CarDest.Channel -> "channel:$url"
    is CarDest.Playlist -> "playlist:$url"
    is CarDest.LocalPlaylist -> "local:$id"
    CarDest.WatchLater -> "watchlater"
    CarDest.History -> "history"
    CarDest.Downloads -> "downloads"
    CarDest.Channels -> "channels"
    CarDest.Account -> "account"
    CarDest.WebSignIn -> "websignin"
    is CarDest.Shorts -> "shorts:${session?.hashCode() ?: 0}"
}

private data class MenuTarget(val video: VideoItem, val playlistId: Long?, val fromHistory: Boolean)

/**
 * Car box / head-unit shell, rebuilt from ytm-rs's CarBoxApp structure for
 * video: glass sidebar (216dp, collapsing to a 72dp icon rail on
 * ultra-wide short displays), pill search top bar with back + account,
 * the shared phone screens in the content area, and a floating glass
 * player bar (the shared PlayerSheet collapsed at 84dp, 68dp ultra).
 * Touch targets stay ≥56dp and labels ≥16sp per car UX guidance.
 */
@Composable
fun CarBoxApp(
    container: AppContainer,
    hooks: ActivityHooks,
    links: Flow<String>,
    openPlayer: Flow<Unit> = emptyFlow(),
    openDownloads: Flow<Unit> = emptyFlow(),
) {
    val settings by container.settings.settings.collectAsState()
    val playerState by container.player.state.collectAsState()
    val account by container.account.account.collectAsState(initial = null)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val manager = container.player
    val sheet = remember { PlayerSheetState() }
    val snackbar = remember { SnackbarHostState() }
    val reselect = remember { kotlinx.coroutines.flow.MutableSharedFlow<Any>(extraBufferCapacity = 4) }

    var dest by remember { mutableStateOf<CarDest>(CarDest.Home) }
    // Single search query owned by the top-bar pill (ytm-rs pattern);
    // SearchScreen hides its own field in car mode and follows this.
    var carQuery by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    var carSearchEditing by rememberSaveable { mutableStateOf(true) }
    var carSearchSubmitToken by remember { mutableIntStateOf(0) }
    var sidebarCollapsed by rememberSaveable { mutableStateOf(false) }
    val backStack = remember { mutableStateListOf<CarDest>() }
    var menuFor by remember { mutableStateOf<MenuTarget?>(null) }
    var saveFor by remember { mutableStateOf<VideoItem?>(null) }
    var downloadFor by remember { mutableStateOf<VideoItem?>(null) }
    var shortsSession by remember { mutableStateOf<ShortsSession?>(null) }
    val saveableHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

    fun dismissKeyboard() {
        focusManager.clearFocus()
        keyboard?.hide()
    }

    fun nav(d: CarDest) {
        if (d == dest) return
        backStack.add(dest)
        dest = d
    }
    fun pop(): Boolean {
        if (backStack.isNotEmpty()) {
            dest = backStack.removeAt(backStack.lastIndex)
            return true
        }
        if (dest != CarDest.Home) {
            dest = CarDest.Home
            return true
        }
        return false
    }

    val actions = remember(container, focusManager, keyboard) {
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
                val session = ShortsSession(shorts, shorts.indexOfFirst { it.id == video.id }.coerceAtLeast(0))
                shortsSession = session
                collapsePlayer()
                nav(CarDest.Shorts(session))
            }
            override fun openChannel(url: String, name: String?) { dismissKeyboard(); collapsePlayer(); nav(CarDest.Channel(url, name)) }
            override fun openPlaylist(url: String) { dismissKeyboard(); collapsePlayer(); nav(CarDest.Playlist(url)) }
            override fun openLocalPlaylist(id: Long) { dismissKeyboard(); collapsePlayer(); nav(CarDest.LocalPlaylist(id)) }
            override fun openWatchLater() { dismissKeyboard(); collapsePlayer(); nav(CarDest.WatchLater) }
            override fun openSearch(query: String?) {
                collapsePlayer()
                if (!query.isNullOrBlank()) {
                    carQuery = TextFieldValue(query, TextRange(query.length))
                    carSearchEditing = false
                    carSearchSubmitToken++
                    dismissKeyboard()
                } else {
                    carSearchEditing = true
                }
                nav(CarDest.Search(query))
            }
            override fun openSettings(category: String?) { dismissKeyboard(); collapsePlayer(); nav(CarDest.Settings(category)) }
            override fun openHistory() { dismissKeyboard(); nav(CarDest.History) }
            override fun openAccount() { dismissKeyboard(); collapsePlayer(); nav(CarDest.Account) }
            override fun openDownloads() { dismissKeyboard(); collapsePlayer(); nav(CarDest.Downloads) }
            override fun openSubscriptionsManager() { dismissKeyboard(); nav(CarDest.Channels) }
            override fun showVideoMenu(video: VideoItem, playlistId: Long?, fromHistory: Boolean) {
                dismissKeyboard()
                menuFor = MenuTarget(video, playlistId, fromHistory)
            }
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
            override fun back() { dismissKeyboard(); pop() }
            override fun handleLink(url: String): Boolean {
                if (!Regex("(youtube\\.com|youtu\\.be|youtube-nocookie\\.com)", RegexOption.IGNORE_CASE).containsMatchIn(url)) return false
                scope.launch {
                    when (val r = container.youtube.resolveLink(url)) {
                        is ResolvedLink.Video -> playVideo(VideoItem(r.id, ""), startMs = r.startSec * 1000)
                        is ResolvedLink.Channel -> openChannel(r.url)
                        is ResolvedLink.Playlist -> if (com.valortube.android.ui.screens.library.isWatchLaterPlaylistUrl(r.url)) openWatchLater() else openPlaylist(r.url)
                        null -> openUrl(url)
                    }
                }
                return true
            }
            private fun collapsePlayer() {
                if (sheet.progress.value > 0.5f && manager.state.value.current != null) scope.launch { sheet.collapse() }
            }
        }
    }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            carQuery = TextFieldValue(spoken, TextRange(spoken.length))
            carSearchEditing = false
            carSearchSubmitToken++
            dismissKeyboard()
            nav(CarDest.Search(spoken))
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
            if (Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            sheet.fullscreen = false
            sheet.progress.snapTo(1f)
        }
    }
    val portraitVideo = playerState.aspectRatio < 0.95f
    LaunchedEffect(sheet.fullscreen, portraitVideo) { hooks.setFullscreen(sheet.fullscreen, portraitVideo) }

    BackHandler(enabled = backStack.isNotEmpty() || dest != CarDest.Home) { pop() }

    val config = LocalConfiguration.current
    val ultraShort = config.screenHeightDp < 520
    val playerBarH = if (ultraShort) 68.dp else 84.dp

    CompositionLocalProvider(
        LocalContainer provides container,
        LocalSettings provides settings,
        LocalActions provides actions,
        LocalTabReselect provides reselect,
        com.valortube.android.ui.LocalHideMainTopBar provides true,
    ) {
        if (hooks.isInPictureInPicture && hasPlayer) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                VideoSurface(manager.player, Modifier.fillMaxSize(), captionScale = settings.captionScale * 0.8f, captionBackground = settings.captionBackground, captionAlign = settings.captionAlign)
            }
            return@CompositionLocalProvider
        }
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                .pointerInput(Unit) { detectTapGestures(onTap = { dismissKeyboard() }) },
        ) {
            com.valortube.android.ui.components.GlassBackdrop(
                dimProvider = { if (hasPlayer) sheet.progress.value else 0f },
                paused = sheet.fullscreen,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier.fillMaxSize()
                    // Keep the whole car shell clear of all system bars (including persistent
                    // left/right/bottom car-launcher taskbars on Android 9) and display cutouts.
                    .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)),
            ) {
            Row(
                Modifier.fillMaxSize()
                    .padding(bottom = if (hasPlayer && !sheet.fullscreen) playerBarH + 12.dp else 0.dp),
            ) {
                AnimatedVisibility(
                    visible = !sidebarCollapsed,
                    enter = expandHorizontally(tween(180, easing = FastOutSlowInEasing)) + fadeIn(tween(150)),
                    exit = shrinkHorizontally(tween(180, easing = FastOutSlowInEasing)) + fadeOut(tween(120)),
                ) {
                    CarSidebar(
                        dest = dest,
                        ultraShort = ultraShort,
                        accountName = account?.name,
                        accountAvatar = account?.avatar,
                        onSelect = { d ->
                            dismissKeyboard()
                            val sameTopTab = (d is CarDest.Home && dest is CarDest.Home) ||
                                (d is CarDest.Subs && dest is CarDest.Subs) ||
                                (d is CarDest.You && dest is CarDest.You)
                            if (sameTopTab) {
                                when (d) {
                                    CarDest.Home -> reselect.tryEmit(HomeRoute)
                                    CarDest.Subs -> reselect.tryEmit(SubscriptionsRoute)
                                    CarDest.You -> reselect.tryEmit(LibraryRoute)
                                    else -> Unit
                                }
                            } else if (d is CarDest.Search) {
                                carSearchEditing = carQuery.text.isBlank()
                                nav(CarDest.Search(carQuery.text.ifBlank { null }))
                            } else {
                                nav(d)
                            }
                        },
                        onAccount = { dismissKeyboard(); nav(CarDest.Account) },
                    )
                }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    CarTopBar(
                        canBack = backStack.isNotEmpty() || dest != CarDest.Home,
                        sidebarCollapsed = sidebarCollapsed,
                        onToggleSidebar = {
                            dismissKeyboard()
                            sidebarCollapsed = !sidebarCollapsed
                        },
                        query = carQuery,
                        isEditing = carSearchEditing,
                        onQueryChange = { next ->
                            val textChanged = next.text != carQuery.text
                            carQuery = next
                            if (textChanged) {
                                carSearchEditing = true
                                if (dest !is CarDest.Search) nav(CarDest.Search(null))
                            }
                        },
                        onClearQuery = {
                            carQuery = TextFieldValue("")
                            carSearchEditing = true
                            if (dest !is CarDest.Search) nav(CarDest.Search(null))
                        },
                        onSubmitSearch = {
                            if (carQuery.text.isNotBlank()) {
                                carSearchEditing = false
                                carSearchSubmitToken++
                                dismissKeyboard()
                                if (dest !is CarDest.Search) nav(CarDest.Search(carQuery.text))
                            }
                        },
                        onSearchFocus = {
                            carSearchEditing = true
                            if (dest !is CarDest.Search) nav(CarDest.Search(null))
                        },
                        onVoiceSearch = {
                            runCatching {
                                voiceLauncher.launch(Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Search")
                                })
                            }
                        },
                        onBack = { dismissKeyboard(); pop() },
                    )
                    Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                        saveableHolder.SaveableStateProvider(dest.stateKey()) {
                        when (val d = dest) {
                            CarDest.Home -> HomeScreen()
                            CarDest.Subs -> SubscriptionsScreen()
                            CarDest.You -> LibraryScreen()
                            is CarDest.Search -> SearchScreen(
                                initial = d.query ?: carQuery.text.ifBlank { null },
                                externalQuery = carQuery.text,
                                hideSearchField = true,
                                externalEditing = carSearchEditing,
                                externalSubmitToken = carSearchSubmitToken,
                                onExternalQueryChange = { q, fillOnly ->
                                    if (fillOnly) {
                                        carQuery = TextFieldValue("$q ", TextRange(q.length + 1))
                                        carSearchEditing = true
                                    } else {
                                        carQuery = TextFieldValue(q, TextRange(q.length))
                                        carSearchEditing = false
                                    }
                                },
                                onExternalEditingChange = { carSearchEditing = it },
                            )
                            is CarDest.Settings -> SettingsScreen(d.category)
                            is CarDest.Channel -> ChannelScreen(d.url, d.name)
                            is CarDest.Playlist -> PlaylistScreen(d.url)
                            is CarDest.LocalPlaylist -> LocalPlaylistScreen(d.id)
                            CarDest.WatchLater -> com.valortube.android.ui.screens.library.WatchLaterScreen()
                            CarDest.History -> HistoryScreen()
                            CarDest.Downloads -> DownloadsScreen()
                            CarDest.Channels -> ChannelsScreen()
                            CarDest.Account -> AccountScreen(onWebSignIn = { nav(CarDest.WebSignIn) })
                            CarDest.WebSignIn -> WebSignInScreen { message ->
                                pop()
                                message?.let { actions.toast(it) }
                            }
                            is CarDest.Shorts -> ShortsScreen(session = d.session)
                        }
                        }
                    }
                }
            }

            if (hasPlayer) {
                PlayerSheet(
                    manager, sheet,
                    bottomBarHeight = 12.dp,
                    miniHeight = playerBarH,
                    autoFullscreenOnOpen = settings.rotateToFullscreen,
                    onDownload = { playerState.current?.let { downloadFor = it } },
                    onSave = { playerState.current?.let { saveFor = it } },
                    onClosed = { hooks.setPipSourceRect(null) },
                    onPipRectChanged = { rect -> hooks.setPipSourceRect(rect) },
                )
            }

            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = if (hasPlayer && !sheet.fullscreen) playerBarH + 24.dp else 24.dp),
            ) { data ->
                Snackbar(
                    shape = RoundedCornerShape(12.dp),
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier.widthIn(max = 520.dp),
                    action = data.visuals.actionLabel?.let { label -> { TextButton(onClick = { data.performAction() }) { Text(label, color = MaterialTheme.colorScheme.secondary) } } },
                ) { Text(data.visuals.message, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            }
        }

        menuFor?.let { (v, pid, fromHistory) ->
            VideoMenuSheet(v, pid, fromHistory = fromHistory, onDismiss = { menuFor = null }, onSave = { saveFor = v }, onDownload = { downloadFor = v })
        }
        saveFor?.let { v -> SaveToPlaylistSheet(v) { saveFor = null } }
        downloadFor?.let { v -> DownloadDialog(v) { downloadFor = null } }
    }
}

private data class CarSidebarEntry(val dest: CarDest, val label: String, val icon: ImageVector, val iconSelected: ImageVector)

@Composable
private fun CarSidebar(
    dest: CarDest,
    ultraShort: Boolean,
    accountName: String?,
    accountAvatar: String?,
    onSelect: (CarDest) -> Unit,
    onAccount: () -> Unit,
) {
    val entries = listOf(
        CarSidebarEntry(CarDest.Home, "Home", AppIcons.HomeOutlined, AppIcons.Home),
        CarSidebarEntry(CarDest.Search(), "Search", Icons.Outlined.Search, Icons.Outlined.Search),
        CarSidebarEntry(CarDest.Subs, "Subscriptions", AppIcons.SubsOutlined, AppIcons.Subs),
        CarSidebarEntry(CarDest.You, "You", AppIcons.LibraryOutlined, AppIcons.Library),
    )
    Column(
        Modifier
            .width(if (ultraShort) 80.dp else 216.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), androidx.compose.ui.graphics.RectangleShape)
            .padding(horizontal = if (ultraShort) 8.dp else 12.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // App logo + name head the sidebar (ytm-rs car shell pattern):
        // mark only on the ultra-short rail, full AppLogo when expanded.
        if (ultraShort) {
            Box(Modifier.fillMaxWidth().padding(bottom = 12.dp), contentAlignment = Alignment.Center) {
                CarLogoMark()
            }
        } else {
            Box(Modifier.padding(start = 8.dp, bottom = 16.dp)) {
                com.valortube.android.ui.components.AppLogo()
            }
        }
        entries.forEach { entry ->
            val selected = ((entry.dest::class == dest::class) && entry.dest !is CarDest.Search) || (entry.dest is CarDest.Search && dest is CarDest.Search)
            CarSidebarItem(entry, selected, ultraShort) { onSelect(entry.dest) }
        }
        Spacer(Modifier.weight(1f))
        CarSidebarItem(
            CarSidebarEntry(CarDest.Settings(), "Settings", Icons.Outlined.Settings, Icons.Outlined.Settings),
            dest is CarDest.Settings, ultraShort,
        ) { onSelect(CarDest.Settings()) }
        Spacer(Modifier.height(10.dp))
        // Account row at the sidebar foot.
        Row(
            Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onAccount)
                .padding(horizontal = if (ultraShort) 0.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (accountAvatar.isNullOrBlank()) {
                Icon(Icons.Outlined.Person, contentDescription = "Account", Modifier.size(30.dp))
            } else {
                AsyncImage(
                    model = accountAvatar, contentDescription = "Account",
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                )
            }
            if (!ultraShort) {
                Spacer(Modifier.width(14.dp))
                Text(
                    accountName ?: "Sign in",
                    fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CarSidebarItem(entry: CarSidebarEntry, selected: Boolean, ultraShort: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(if (ultraShort) 60.dp else 64.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = if (ultraShort) 0.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            if (selected) entry.iconSelected else entry.icon,
            contentDescription = entry.label,
            Modifier.size(29.dp),
            tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        )
        if (!ultraShort) {
            Spacer(Modifier.width(16.dp))
            Text(
                entry.label,
                fontSize = 17.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** ytm-rs logo tile (black rounded box + launcher foreground), rail-sized. */
@Composable
private fun CarLogoMark() {
    Box(
        Modifier.size(42.dp).clip(RoundedCornerShape(11.dp)).background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painterResource(com.valortube.android.R.mipmap.ic_launcher_foreground), null,
            Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun CarTopBar(
    canBack: Boolean,
    sidebarCollapsed: Boolean,
    onToggleSidebar: () -> Unit,
    query: TextFieldValue,
    isEditing: Boolean,
    onQueryChange: (TextFieldValue) -> Unit,
    onClearQuery: () -> Unit,
    onSubmitSearch: () -> Unit,
    onSearchFocus: () -> Unit,
    onVoiceSearch: () -> Unit,
    onBack: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    Row(
        Modifier.fillMaxWidth().height(72.dp).zIndex(1f).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconButton(
            onClick = onToggleSidebar,
            modifier = Modifier.size(56.dp),
        ) {
            Icon(
                if (sidebarCollapsed) Icons.Rounded.Menu else Icons.AutoMirrored.Rounded.MenuOpen,
                contentDescription = if (sidebarCollapsed) "Expand sidebar" else "Collapse sidebar",
                Modifier.size(28.dp),
            )
        }
        if (canBack) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(56.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", Modifier.size(30.dp))
            }
        }
        // The one search field (ytm-rs YtmSearchPill pattern): editable,
        // drives the Search destination below via the shared query state.
        val fieldFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        Row(
            Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(28.dp))
                // Tapping anywhere on the pill focuses the field (an empty
                // BasicTextField alone only captures taps on its text).
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    onSearchFocus()
                    runCatching { fieldFocus.requestFocus() }
                    keyboard?.show()
                }
                .padding(start = 22.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Search, contentDescription = "Search", Modifier.size(26.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(14.dp))
            BasicTextField(
                value = query,
                onValueChange = { next ->
                    if (!isEditing) return@BasicTextField
                    onQueryChange(next)
                },
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 19.sp, color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmitSearch() }),
                modifier = Modifier.weight(1f).focusRequester(fieldFocus).onFocusChanged { if (it.isFocused) onSearchFocus() },
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.text.isEmpty()) {
                            Text("Search", fontSize = 19.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        inner()
                    }
                },
            )
            if (query.text.isNotEmpty()) {
                IconButton(
                    onClick = {
                        onClearQuery()
                        runCatching { fieldFocus.requestFocus() }
                        keyboard?.show()
                    },
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear", Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(onClick = onVoiceSearch, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Outlined.Mic, contentDescription = "Voice search", Modifier.size(25.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
