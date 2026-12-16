package com.valortube.android.ui.screens.watch

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.C
import com.valortube.android.player.PlayerManager
import com.valortube.android.ui.FormFactor
import com.valortube.android.ui.LocalContainer
import com.valortube.android.ui.LocalFormFactor
import com.valortube.android.ui.LocalSettings
import com.valortube.android.ui.components.rememberBranding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where the player sheet is: 1 = full watch page, 0 = mini player above the bottom bar. */
@Stable
class PlayerSheetState {
    val progress = SheetProgress(1f)
    var fullscreen by mutableStateOf(false)
    var panel by mutableStateOf<WatchPanel?>(null)
    /** How far the expanded player is being pulled up towards fullscreen, 0..1. */
    var pullUp by mutableFloatStateOf(0f)
    /** How far the mini player is being swiped down to close, 0..1. */
    var dismiss by mutableFloatStateOf(0f)

    suspend fun expand(velocity: Float = 0f) = progress.animateTo(1f, velocity)
    suspend fun collapse(velocity: Float = 0f) {
        fullscreen = false
        progress.animateTo(0f, velocity)
    }
}

/**
 * The sheet's position. Drags change it synchronously on the gesture's frame (no coroutine per
 * event, which used to race the settle animation and leave the player stuck mid-screen), and a
 * drag always cancels a running animation first.
 */
@Stable
class SheetProgress(initial: Float) {
    var value by mutableFloatStateOf(initial.coerceIn(0f, 1f))
        private set
    var targetValue by mutableFloatStateOf(initial.coerceIn(0f, 1f))
        private set
    private val mutex = androidx.compose.foundation.MutatorMutex()

    /** Stops any animation so the finger owns the sheet. */
    suspend fun stop() = mutex.mutate(androidx.compose.foundation.MutatePriority.UserInput) { targetValue = value }

    /** Moves by [delta] (in progress units) if no animation is running; returns what didn't fit. */
    fun dragBy(delta: Float): Float {
        var left = delta
        mutex.tryMutate {
            val next = (value + delta).coerceIn(0f, 1f)
            left = delta - (next - value)
            value = next
            targetValue = next
        }
        return left
    }

    suspend fun snapTo(v: Float) = mutex.mutate {
        val clamped = v.coerceIn(0f, 1f)
        value = clamped
        targetValue = clamped
    }

    suspend fun animateTo(target: Float, velocity: Float = 0f) = mutex.mutate {
        val clampedTarget = target.coerceIn(0f, 1f)
        targetValue = clampedTarget
        androidx.compose.animation.core.animate(
            value,
            clampedTarget,
            velocity,
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 900f),
        ) { v, _ -> value = v.coerceIn(0f, 1f) }
        value = clampedTarget
    }
}

@Composable
fun PlayerSheet(
    manager: PlayerManager,
    sheet: PlayerSheetState,
    bottomBarHeight: Dp,
    miniHeight: Dp = 64.dp,
    /** Opening a video while already landscape starts fullscreen (the
     *  phone shell's rotate effect only fires on orientation changes). */
    autoFullscreenOnOpen: Boolean = false,
    onDownload: () -> Unit,
    onSave: () -> Unit,
    onClosed: () -> Unit,
    onPipRectChanged: (android.graphics.Rect?) -> Unit = {},
) {
    val c = LocalContainer.current
    val settings = LocalSettings.current
    val formFactor = LocalFormFactor.current
    val isPhone = formFactor == FormFactor.Phone
    val isCar = formFactor == FormFactor.CarBox
    val vm: WatchViewModel = viewModel { WatchViewModel(c) }
    val state by manager.state.collectAsState()
    val current = state.current ?: return
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var showSettings by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(false) }
    var stats by remember { mutableStateOf(false) }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val onLink = rememberLinkHandler(manager) { sheet.panel = null }

    BackHandler(enabled = sheet.progress.targetValue > 0.5f) {
        when {
            sheet.panel != null -> sheet.panel = null
            sheet.fullscreen -> sheet.fullscreen = false
            else -> scope.launch { sheet.collapse() }
        }
    }

    val configuration = LocalConfiguration.current
    LaunchedEffect(current.id) {
        if (autoFullscreenOnOpen && !sheet.fullscreen && configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            sheet.fullscreen = true
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val p = sheet.progress.value.coerceIn(0f, 1f)
        val fullW = maxWidth
        val fullH = maxHeight
        val wide = !sheet.fullscreen && fullW > 700.dp
        val videoWExpanded = if (sheet.fullscreen) fullW else if (wide) fullW * 0.62f else fullW
        val aspect = state.aspectRatio.coerceIn(0.5f, 2.5f)
        val videoHExpanded = when {
            sheet.fullscreen -> fullH
            // Cap at 45% height so the panel below the video keeps a usable
            // viewport in short landscape windows (was 0.62, which starved
            // the comments/chat list to ~20dp — effectively unscrolable).
            wide -> (videoWExpanded / 16f * 9f).coerceAtMost(fullH * 0.45f)
            else -> (videoWExpanded / aspect).coerceIn(videoWExpanded * 9f / 16f, fullH * 0.6f)
        }
        val miniH = miniHeight
        val miniW = miniH * 16f / 9f
        val collapsedTop = (fullH - bottomBarHeight - miniH).coerceAtLeast(0.dp)
        val topPad = if (sheet.fullscreen || isCar) 0.dp else (statusTop * p).coerceAtLeast(0.dp)
        val sheetHorizPad = if (isPhone) (12.dp * (1f - p)).coerceAtLeast(0.dp) else 0.dp
        val sheetTop = lerp(collapsedTop, 0.dp, p)
        val sheetH = lerp(miniH, fullH, p).coerceAtLeast(0.dp)
        val videoW = lerp(miniW, videoWExpanded, p).coerceAtLeast(0.dp)
        val videoH = lerp(miniH, videoHExpanded, p).coerceAtLeast(0.dp)
        val corner = (18.dp * (1f - p)).coerceAtLeast(0.dp)
        val rangePx = with(density) { collapsedTop.toPx() }.coerceAtLeast(1f)
        val miniAlpha = (1f - p * 4f).coerceIn(0f, 1f)
        val detailAlpha = ((p - 0.4f) / 0.6f).coerceIn(0f, 1f)

        var isDragging by remember { mutableStateOf(false) }
        val pullRangePx = with(density) { 160.dp.toPx() }
        val dismissRangePx = with(density) { 64.dp.toPx() }
        val drag = rememberDraggableState { delta ->
            // Dragging up past the top keeps pulling: that pull turns into fullscreen, like YouTube.
            val left = when {
                sheet.pullUp > 0f && delta > 0f -> { sheet.pullUp = (sheet.pullUp - delta / pullRangePx).coerceAtLeast(0f); 0f }
                sheet.dismiss > 0f && delta < 0f -> { sheet.dismiss = (sheet.dismiss + delta / dismissRangePx).coerceAtLeast(0f); 0f }
                else -> sheet.progress.dragBy(-delta / rangePx)
            }
            if (left > 0f && sheet.progress.value >= 1f && sheet.panel == null) sheet.pullUp = (sheet.pullUp + left * rangePx / pullRangePx).coerceAtMost(1f)
            // Swiping the mini player further down closes it.
            if (left < 0f && sheet.progress.value <= 0f) sheet.dismiss = (sheet.dismiss - left * rangePx / dismissRangePx).coerceAtMost(1f)
        }
        val dragModifier = if (sheet.fullscreen) Modifier else Modifier.draggable(
            drag, Orientation.Vertical,
            onDragStarted = {
                isDragging = true
                scope.launch { sheet.progress.stop() }
            },
            onDragStopped = { velocity ->
                isDragging = false
                scope.launch {
                    val pulled = sheet.pullUp
                    if (pulled > 0f) {
                        if (pulled > 0.35f || velocity < -2500f) sheet.fullscreen = true
                        androidx.compose.animation.core.animate(pulled, 0f, animationSpec = spring(stiffness = Spring.StiffnessMedium)) { v, _ -> sheet.pullUp = v.coerceIn(0f, 1f) }
                        sheet.pullUp = 0f
                        return@launch
                    }
                    val dismissed = sheet.dismiss
                    if (dismissed > 0f) {
                        if (dismissed > 0.5f || velocity > 1500f) {
                            androidx.compose.animation.core.animate(dismissed, 1f) { x, _ -> sheet.dismiss = x.coerceIn(0f, 1f) }
                            manager.stop(); onClosed()
                            sheet.dismiss = 0f
                        } else {
                            androidx.compose.animation.core.animate(dismissed, 0f, animationSpec = spring(stiffness = Spring.StiffnessMedium)) { x, _ -> sheet.dismiss = x.coerceIn(0f, 1f) }
                            sheet.dismiss = 0f
                        }
                        return@launch
                    }
                    val v = -velocity / rangePx
                    val target = when {
                        velocity > 1200f -> 0f
                        velocity < -1200f -> 1f
                        sheet.progress.value > 0.5f -> 1f
                        else -> 0f
                    }
                    if (target == 1f) sheet.expand(v) else sheet.collapse(v)
                }
            },
        )

        Box(
            Modifier.offset(y = sheetTop).padding(horizontal = sheetHorizPad).fillMaxWidth().height(sheetH)
                .graphicsLayer { translationY = sheet.dismiss * size.height; alpha = (1f - sheet.dismiss * 0.8f).coerceIn(0f, 1f) }
                .clip(RoundedCornerShape(corner))
                .background(if (p < 0.98f) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.background)
        ) {
            if (topPad > 0.dp) Box(Modifier.fillMaxWidth().height(topPad).background(Color.Black))

            // Details below the video (or beside it on wide screens).
            if (p > 0.01f && !sheet.fullscreen) {
                if (wide) {
                    Box(Modifier.offset(x = videoWExpanded).width((fullW - videoWExpanded).coerceAtLeast(0.dp)).fillMaxHeight().padding(top = topPad).graphicsLayer { alpha = detailAlpha }) {
                        WatchDetails(manager, state, vm, onPanel = { sheet.panel = it }, onDownload = onDownload, onSave = onSave)
                    }
                    Box(Modifier.offset(y = topPad + videoH).width(videoWExpanded).height((fullH - topPad - videoH).coerceAtLeast(0.dp)).graphicsLayer { alpha = detailAlpha }) {
                        val panel = sheet.panel ?: when {
                            settings.hideComments -> null
                            state.details?.isLive == true -> WatchPanel.LiveChat
                            else -> WatchPanel.Comments
                        }
                        if (panel != null) PanelContent(panel, manager, state, vm, onLink, closable = sheet.panel != null, compact = true) { sheet.panel = null }
                    }
                } else {
                    Box(Modifier.offset(y = topPad + videoH).fillMaxWidth().height((fullH - topPad - videoH).coerceAtLeast(0.dp)).graphicsLayer { alpha = detailAlpha }) {
                        WatchDetails(manager, state, vm, onPanel = { sheet.panel = it }, onDownload = onDownload, onSave = onSave)
                        AnimatedVisibility(
                            sheet.panel != null, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
                        ) {
                            val panel = sheet.panel
                            if (panel != null) PanelContent(panel, manager, state, vm, onLink, closable = true) { sheet.panel = null }
                        }
                    }
                }
            }

            // Video.
            // In fullscreen a side panel (comments, chapters, chat) takes the right of the screen and the
            // picture moves into the space left of it, whole, like YouTube's.
            val panelW = (fullW * 0.42f).coerceIn(300.dp, 440.dp)
            val sideW by androidx.compose.animation.core.animateDpAsState(if (sheet.fullscreen && sheet.panel != null) panelW else 0.dp, label = "sidePanel")
            var moreVideos by remember { mutableStateOf(false) }
            LaunchedEffect(sheet.fullscreen, current.id, state.details?.isLive) {
                moreVideos = false
                // Live in fullscreen gets its chat beside the video, like
                // YouTube's; closing it manually sticks for this entry.
                if (sheet.fullscreen && state.details?.isLive == true && !settings.hideComments && sheet.panel == null) {
                    sheet.panel = WatchPanel.LiveChat
                }
            }
            Box(
                (if (sheet.fullscreen) Modifier.fillMaxSize() else Modifier.offset(y = topPad).size(videoW, videoH))
                    .clip(RoundedCornerShape(topStart = corner, bottomStart = corner))
                    .graphicsLayer {
                        val k = 1f + 0.06f * sheet.pullUp
                        scaleX = k; scaleY = k
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                    }
                    .background(Color.Black).then(dragModifier)
            ) {
                Box(Modifier.fillMaxSize().padding(end = sideW.coerceAtLeast(0.dp))) {
                    if (state.audioOnly || state.details == null && state.loading) {
                        coil3.compose.AsyncImage(
                            model = current.thumbnail, contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (!state.audioOnly) {
                        androidx.compose.runtime.key(manager.player) {
                            VideoSurface(
                                manager.player,
                                Modifier.fillMaxSize().onGloballyPositioned { coords ->
                                    if (!isDragging && (p <= 0.01f || p >= 0.99f)) {
                                        val b = coords.boundsInWindow()
                                        onPipRectChanged(android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()))
                                    }
                                },
                                zoom = zoom,
                                captionScale = settings.captionScale, captionBackground = settings.captionBackground,
                                showCaptions = p > 0.5f,
                            )
                        }
                    }
                    if (p < 0.05f) {
                        Box(Modifier.fillMaxSize().clickable { scope.launch { sheet.expand() } })
                    }
                    if (p > 0.6f) {
                        PlayerControls(
                            manager, state, sheet.fullscreen,
                            onToggleFullscreen = { sheet.fullscreen = !sheet.fullscreen },
                            onCollapse = { scope.launch { sheet.collapse() } },
                            onOpenSettings = { showSettings = true },
                            onOpenChapters = { sheet.panel = WatchPanel.Chapters },
                            onSwipeUp = { if (state.details?.related?.any { it is com.valortube.android.data.model.VideoItem } == true) moreVideos = true },
                            fullscreenActions = {
                                FullscreenActions(
                                    vm, state,
                                    onComments = { sheet.panel = if (state.details?.isLive == true) WatchPanel.LiveChat else WatchPanel.Comments },
                                    onSave = onSave,
                                    onMore = { moreVideos = true },
                                )
                            },
                            modifier = Modifier.alpha(((p - 0.6f) / 0.4f).coerceIn(0f, 1f)),
                        )
                    }
                    val appActions = com.valortube.android.ui.LocalActions.current
                    if (p > 0.6f && !moreVideos) {
                        EndScreenHost(vm, manager, state.aspectRatio) { card ->
                            card.open(manager, appActions) { sheet.fullscreen = false }
                        }
                    }
                    if (p > 0.6f) UpNextOverlay(state, manager, sheet.fullscreen)
                    androidx.compose.animation.AnimatedVisibility(
                        sheet.fullscreen && moreVideos, Modifier.align(Alignment.BottomCenter),
                        enter = androidx.compose.animation.slideInVertically { it } + fadeIn(),
                        exit = androidx.compose.animation.slideOutVertically { it } + fadeOut(),
                    ) {
                        val related = state.details?.related.orEmpty().filterIsInstance<com.valortube.android.data.model.VideoItem>().filter { !it.isShort }
                        MoreVideosShelf(related, onPlay = { v -> moreVideos = false; manager.play(v) }, onClose = { moreVideos = false })
                    }
                }
                // Fullscreen: chapters, comments and the rest open beside the video, as on YouTube.
                androidx.compose.animation.AnimatedVisibility(
                    sheet.fullscreen && sheet.panel != null, Modifier.align(Alignment.CenterEnd),
                    enter = androidx.compose.animation.slideInHorizontally { it } + fadeIn(),
                    exit = androidx.compose.animation.slideOutHorizontally { it } + fadeOut(),
                ) {
                    var lastPanel by remember { mutableStateOf(sheet.panel) }
                    sheet.panel?.let { lastPanel = it }
                    Box(
                        Modifier.fillMaxHeight().width(panelW)
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.98f))
                            .windowInsetsPadding(WindowInsets.navigationBars.only(androidx.compose.foundation.layout.WindowInsetsSides.End))
                    ) {
                        lastPanel?.let { PanelContent(it, manager, state, vm, onLink, closable = true) { sheet.panel = null } }
                    }
                }
                if (stats && p > 0.6f) StatsOverlay(manager, Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 48.dp))
            }

            // Mini player row.
            if (miniAlpha > 0f || isDragging) {
                val branding = rememberBranding(current)
                Box(
                    Modifier.fillMaxWidth().height(miniH).alpha(miniAlpha)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), RoundedCornerShape(18.dp)),
                ) {
                    Row(
                        Modifier.fillMaxSize().padding(start = miniW).then(dragModifier).clickable(enabled = p < 0.1f) { scope.launch { sheet.expand() } },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(
                                branding.title ?: current.title,
                                style = if (isCar) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                current.channelName,
                                style = if (isCar) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                            )
                        }
                        val btnMod = if (isCar) Modifier.size(56.dp) else Modifier
                        IconButton(onClick = { manager.togglePlay() }, modifier = btnMod) {
                            Icon(if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (state.isPlaying) "Pause" else "Play")
                        }
                        IconButton(onClick = { manager.stop(); onClosed() }, modifier = btnMod) { Icon(Icons.Filled.Close, "Close") }
                    }
                    MiniPlayerProgressBar(manager, Modifier.align(Alignment.BottomStart))
                }
            }
        }
    }

    if (showSettings) {
        PlayerSettingsSheet(manager, state, zoom, { zoom = it }, stats, { stats = it }) { showSettings = false }
    }
}

/** Collects progress inside its own scope so the whole PlayerSheet (and VideoSurface) does not recompose 5x/sec while minimized. */
@Composable
private fun MiniPlayerProgressBar(manager: PlayerManager, modifier: Modifier = Modifier) {
    val progress by manager.progress.collectAsState()
    val frac = if (progress.durationMs > 0) progress.positionMs.toFloat() / progress.durationMs else 0f
    Box(modifier.fillMaxWidth(frac.coerceIn(0f, 1f)).height(2.dp).background(MaterialTheme.colorScheme.primary))
}

@Composable
private fun EndScreenHost(
    vm: WatchViewModel,
    manager: PlayerManager,
    aspectRatio: Float,
    onOpen: (com.valortube.android.data.innertube.EndScreenElement) -> Unit,
) {
    val cards by vm.endScreen.collectAsState()
    if (cards.isEmpty()) return
    val pos by manager.progress.collectAsState()
    EndScreenOverlay(cards, pos.positionMs, aspectRatio, onOpen = onOpen)
}

@Composable
private fun PanelContent(
    panel: WatchPanel,
    manager: PlayerManager,
    state: com.valortube.android.player.PlayerState,
    vm: WatchViewModel,
    onLink: (String) -> Unit,
    closable: Boolean,
    compact: Boolean = false,
    onClose: () -> Unit,
) {
    val votes by vm.votes.collectAsState()
    val close = if (closable) onClose else ({})
    val d = state.details
    when (panel) {
        WatchPanel.Description -> if (d != null) DescriptionPanel(d, votes?.likes ?: -1, onLink, close, compact)
        WatchPanel.Comments -> CommentsPanel(vm, manager, onLink, close, compact)
        WatchPanel.Chapters -> if (d != null) ChaptersPanel(manager, d, close, compact)
        WatchPanel.Queue -> QueuePanel(manager, state, close, compact)
        WatchPanel.LiveChat -> LiveChatPanel(vm, close, compact)
    }
}

/** Live playback statistics, like the desktop app's Stats for nerds. */
@Composable
private fun StatsOverlay(manager: PlayerManager, modifier: Modifier) {
    val text by produceState("") {
        while (true) {
            val p = manager.player
            val v = p.videoFormat
            val a = p.audioFormat
            val dropped = p.videoDecoderCounters?.droppedBufferCount ?: 0
            val shown = p.videoDecoderCounters?.renderedOutputBufferCount ?: 0
            value = buildString {
                appendLine("Video: ${v?.let { "${it.width}x${it.height}@${it.frameRate.takeIf { f -> f > 0 }?.toInt() ?: "?"} ${it.codecs ?: it.sampleMimeType}" } ?: "none"}")
                appendLine("Audio: ${a?.let { "${it.codecs ?: it.sampleMimeType} ${it.sampleRate} Hz ${it.channelCount}ch" } ?: "none"}")
                appendLine("Bitrate: ${((v?.bitrate ?: 0) + (a?.bitrate ?: 0)).takeIf { it > 0 }?.let { "${it / 1000} kbps" } ?: "?"}")
                appendLine("Buffer health: ${"%.1f".format(p.totalBufferedDuration / 1000f)} s")
                appendLine("Frames: $dropped dropped of $shown")
                append("Speed: ${p.playbackParameters.speed}x  Volume: ${(p.volume * 100).toInt()}%")
                if (p.duration != C.TIME_UNSET) append("\nDuration: ${p.duration / 1000}s")
            }
            delay(500)
        }
    }
    Text(
        text, color = Color.White, fontSize = 11.sp, lineHeight = 14.sp, fontFamily = FontFamily.Monospace,
        modifier = modifier.clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(8.dp),
    )
}

