package com.valortube.android.ui.tv

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import com.valortube.android.AppContainer
import com.valortube.android.data.model.VideoItem
import com.valortube.android.player.MediaSources
import com.valortube.android.ui.LocalSettings
import com.valortube.android.ui.components.shimmer
import com.valortube.android.ui.screens.watch.VideoSurface
import com.valortube.android.ui.theme.StreamTubeTheme
import com.valortube.android.util.Format
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp

/**
 * Focus-hover preview player (YouTube TV signature): after a card holds
 * focus for ~900ms, its thumbnail restarts as a muted looping preview from
 * 15% into the video. One shared ExoPlayer for the whole TV shell; moving
 * focus stops and replaces it, leaving the browse lists alone.
 */
class TvPreviewHolder(context: Context) {
    val player: ExoPlayer = ExoPlayer.Builder(context).build().apply {
        volume = 0f
        repeatMode = Player.REPEAT_MODE_ONE
    }
    var activeId by mutableStateOf<String?>(null)
    private var job: Job? = null

    fun onFocus(scope: CoroutineScope, container: AppContainer, video: VideoItem, focused: Boolean) {
        if (!focused) {
            if (activeId == video.id) {
                job?.cancel()
                activeId = null
                player.stop()
                player.clearMediaItems()
            }
            return
        }
        if (video.isLive || video.isShort || video.durationSec in 1..30) return
        if (activeId == video.id) return
        job?.cancel()
        job = scope.launch {
            delay(900)
            val details = runCatching { container.youtube.video(video.id) }.getOrNull() ?: return@launch
            // Cheap path (ytm-style restraint on weak TV GPUs): a single
            // muxed progressive stream at ≤720p instead of a full DASH
            // manifest build. No suitable muxed stream, no preview.
            val stream = details.muxedStreams.filter { it.height in 1..720 }.maxByOrNull { it.height } ?: return@launch
            val source = androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(MediaSources.dataSourceFactory)
                .createMediaSource(androidx.media3.common.MediaItem.Builder().setUri(stream.url).build())
            activeId = video.id
            player.setMediaSource(source)
            player.prepare()
            player.playWhenReady = true
            player.seekTo(((details.durationSec * 0.15).coerceAtLeast(5.0)).toLong() * 1000)
        }
    }

    fun release() {
        job?.cancel()
        player.release()
    }
}

@Composable
fun rememberTvPreviewHolder(): TvPreviewHolder {
    val context = LocalContext.current
    val holder = remember { TvPreviewHolder(context.applicationContext) }
    DisposableEffect(Unit) { onDispose { holder.release() } }
    return holder
}

/**
 * YouTube-TV style video card: 320dp 16:9 thumb, focus zoom + accent ring +
 * elevation, fixed-height text block (title brightens when focused, so the
 * row never jumps), duration/live badges, optional watch-progress bar and
 * the hover preview described on [TvPreviewHolder].
 */
@Composable
fun TvCard(
    video: VideoItem,
    container: AppContainer? = null,
    preview: TvPreviewHolder? = null,
    progress: Float? = null,
    memoryKey: String? = null,
    externalFocusRequester: FocusRequester? = null,
    forceFocused: Boolean? = null,
    cardWidth: Dp = 244.dp,
    focusedScale: Float = 1.07f,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    onFocused: ((VideoItem) -> Unit)? = null,
    onFocusLost: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val memory = LocalTvFocusMemory.current
    val focusRequester = tvRegisterFocusKey(memoryKey, externalFocusRequester ?: remember { FocusRequester() })
    // A screen driving focus from a single source (TV search) passes
    // forceFocused; its value wins over this card's remembered state,
    // which can stick if a blur callback is ever missed.
    val shownFocused = forceFocused ?: focused
    val showPreview = preview != null && preview.activeId == video.id && shownFocused

    // Root Box hosts the whole chain (TvSurface-style); content padding
    // lives on the inner Column. The explicit .focusable() before the
    // clickable below is load-bearing: programmatic requestFocus() grants
    // only in front of an explicit focusable element on this Compose
    // version — in front of clickable's implicit one it returns false
    // forever (verified on Sabrina with probe boxes).
    Box(
        modifier
            .then(if (cardWidth != Dp.Unspecified) Modifier.width(cardWidth) else Modifier)
            .tvFocusZoom(focusedScale) { isFocused ->
                val wasFocused = focused
                focused = isFocused
                if (isFocused) {
                    if (memoryKey != null && memory != null) memory.lastKey = memoryKey
                    onFocused?.invoke(video)
                    if (container != null && preview != null) preview.onFocus(scope, container, video, true)
                } else {
                    // onFocusChanged fires once on attach with false too;
                    // only a real gain→loss transition is a focus loss.
                    if (wasFocused) onFocusLost?.invoke()
                    if (container != null && preview != null) preview.onFocus(scope, container, video, false)
                }
            }
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = if (shownFocused) 3.dp else 0.dp,
                color = if (shownFocused) StreamTubeTheme.extra.brand else Color.Transparent,
                shape = RoundedCornerShape(16.dp),
            )
            .background(if (shownFocused) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.background)
            .focusRequester(focusRequester)
            .tvActivateOnCenter(onClick)
            // Explicit focusable BEFORE the clickable: on this Compose
            // version a requester in front of clickable's implicit
            // focusable never grants (verified on Sabrina — the same
            // request in front of an explicit focusable() grants).
            .focusable()
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            if (showPreview) {
                VideoSurface(player = preview!!.player, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)), captionAlign = LocalSettings.current.captionAlign)
            } else {
                AsyncImage(
                    model = video.thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }
            if (video.isLive) {
                Text(
                    "LIVE", fontSize = if (compact) 11.sp else 12.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    modifier = Modifier.align(Alignment.TopEnd).padding(if (compact) 6.dp else 8.dp)
                        .clip(RoundedCornerShape(6.dp)).background(StreamTubeTheme.extra.live).padding(horizontal = 7.dp, vertical = 3.dp),
                )
            } else if (video.durationSec > 0) {
                Text(
                    Format.duration(video.durationSec), fontSize = if (compact) 11.sp else 12.sp, color = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(if (compact) 6.dp else 8.dp)
                        .clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.80f)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (progress != null && progress > 0f && progress < 1f) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(5.dp).background(Color.White.copy(alpha = 0.30f))) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(5.dp).background(StreamTubeTheme.extra.brand))
                }
            }
        }
        Column(Modifier.fillMaxWidth().height(if (compact) 62.dp else 68.dp).padding(top = if (compact) 6.dp else 8.dp)) {
            Text(
                video.title,
                fontSize = if (compact) 14.sp else 15.sp,
                lineHeight = if (compact) 18.sp else 20.sp,
                fontWeight = if (shownFocused) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = if (shownFocused) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.88f),
            )
            Spacer(Modifier.height(if (compact) 2.dp else 3.dp))
            Text(
                listOfNotNull(
                    video.channelName.ifBlank { null },
                    video.viewCount.takeIf { it >= 0 }?.let { Format.views(LocalResources.current, it) },
                    video.uploadedText,
                ).joinToString(" • "),
                fontSize = if (compact) 11.5.sp else 12.sp,
                lineHeight = if (compact) 15.sp else 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (shownFocused) 1f else 0.72f),
            )
        }
        }
    }
}

/** Vertical Shorts card for the Home shelf. */
@Composable
fun TvShortCard(
    video: VideoItem,
    memoryKey: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val memory = LocalTvFocusMemory.current
    val focusRequester = tvFocusKey(memoryKey)
    Column(
        modifier
            .width(148.dp)
            .tvFocusZoom(1.06f) { isFocused ->
                focused = isFocused
                if (isFocused && memoryKey != null && memory != null) memory.lastKey = memoryKey
            }
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = if (focused) 3.dp else 0.dp,
                color = if (focused) StreamTubeTheme.extra.brand else Color.Transparent,
                shape = RoundedCornerShape(16.dp),
            )
            .padding(4.dp)
            .focusRequester(focusRequester)
            .focusable()
            .focusProperties { canFocus = false }
            .tvActivateOnCenter(onClick)
            .clickable(onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(9f / 16f)) {
            AsyncImage(
                model = video.thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Text(
                "Shorts", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = StreamTubeTheme.extra.onBrand,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                    .clip(RoundedCornerShape(6.dp)).background(StreamTubeTheme.extra.brand).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Text(
            video.title, fontSize = 16.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp, start = 2.dp, end = 2.dp).height(42.dp),
        )
    }
}

/** Circular channel avatar cell (Subscriptions row, channel headers). */
@Composable
fun TvChannelCircle(
    name: String,
    avatar: String?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier
            .width(112.dp)
            .tvFocusZoom(1.08f) { focused = it }
            .clip(RoundedCornerShape(16.dp))
            .padding(6.dp)
            // Explicit focusable before clickable (TvCard pattern): a requester
            // in the passed modifier only grants in front of it.
            .focusable()
            .focusProperties { canFocus = false }
            .tvActivateOnCenter(onClick)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AsyncImage(
            model = avatar,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(76.dp).clip(CircleShape)
                .border(if (focused) 3.dp else 0.dp, StreamTubeTheme.extra.brand, CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.height(8.dp))
        Text(name, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Wide list row (playlist tracks, search list results). */
@Composable
fun TvRowCard(
    video: VideoItem,
    indexLabel: String? = null,
    memoryKey: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val memory = LocalTvFocusMemory.current
    val focusRequester = tvFocusKey(memoryKey)
    Row(
        modifier
            .fillMaxWidth()
            .tvFocusZoom(1.02f) { isFocused ->
                focused = isFocused
                if (isFocused && memoryKey != null && memory != null) memory.lastKey = memoryKey
            }
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = if (focused) 3.dp else 0.dp,
                color = if (focused) StreamTubeTheme.extra.brand else Color.Transparent,
                shape = RoundedCornerShape(16.dp),
            )
            .background(if (focused) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
            .padding(10.dp)
            .focusRequester(focusRequester)
            .focusable()
            .tvActivateOnCenter(onClick)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (indexLabel != null) {
            Text(indexLabel, fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(44.dp))
        }
        Box(Modifier.width(220.dp).aspectRatio(16f / 9f)) {
            AsyncImage(
                model = video.thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            if (video.durationSec > 0) {
                Text(
                    Format.duration(video.durationSec), fontSize = 13.sp, color = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                        .clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = 0.82f)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(video.title, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(5.dp))
            Text(
                listOfNotNull(
                    video.channelName.ifBlank { null },
                    video.viewCount.takeIf { it >= 0 }?.let { Format.views(LocalResources.current, it) },
                    video.uploadedText,
                ).joinToString(" • "),
                fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * One horizontal shelf: title + focusable row. No focusRestorer: its
 * preview key handling eats the first Center press on a focused card
 * (verified on Sabrina — first press only "restored" focus, second
 * press opened the video). Return-focus after a detail uses the shell's
 * TvFocusMemory landing instead.
 */
@Composable
fun TvShelf(
    title: String,
    videos: List<VideoItem>,
    shelfKey: String,
    onClick: (VideoItem) -> Unit,
    onLoadMore: (() -> Unit)? = null,
    loadingMore: Boolean = false,
    firstItemFocusRequester: FocusRequester? = null,
    card: @Composable (video: VideoItem, modifier: Modifier, memoryKey: String?, click: () -> Unit) -> Unit,
) {
    if (videos.isEmpty()) return
    val rowFocus = remember { FocusRequester() }
    val rowState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val memory = LocalTvFocusMemory.current
    val focuserMap = remember { mutableMapOf<String, FocusRequester>() }
    val focusers = videos.mapIndexed { idx, v ->
        if (idx == 0 && firstItemFocusRequester != null) firstItemFocusRequester
        else focuserMap.getOrPut(v.id) { FocusRequester() }
    }
    LaunchedEffect(rowState, videos.size, onLoadMore) {
        if (onLoadMore == null) return@LaunchedEffect
        snapshotFlow { rowState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { lastVisible ->
                if (videos.isNotEmpty() && lastVisible >= videos.size - 4) {
                    onLoadMore()
                }
            }
    }
    Column {
        if (title.isNotBlank()) {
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
                Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
        }
        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            // Start padding leaves room for the focused card's scale-up so
            // the first card is not clipped by the row's left edge.
            contentPadding = PaddingValues(start = 14.dp, end = 48.dp),
            modifier = Modifier.focusRequester(rowFocus),
        ) {
            itemsIndexed(videos, key = { _, v -> v.id }) { index, video ->
                // Explicit Left/Right (see tvRowLeftRight): beam-search Left never
                // moves between shelf cards and escapes to TvApp's drawer handler.
                val itemModifier = Modifier
                    .focusRequester(focusers[index])
                    .onFocusChanged {
                        if ((it.isFocused || it.hasFocus) && onLoadMore != null && index >= videos.size - 4) {
                            onLoadMore()
                        }
                    }
                    .tvRowLeftRight(
                        prev = focusers.getOrNull(index - 1),
                        next = focusers.getOrNull(index + 1),
                        memory = memory,
                        onUnattachedPrev = if (index > 0) {
                            {
                                scope.launch {
                                    rowState.scrollToItem(index - 1)
                                    delay(16)
                                    runCatching { focusers[index - 1].requestFocus() }
                                }
                            }
                        } else null,
                        onUnattachedNext = if (index < videos.lastIndex) {
                            {
                                scope.launch {
                                    rowState.scrollToItem(index + 1)
                                    delay(16)
                                    runCatching { focusers[index + 1].requestFocus() }
                                }
                            }
                        } else null,
                    )
                card(video, itemModifier, if (index == 0) "$shelfKey:first" else null) {
                    onClick(video)
                }
            }
            if (loadingMore) {
                item(key = "$shelfKey:loading") {
                    Box(
                        Modifier.width(72.dp).height(140.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp, color = StreamTubeTheme.extra.brand)
                    }
                }
            }
        }
    }
}

/** Placeholder card matching [TvCard]'s footprint so shelves don't jump when data lands. */
@Composable
fun TvCardSkeleton(
    cardWidth: Dp = 244.dp,
    modifier: Modifier = Modifier,
) {
    Column(modifier.width(cardWidth).padding(6.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .shimmer(RoundedCornerShape(12.dp)),
        )
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth(0.9f).height(14.dp).shimmer(RoundedCornerShape(6.dp)))
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth(0.58f).height(12.dp).shimmer(RoundedCornerShape(6.dp)))
    }
}

/** One shelf placeholder: title bar + a row of skeleton cards. */
@Composable
fun TvShelfSkeleton(itemCount: Int = 4) {
    Column {
        Box(Modifier.padding(bottom = 18.dp).width(180.dp).height(20.dp).shimmer(RoundedCornerShape(6.dp)))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(itemCount) { TvCardSkeleton() }
        }
    }
}
