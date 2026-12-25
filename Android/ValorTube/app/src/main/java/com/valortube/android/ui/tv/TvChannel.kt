package com.valortube.android.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.valortube.android.AppContainer
import com.valortube.android.data.model.ChannelItem
import com.valortube.android.data.model.ContentItem
import com.valortube.android.data.model.PlaylistItem
import com.valortube.android.data.model.VideoItem
import com.valortube.android.ui.components.shimmer
import com.valortube.android.ui.theme.StreamTubeTheme
import com.valortube.android.util.Format
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.focusRequester

/**
 * Channel page: banner + identity header with Subscribe, tab pills
 * (Home/Videos/Shorts/… from the channel's own tab list) and a card grid.
 * Landing focus is the Subscribe button ("channel:subscribe").
 */
@Composable
fun TvChannelPage(
    container: AppContainer,
    url: String,
    preview: TvPreviewHolder,
    onPlay: (VideoItem, List<VideoItem>) -> Unit,
    onOpenChannel: (String, String?) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onToast: (String) -> Unit,
) {
    var retryKey by remember(url) { mutableStateOf(0) }
    var loadFailed by remember(url) { mutableStateOf(false) }
    val details by produceState<com.valortube.android.data.model.ChannelDetails?>(null, url, retryKey) {
        loadFailed = false
        value = runCatching { container.youtube.channel(url) }
            .onFailure { loadFailed = true }
            .getOrNull()
    }
    val d = details
    if (d == null) {
        if (loadFailed) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Couldn't load this channel.", fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(20.dp))
                    TvPill("Retry") { retryKey++ }
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().padding(bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Box(Modifier.fillMaxWidth().height(210.dp).shimmer(RoundedCornerShape(16.dp)))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(104.dp).shimmer(CircleShape))
                    Spacer(Modifier.width(24.dp))
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.width(280.dp).height(28.dp).shimmer(RoundedCornerShape(8.dp)))
                        Spacer(Modifier.height(12.dp))
                        Box(Modifier.width(200.dp).height(18.dp).shimmer(RoundedCornerShape(8.dp)))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    repeat(4) { TvCardSkeleton() }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    repeat(4) { TvCardSkeleton() }
                }
            }
        }
        return
    }
    var tabIndex by remember(url) { mutableStateOf(0) }
    // Every tab (including the first/Home tab) loads through its handler,
    // the same flow the phone ChannelScreen's Pager uses.
    val tabItems by produceState<List<ContentItem>>(emptyList(), url, tabIndex) {
        val handler = d.tabs.getOrNull(tabIndex)?.handler
        value = if (handler != null) {
            runCatching { container.youtube.channelTab(handler).items }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
    }
    val scope = rememberCoroutineScope()
    val subscribed by container.library.isSubscribed(url).collectAsState(initial = false)
    val subscribeFocus = tvFocusKey("channel:subscribe")
    val videos = tabItems.filterIsInstance<VideoItem>()

    BoxWithConstraints(Modifier.fillMaxSize()) {
    val gridColumns = ((maxWidth - 20.dp) / 264.dp).toInt().coerceIn(3, 6)
    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        contentPadding = PaddingValues(bottom = 48.dp),
    ) {
        item(key = "banner") {
            AsyncImage(
                model = d.banner ?: d.avatar,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        }
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = d.avatar, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(104.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Spacer(Modifier.width(24.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(d.name, fontSize = 34.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (d.verified) {
                            Spacer(Modifier.width(10.dp))
                            Icon(Icons.Filled.Verified, contentDescription = "Verified", Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(
                        listOfNotNull(d.handle, d.subscribers.takeIf { it >= 0 }?.let { Format.subscribers(LocalResources.current, it) }).joinToString(" • "),
                        fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (d.description.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(d.description, fontSize = 16.sp, lineHeight = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.width(24.dp))
                TvActionPill(
                    label = if (subscribed) "Subscribed" else "Subscribe",
                    icon = if (subscribed) Icons.Filled.Check else null,
                    active = subscribed,
                    modifier = Modifier.focusRequester(subscribeFocus),
                    onClick = {
                        scope.launch {
                            val msg = container.engagement.subscribe(url, d.name, d.avatar, !subscribed)
                            if (msg != null) onToast(msg)
                        }
                    },
                )
            }
        }
        if (d.tabs.isNotEmpty()) {
            item(key = "tabs") {
                val tabFocusers = remember(d.tabs) { d.tabs.map { FocusRequester() } }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(d.tabs, key = { _, it -> it.name }) { index, tab ->
                        val selected = d.tabs[tabIndex] == tab
                        TvChip(
                            label = tab.name,
                            selected = selected,
                            modifier = Modifier
                                .focusRequester(tabFocusers[index])
                                .tvRowLeftRight(tabFocusers.getOrNull(index - 1), tabFocusers.getOrNull(index + 1)),
                            onClick = { tabIndex = d.tabs.indexOf(tab) },
                        )
                    }
                }
            }
        }
        // Responsive grid: 3 columns on small TV panels up to 6 on 1080p/4K.
        val rows = tabItems.chunked(gridColumns)
        rows.forEachIndexed { rowIndex, row ->
            item(key = "row:$tabIndex:$rowIndex") {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    row.forEach { item ->
                        when (item) {
                            is VideoItem -> TvCard(
                                video = item, container = container, preview = preview,
                                memoryKey = if (rowIndex == 0 && row.first() == item) "channel:first" else null,
                                onClick = { onPlay(item, videos) },
                            )
                            is PlaylistItem -> TvPlaylistTile(item) { onOpenPlaylist(item.url) }
                            is ChannelItem -> TvChannelCircle(item.name, item.avatar) { onOpenChannel(item.url, item.name) }
                        }
                    }
                }
            }
        }
        if (tabItems.isEmpty()) {
            item(key = "empty") {
                Text("Nothing here yet.", fontSize = 19.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    }
    androidx.compose.runtime.LaunchedEffect(d) {
        runCatching { subscribeFocus.requestFocus() }
    }
}

@Composable
private fun TvPlaylistTile(item: PlaylistItem, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier.width(244.dp)
            .tvFocusZoom(1.06f) { focused = it }
            .clip(RoundedCornerShape(14.dp))
            .border(
                width = if (focused) 3.dp else 0.dp,
                color = if (focused) StreamTubeTheme.extra.brand else Color.Transparent,
                shape = RoundedCornerShape(14.dp),
            )
            .background(if (focused) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
            .padding(6.dp)
            .focusable()
            .tvActivateOnCenter(onClick)
            .clickable(onClick = onClick),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AsyncImage(
                model = item.thumbnail, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (item.count >= 0) {
                Text(
                    "${item.count} videos", fontSize = 13.sp, color = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.82f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
        }
        Text(item.name, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp).height(42.dp))
        Text(item.uploader, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** Remote playlist page (by URL): sticky hero + numbered rows. */
@Composable
fun TvPlaylistPage(
    container: AppContainer,
    url: String,
    onPlay: (VideoItem, List<VideoItem>) -> Unit,
    onOpenChannel: (String, String?) -> Unit,
    onToast: (String) -> Unit,
) {
    val details by produceState<com.valortube.android.data.model.PlaylistDetails?>(null, url) {
        value = runCatching { container.youtube.playlist(url) }.getOrNull()
    }
    val d = details ?: run {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Loading playlist…", fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    TvPlaylistLayout(
        title = d.name,
        subtitle = listOfNotNull(
            d.uploader.ifBlank { null },
            d.count.takeIf { it >= 0 }?.let { "$it videos" },
        ).joinToString(" • "),
        description = d.description,
        coverUrl = d.thumbnail ?: d.items.firstOrNull()?.thumbnail,
        videos = d.items,
        onPlay = onPlay,
        onSubtitleClick = d.uploaderUrl?.let { u -> { onOpenChannel(u, d.uploader) } },
    )
}

/** Local (library) playlist page by database id. */
@Composable
fun TvLocalPlaylistPage(
    container: AppContainer,
    id: Long,
    onPlay: (VideoItem, List<VideoItem>) -> Unit,
) {
    val videos by produceState<List<VideoItem>>(emptyList(), id) {
        value = runCatching { container.library.playlistVideos(id).first() }.getOrDefault(emptyList()).map { it.toVideo() }
    }
    val summaries by container.library.playlists.collectAsState(initial = emptyList())
    val summary = summaries.firstOrNull { it.id == id }
    TvPlaylistLayout(
        title = summary?.name ?: "Playlist",
        subtitle = "${videos.size} videos",
        description = "",
        coverUrl = summary?.thumbnail ?: videos.firstOrNull()?.thumbnail,
        videos = videos,
        onPlay = onPlay,
        onSubtitleClick = null,
    )
}

@Composable
private fun TvPlaylistLayout(
    title: String,
    subtitle: String,
    description: String,
    coverUrl: String?,
    videos: List<VideoItem>,
    onPlay: (VideoItem, List<VideoItem>) -> Unit,
    onSubtitleClick: (() -> Unit)?,
) {
    val playFocus = tvFocusKey("playlist:play")
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { playFocus.requestFocus() } }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(280.dp).fillMaxHeight().padding(end = 24.dp)) {
            AsyncImage(
                model = coverUrl, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Spacer(Modifier.height(16.dp))
            Text(title, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            if (onSubtitleClick != null) {
                var subFocused by remember { mutableStateOf(false) }
                Text(
                    subtitle, fontSize = 16.sp, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (subFocused) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                        .onFocusChanged { subFocused = it.isFocused }
                        .focusable()
                        .tvActivateOnCenter(onSubtitleClick)
                        .clickable(onClick = onSubtitleClick)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            } else {
                Text(subtitle, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (description.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(description, fontSize = 16.sp, lineHeight = 23.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvPill("Play", modifier = Modifier.focusRequester(playFocus)) {
                    videos.firstOrNull()?.let { onPlay(it, videos) }
                }
                TvPill("Shuffle") {
                    val shuffled = videos.shuffled()
                    shuffled.firstOrNull()?.let { onPlay(it, shuffled) }
                }
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 48.dp),
        ) {
            itemsIndexed(videos, key = { _, v -> v.id }) { index, video ->
                TvRowCard(
                    video = video,
                    indexLabel = "${index + 1}",
                    memoryKey = if (index == 0) "playlist:first" else null,
                    onClick = { onPlay(video, videos) },
                )
            }
            if (videos.isEmpty()) {
                item { Text("This playlist is empty.", fontSize = 19.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}
