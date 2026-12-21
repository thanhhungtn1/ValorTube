package com.valortube.android.ui.screens.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.valortube.android.AppContainer
import com.valortube.android.data.db.AppDatabase
import com.valortube.android.data.model.PagedResult
import com.valortube.android.data.model.VideoItem
import com.valortube.android.ui.LocalActions
import com.valortube.android.ui.LocalContainer
import com.valortube.android.ui.Pager
import com.valortube.android.ui.components.BackTopBar
import com.valortube.android.ui.components.ErrorState
import com.valortube.android.ui.components.OnNearEnd
import com.valortube.android.ui.components.PlaylistThumb
import com.valortube.android.ui.components.RefreshBox
import com.valortube.android.ui.components.StateMessage
import com.valortube.android.ui.components.VideoRow
import com.valortube.android.ui.components.VideoRowSkeleton
import com.valortube.android.ui.describe
import com.valortube.android.util.Format
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.Page

private val WATCH_LATER_URL = Regex("(?:[?&]list=WL(?:&|$)|/VLWL(?:$|[/?#])|^VLWL$)", RegexOption.IGNORE_CASE)

internal fun isWatchLaterPlaylistUrl(url: String): Boolean = WATCH_LATER_URL.containsMatchIn(url)

class WatchLaterViewModel(private val c: AppContainer) : ViewModel() {
    val pager = Pager<VideoItem>(
        viewModelScope,
        first = {
            c.account.watchLaterPage(null).let { PagedResult(it.items.filterIsInstance<VideoItem>(), it.continuation?.let(::Page)) }
        },
        more = { p ->
            c.account.watchLaterPage(p.url).let { PagedResult(it.items.filterIsInstance<VideoItem>(), it.continuation?.let(::Page)) }
        },
        dedupeKey = { it.id },
    )
    val progress = c.library.progress.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    private val _removedIds = MutableStateFlow<Set<String>>(emptySet())
    val removedIds = _removedIds.asStateFlow()

    fun ensureLoaded() {
        if (c.account.signedIn) pager.load()
    }

    fun refresh() {
        if (c.account.signedIn) {
            _removedIds.value = emptySet()
            pager.load(refresh = true)
        }
    }

    fun hideOptimistically(id: String) {
        _removedIds.update { it + id }
    }

    fun unhide(id: String) {
        _removedIds.update { it - id }
    }

    suspend fun removeFromYouTube(video: VideoItem): String? {
        hideOptimistically(video.id)
        return try {
            c.account.setWatchLater(video.id, false)
            c.library.removeFromPlaylist(AppDatabase.WATCH_LATER, video.id)
            null
        } catch (e: Exception) {
            unhide(video.id)
            describe(e)
        }
    }

    suspend fun restoreToYouTube(video: VideoItem): String? {
        unhide(video.id)
        return try {
            c.account.setWatchLater(video.id, true)
            c.library.addToPlaylist(AppDatabase.WATCH_LATER, video)
            null
        } catch (e: Exception) {
            describe(e)
        }
    }
}

/**
 * Live paginated Watch later screen backed by YouTube's `VLWL` playlist when
 * signed in, with access to local Watch later items saved on this device.
 */
@Composable
fun WatchLaterScreen() {
    val c = LocalContainer.current
    val actions = LocalActions.current
    val account by c.account.account.collectAsState(null)
    val webExpired by c.account.webExpired.collectAsState()
    val playlists by c.library.playlists.collectAsState(emptyList())
    val localCount = playlists.firstOrNull { it.id == AppDatabase.WATCH_LATER }?.count ?: 0
    val vm: WatchLaterViewModel = viewModel { WatchLaterViewModel(c) }
    val state by vm.pager.state.collectAsState()
    val progress by vm.progress.collectAsState()
    val removedIds by vm.removedIds.collectAsState()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var shuffling by remember { mutableStateOf(false) }

    LaunchedEffect(account?.name, account?.handle) {
        if (account != null) vm.ensureLoaded()
    }

    val visibleItems = remember(state.items, removedIds) {
        if (removedIds.isEmpty()) state.items else state.items.filterNot { it.id in removedIds }
    }
    listState.OnNearEnd { vm.pager.loadMore() }

    Column(Modifier.fillMaxSize()) {
        BackTopBar(if (account != null && listState.firstVisibleItemIndex > 0) "Watch later" else "") {
            if (localCount > 0) {
                IconButton(onClick = { actions.openLocalPlaylist(AppDatabase.WATCH_LATER) }) {
                    Icon(Icons.Outlined.Devices, "On this device ($localCount)")
                }
            }
        }
        if (account == null) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                StateMessage(
                    Icons.Outlined.WatchLater,
                    "Watch later",
                    "Sign in with Google or TV to view and edit your YouTube Watch later playlist.",
                    actionLabel = "Sign in",
                    onAction = { actions.openAccount() },
                )
                OutlinedButton(
                    onClick = { actions.openLocalPlaylist(AppDatabase.WATCH_LATER) },
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Text(
                        if (localCount > 0) "Watch later on this device ($localCount)"
                        else "Watch later on this device",
                    )
                }
            }
            return@Column
        }

        RefreshBox(state.refreshing, { vm.refresh() }, 0.dp, Modifier.fillMaxSize()) {
            when {
                state.loading && visibleItems.isEmpty() -> Column {
                    Column(Modifier.padding(16.dp)) {
                        Box(Modifier.fillMaxWidth().height(190.dp))
                    }
                    repeat(4) { VideoRowSkeleton() }
                }
                state.error != null && visibleItems.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        ErrorState(state.error!!, onRetry = { vm.refresh() })
                        if (webExpired) {
                            OutlinedButton(onClick = { actions.openAccount() }, shape = RoundedCornerShape(20.dp)) {
                                Text("Sign in again")
                            }
                        }
                        if (localCount > 0) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = { actions.openLocalPlaylist(AppDatabase.WATCH_LATER) }, shape = RoundedCornerShape(20.dp)) {
                                Text("Watch later on this device ($localCount)")
                            }
                        }
                    }
                }
                else -> LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
                    item(key = "header") {
                        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
                            PlaylistThumb(
                                visibleItems.firstOrNull()?.thumbnail,
                                visibleItems.size.toLong(),
                                Modifier.fillMaxWidth(),
                                RoundedCornerShape(12.dp),
                            )
                            Spacer(Modifier.height(14.dp))
                            Text("Watch later", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            val dur = visibleItems.sumOf { it.durationSec }
                            Text(
                                Format.meta(
                                    account?.name ?: "YouTube",
                                    if (state.endReached) "${visibleItems.size} videos" else "${visibleItems.size}+ videos",
                                    if (dur > 0) Format.duration(dur) else null,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(14.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { visibleItems.firstOrNull()?.let { actions.playVideo(it, visibleItems, "Watch later") } },
                                    enabled = visibleItems.isNotEmpty(),
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(20.dp),
                                ) {
                                    Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Play all")
                                }
                                FilledTonalButton(
                                    onClick = {
                                        if (visibleItems.isEmpty() || shuffling) return@FilledTonalButton
                                        shuffling = true
                                        val picked = visibleItems.shuffled()
                                        shuffling = false
                                        picked.firstOrNull()?.let { actions.playVideo(it, picked, "Watch later") }
                                    },
                                    enabled = visibleItems.isNotEmpty(),
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(20.dp),
                                ) {
                                    Icon(Icons.Outlined.Shuffle, null, Modifier.size(20.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Shuffle")
                                }
                            }
                            if (localCount > 0) {
                                Spacer(Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = { actions.openLocalPlaylist(AppDatabase.WATCH_LATER) },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp),
                                ) {
                                    Text("Watch later on this device ($localCount)")
                                }
                            }
                        }
                    }
                    if (state.loaded && visibleItems.isEmpty()) {
                        item(key = "empty") {
                            StateMessage(Icons.Outlined.WatchLater, "No videos in Watch later", "Videos saved to Watch later on any device will appear here.")
                        }
                    }
                    itemsIndexed(visibleItems, key = { _, v -> v.id }) { i, v ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                VideoRow(
                                    v,
                                    progress = progress[v.id] ?: 0f,
                                    queue = visibleItems,
                                    queueTitle = "Watch later",
                                    leading = {
                                        Text(
                                            "${i + 1}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.width(24.dp),
                                        )
                                    },
                                )
                            }
                            IconButton(
                                onClick = {
                                    c.scope.launch {
                                        val err = vm.removeFromYouTube(v)
                                        if (err != null) {
                                            actions.toast("Couldn't remove: $err")
                                        } else {
                                            actions.toast("Removed from Watch later", "Undo") {
                                                c.scope.launch {
                                                    val undoErr = vm.restoreToYouTube(v)
                                                    if (undoErr != null) actions.toast("Couldn't undo: $undoErr")
                                                }
                                            }
                                        }
                                    }
                                },
                            ) {
                                Icon(Icons.Outlined.Close, "Remove from Watch later", Modifier.size(20.dp))
                            }
                        }
                    }
                    if (state.loadingMore) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(28.dp))
                            }
                        }
                    }
                    if (state.moreError != null) {
                        item {
                            ErrorState(state.moreError!!, onRetry = { vm.pager.retryMore() })
                        }
                    }
                }
            }
        }
    }
}
