package com.valortube.android.ui.tv

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.valortube.android.AppContainer
import com.valortube.android.data.SearchFilter
import com.valortube.android.data.model.ChannelItem
import com.valortube.android.data.model.ContentItem
import com.valortube.android.data.model.PlaylistItem
import com.valortube.android.data.model.VideoItem
import com.valortube.android.util.Format
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * TV search, YouTube-shaped: keyboard/filter/suggestions column on the
 * left, results on the right with a live preview pane for the focused
 * result (thumbnail + title + channel/count) above the grid.
 */
@Composable
fun TvSearch(
    container: AppContainer,
    preview: TvPreviewHolder,
    initialQuery: String?,
    onPlay: (VideoItem, List<VideoItem>) -> Unit,
    onOpenChannel: (String, String?) -> Unit,
    onOpenPlaylist: (String) -> Unit,
) {
    var query by remember { mutableStateOf(initialQuery.orEmpty()) }
    var filter by remember { mutableStateOf(SearchFilter.All) }
    var results by remember { mutableStateOf<List<ContentItem>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var focusedItem by remember { mutableStateOf<ContentItem?>(null) }
    var firstGained by remember { mutableStateOf(false) }
    val recents by container.library.searches.collectAsState(initial = emptyList())
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val fieldFocus = tvFocusKey("search:field")
    // Held here and handed to the first result card, so the post-submit
    // landing requests focus directly instead of through the registry.
    val firstResultFocus = remember { FocusRequester() }

    fun submit(q: String = query, f: SearchFilter = filter) {
        if (q.isBlank()) return
        // ytm-rs submitAndUnfocus: dismiss keyboard, land on results. No
        // clearFocus first — the landing request below moves focus off
        // the field itself (which also hides the TV keyboard); clearing
        // to nowhere first would strand the remote during the request.
        keyboard?.hide()
        firstGained = false
        searching = true
        scope.launch {
            val items = runCatching { container.youtube.search(q, f).items }.getOrDefault(emptyList())
            results = items
            focusedItem = items.firstOrNull()
            searching = false
        }
    }

    LaunchedEffect(Unit) {
        if (initialQuery.isNullOrBlank()) runCatching { fieldFocus.requestFocus() }
        if (!initialQuery.isNullOrBlank()) submit(initialQuery, SearchFilter.All)
    }
    LaunchedEffect(results) {
        if (results.isNotEmpty()) {
            // Land on the first result (ytm-rs submitAndUnfocus). Retry
            // until the card's own gain confirms focus really stuck (an
            // early request can be dropped before the item is placed), or
            // the user lands on another card meanwhile.
            repeat(16) {
                delay(250)
                if (firstGained) return@LaunchedEffect
                val landed = focusedItem
                if (landed != null && landed.key != results.firstOrNull()?.key) return@LaunchedEffect
                // Grants only once the card node is placed; a throw/false
                // before that is dropped by runCatching and retried above.
                runCatching { firstResultFocus.requestFocus() }
            }
        }
    }
    LaunchedEffect(query) {
        if (query.isBlank()) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(350)
        suggestions = runCatching { container.youtube.suggestions(query.trim()) }.getOrDefault(emptyList()).take(8)
    }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            query = spoken
            submit(spoken, filter)
        }
    }

    val filterFocusers = remember { SearchFilter.entries.map { FocusRequester() } }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(280.dp).fillMaxHeight()) {
            Text("Search", fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search YouTube", fontSize = 19.sp) },
                singleLine = true,
                shape = RoundedCornerShape(30.dp),
                textStyle = TextStyle(fontSize = 21.sp),
                modifier = Modifier.fillMaxWidth().height(68.dp).focusRequester(fieldFocus),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { submit() }),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TvPill("Search") { submit() }
                if (query.isNotEmpty()) {
                    TvPill("Clear") {
                        query = ""
                        results = emptyList()
                        focusedItem = null
                        runCatching { fieldFocus.requestFocus() }
                    }
                }
                Box(
                    Modifier.size(58.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .focusable()
                        .tvActivateOnCenter {
                            runCatching {
                                voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Search YouTube")
                                })
                            }
                        }
                        .clickable {
                            runCatching {
                                voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Search YouTube")
                                })
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Mic, contentDescription = "Voice search", Modifier.size(29.dp))
                }
            }
            Spacer(Modifier.height(22.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(SearchFilter.entries, key = { it.contentFilter }) { f ->
                    val index = SearchFilter.entries.indexOf(f)
                    TvChip(
                        f.label,
                        selected = f == filter,
                        modifier = Modifier
                            .focusRequester(filterFocusers[index])
                            .tvRowLeftRight(filterFocusers.getOrNull(index - 1), filterFocusers.getOrNull(index + 1)),
                    ) {
                        filter = f
                        submit(query, f)
                    }
                }
            }
            if (query.isBlank() && recents.isNotEmpty()) {
                Spacer(Modifier.height(24.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Recent searches", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TvPill("Clear history") { scope.launch { container.library.clearSearches() } }
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(recents.map { it.query }, key = { it }) { q ->
                        var focused by remember { mutableStateOf(false) }
                        Box(
                            Modifier.fillMaxWidth()
                                .onFocusChanged { focused = it.isFocused }
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (focused) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .focusable()
                                .tvActivateOnCenter {
                                    query = q
                                    submit(q, filter)
                                }
                                .clickable {
                                    query = q
                                    submit(q, filter)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Text(q, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            } else if (suggestions.isNotEmpty()) {
                Spacer(Modifier.height(24.dp))
                Text("Suggestions", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(suggestions, key = { it }) { s ->
                        var focused by remember { mutableStateOf(false) }
                        Box(
                            Modifier.fillMaxWidth()
                                .onFocusChanged { focused = it.isFocused }
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (focused) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .focusable()
                                .tvActivateOnCenter {
                                    query = s
                                    submit(s, filter)
                                }
                                .clickable {
                                    query = s
                                    submit(s, filter)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Text(s, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.width(24.dp))

        Column(Modifier.weight(1f).fillMaxHeight()) {
            TvSearchPreview(item = focusedItem)
            Spacer(Modifier.height(14.dp))
            when {
                searching -> Text("Searching…", fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                results.isEmpty() -> Text(
                    "Type with the remote keyboard, tap the mic to speak, or pick a suggestion.",
                    fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> {
                    val videos = results.filterIsInstance<VideoItem>()
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(bottom = 48.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(results, key = { _, it -> it.key }) { index, item ->
                            when (item) {
                                is VideoItem -> TvCard(
                                    video = item,
                                    container = container,
                                    preview = preview,
                                    externalFocusRequester = if (index == 0) firstResultFocus else null,
                                    forceFocused = focusedItem?.key == item.key,
                                    cardWidth = 232.dp,
                                    onFocused = { focusedItem = it; if (index == 0) firstGained = true },
                                    onFocusLost = { if (focusedItem?.key == item.key) focusedItem = null },
                                    onClick = { onPlay(item, videos) },
                                )
                                is ChannelItem -> TvChannelResultRow(
                                    item,
                                    focusRequester = if (index == 0) firstResultFocus else null,
                                    forceFocused = focusedItem?.key == item.key,
                                    onFocused = { focusedItem = item; if (index == 0) firstGained = true },
                                    onFocusLost = { if (focusedItem?.key == item.key) focusedItem = null },
                                ) { onOpenChannel(item.url, item.name) }
                                is PlaylistItem -> TvPlaylistResult(
                                    item,
                                    focusRequester = if (index == 0) firstResultFocus else null,
                                    forceFocused = focusedItem?.key == item.key,
                                    onFocused = { focusedItem = item; if (index == 0) firstGained = true },
                                    onFocusLost = { if (focusedItem?.key == item.key) focusedItem = null },
                                ) { onOpenPlaylist(item.url) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TvChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .clip(RoundedCornerShape(20.dp))
            .background(
                when {
                    focused -> MaterialTheme.colorScheme.primary
                    selected -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant
                },
            )
            .tvActivateOnCenter(onClick)
            .focusable()
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, fontSize = 16.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
            color = when {
                focused -> MaterialTheme.colorScheme.onPrimary
                selected -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun TvSearchPreview(item: ContentItem?) {
    Box(
        Modifier.fillMaxWidth().height(124.dp).clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        when (item) {
            is VideoItem -> Row(Modifier.fillMaxSize()) {
                AsyncImage(
                    model = item.thumbnail, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxHeight().aspectRatio(16f / 9f),
                )
                Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.Center) {
                    Text(item.title, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        listOfNotNull(
                            item.channelName.ifBlank { null },
                            item.viewCount.takeIf { it >= 0 }?.let { Format.views(it) },
                            item.uploadedText,
                            item.durationSec.takeIf { it > 0 }?.let { Format.duration(it) },
                        ).joinToString(" • "),
                        fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            is ChannelItem -> Row(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = item.avatar, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface),
                )
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.name, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        listOfNotNull(
                            item.handle,
                            item.subscribers.takeIf { it >= 0 }?.let { Format.subscribers(it) },
                        ).joinToString(" • "),
                        fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            is PlaylistItem -> Row(Modifier.fillMaxSize()) {
                AsyncImage(
                    model = item.thumbnail, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxHeight().aspectRatio(16f / 9f),
                )
                Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.Center) {
                    Text(item.name, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        listOfNotNull(
                            item.uploader.ifBlank { null },
                            item.count.takeIf { it >= 0 }?.let { "$it videos" },
                        ).joinToString(" • "),
                        fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Focus a result to preview it here", fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TvChannelResultRow(item: ChannelItem, focusRequester: FocusRequester? = null, forceFocused: Boolean? = null, onFocused: () -> Unit, onFocusLost: () -> Unit = {}, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shownFocused = forceFocused ?: focused
    Row(
        Modifier.fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { if (it.isFocused) { focused = true; onFocused() } else { val was = focused; focused = false; if (was) onFocusLost() } }
            .focusable()
            .tvActivateOnCenter(onClick)
            .clickable(onClick = onClick)
            .clip(RoundedCornerShape(14.dp))
            .border(if (shownFocused) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = item.avatar, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(92.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, fontSize = 21.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    item.handle,
                    item.subscribers.takeIf { it >= 0 }?.let { Format.subscribers(it) },
                    item.videoCount.takeIf { it >= 0 }?.let { "$it videos" },
                ).joinToString(" • "),
                fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            )
        }
    }
}

@Composable
private fun TvPlaylistResult(item: PlaylistItem, focusRequester: FocusRequester? = null, forceFocused: Boolean? = null, onFocused: () -> Unit, onFocusLost: () -> Unit = {}, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shownFocused = forceFocused ?: focused
    Column(
        Modifier.fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { if (it.isFocused) { focused = true; onFocused() } else { val was = focused; focused = false; if (was) onFocusLost() } }
            .focusable()
            .tvActivateOnCenter(onClick)
            .clickable(onClick = onClick)
            .clip(RoundedCornerShape(14.dp))
            .border(if (shownFocused) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
            .padding(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            AsyncImage(
                model = item.thumbnail, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            )
            if (item.count >= 0) {
                Text(
                    "${item.count} videos", fontSize = 13.sp, color = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                        .clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = 0.82f)).padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
        }
        Text(item.name, fontSize = 18.sp, lineHeight = 23.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp).height(46.dp))
        Text(item.uploader, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}
