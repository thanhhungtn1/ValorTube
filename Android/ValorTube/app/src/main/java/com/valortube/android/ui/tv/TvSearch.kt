package com.valortube.android.ui.tv

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.valortube.android.AppContainer
import com.valortube.android.data.SearchFilter
import com.valortube.android.data.model.ChannelItem
import com.valortube.android.data.model.ContentItem
import com.valortube.android.data.model.PagedResult
import com.valortube.android.data.model.PlaylistItem
import com.valortube.android.data.model.VideoItem
import com.valortube.android.ui.theme.StreamTubeTheme
import com.valortube.android.util.Format
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.Page
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.unit.dp

private data class TvSuggestionItem(val query: String, val isHistory: Boolean) {
    val key: String get() = "${if (isHistory) "h" else "s"}:$query"
}

private class SearchLandingTracker {
    var pending = false
}

/**
 * TV search: compact top bar (field + Clear/Search/Mic) so the full screen
 * width is available for D-pad-reachable suggestions and a responsive
 * multi-column results grid with pagination.
 */
@Composable
fun TvSearch(
    container: AppContainer,
    preview: TvPreviewHolder?,
    initialQuery: String?,
    onPlay: (VideoItem, List<VideoItem>) -> Unit,
    onOpenChannel: (String, String?) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenDrawer: () -> Unit = {},
    searchLoader: suspend (String, SearchFilter) -> PagedResult<ContentItem> = { q, f -> container.youtube.search(q, f) },
    searchMoreLoader: suspend (String, SearchFilter, Page) -> PagedResult<ContentItem> = { q, f, p -> container.youtube.searchMore(q, f, p) },
    suggestionsLoader: suspend (String) -> List<String> = { q -> container.youtube.suggestions(q) },
) {
    var queryValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        val text = initialQuery.orEmpty()
        mutableStateOf(TextFieldValue(text, TextRange(text.length)))
    }
    val query = queryValue.text
    var filter by rememberSaveable { mutableStateOf(SearchFilter.All) }
    var submittedQuery by remember { mutableStateOf<String?>(null) }
    var showSuggestions by remember { mutableStateOf(initialQuery.isNullOrBlank()) }
    var results by remember { mutableStateOf<List<ContentItem>>(emptyList()) }
    var nextPage by remember { mutableStateOf<Page?>(null) }
    var searching by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var searchGeneration by remember { mutableIntStateOf(0) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }

    val recents by container.library.searches.collectAsState(initial = emptyList())
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val memory = LocalTvFocusMemory.current

    val fieldFocus = tvFocusKey("search:field")
    val clearBtnFocus = remember { FocusRequester() }
    val searchBtnFocus = remember { FocusRequester() }
    val micBtnFocus = remember { FocusRequester() }
    val clearHistoryFocus = remember { FocusRequester() }
    val filterFocusers = remember { SearchFilter.entries.map { FocusRequester() } }
    val firstResultFocus = remember { FocusRequester() }
    val suggestionRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val resultRequesters = remember { mutableMapOf<String, FocusRequester>() }

    val landing = remember { SearchLandingTracker() }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var loadMoreJob by remember { mutableStateOf<Job?>(null) }
    val gridState = rememberLazyGridState()
    val suggestionsListState = rememberLazyListState()

    fun submit(q: String = query, f: SearchFilter = filter) {
        val trimmed = q.trim()
        if (trimmed.isEmpty()) return
        keyboard?.hide()
        // Move focus to the persistent Search button before unmounting the
        // suggestion list or clearing results, so Compose never falls back to
        // onRequestFocusInDescendants onto the text field mid-transition.
        runCatching { searchBtnFocus.requestFocus() }
        searchJob?.cancel()
        loadMoreJob?.cancel()
        submittedQuery = trimmed
        showSuggestions = false
        searching = true
        loadingMore = false
        nextPage = null
        landing.pending = true
        searchGeneration++
        scope.launch { runCatching { container.library.addSearch(trimmed) } }
        searchJob = scope.launch {
            val page = runCatching { searchLoader(trimmed, f) }.getOrNull()
            results = page?.items?.distinctBy { it.key }.orEmpty()
            nextPage = page?.nextPage
            searching = false
            if (results.isNotEmpty()) gridState.scrollToItem(0)
        }
    }

    fun pickSuggestion(selected: String) {
        runCatching { searchBtnFocus.requestFocus() }
        queryValue = TextFieldValue(selected, TextRange(selected.length))
        submit(selected, filter)
    }

    fun loadMore() {
        val page = nextPage ?: return
        val q = submittedQuery ?: return
        if (loadingMore || searching) return
        loadingMore = true
        loadMoreJob = scope.launch {
            val more = runCatching { searchMoreLoader(q, filter, page) }.getOrNull()
            if (more != null) {
                val existing = results.mapTo(HashSet(results.size)) { it.key }
                val fresh = more.items.filter { existing.add(it.key) }
                if (fresh.isNotEmpty()) results = results + fresh
                nextPage = more.nextPage
            }
            loadingMore = false
        }
    }

    LaunchedEffect(Unit) {
        if (initialQuery.isNullOrBlank()) {
            runCatching { fieldFocus.requestFocus() }
        } else {
            submit(initialQuery, SearchFilter.All)
        }
    }

    // Land focus on the first result card after a fresh search finishes,
    // without stealing focus during pagination appends.
    LaunchedEffect(searchGeneration, results.isNotEmpty()) {
        if (searchGeneration == 0 || results.isEmpty() || showSuggestions) return@LaunchedEffect
        repeat(16) { attempt ->
            delay(if (attempt == 0) 60L else 150L)
            if (!landing.pending || showSuggestions) return@LaunchedEffect
            if (runCatching { firstResultFocus.requestFocus() }.getOrDefault(false)) {
                return@LaunchedEffect
            }
        }
    }

    LaunchedEffect(query, showSuggestions) {
        if (query.isBlank()) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        if (!showSuggestions) return@LaunchedEffect
        delay(200)
        suggestions = runCatching { suggestionsLoader(query.trim()) }
            .getOrDefault(emptyList())
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .take(8)
    }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            pickSuggestion(spoken)
        }
    }

    val launchVoice = {
        runCatching {
            voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Search YouTube")
            })
        }
        Unit
    }

    val suggestionItems = remember(query, recents, suggestions) {
        val cleanRecents = recents.map { it.query.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        if (query.isBlank()) {
            cleanRecents.take(10).map { TvSuggestionItem(it, isHistory = true) }
        } else {
            val trimmed = query.trim()
            val matchingRecents = cleanRecents
                .filter { it.contains(trimmed, ignoreCase = true) }
                .take(3)
                .map { TvSuggestionItem(it, isHistory = true) }
            val seen = matchingRecents.mapTo(HashSet(matchingRecents.size)) { it.query.lowercase() }
            val live = suggestions
                .filter { seen.add(it.lowercase()) }
                .take(8)
                .map { TvSuggestionItem(it, isHistory = false) }
            matchingRecents + live
        }
    }

    val showingSuggestionsPanel = showSuggestions || (results.isEmpty() && !searching && submittedQuery == null)

    fun moveDownFromTopBar(): Boolean {
        landing.pending = false
        if (showingSuggestionsPanel) {
            val first = suggestionItems.firstOrNull()
            if (first != null) {
                val req = suggestionRequesters[first.key]
                if (req != null && runCatching { req.requestFocus() }.getOrDefault(false)) {
                    return true
                }
                scope.launch {
                    suggestionsListState.scrollToItem(0)
                    runCatching { suggestionRequesters[first.key]?.requestFocus() }
                }
                return true
            }
            if (query.isBlank() && recents.isNotEmpty()) {
                return runCatching { clearHistoryFocus.requestFocus() }.getOrDefault(false)
            }
            return false
        }
        return runCatching { filterFocusers[filter.ordinal].requestFocus() }.getOrDefault(false)
    }

    BackHandler(enabled = showSuggestions && results.isNotEmpty()) {
        val prev = submittedQuery.orEmpty()
        queryValue = TextFieldValue(prev, TextRange(prev.length))
        showSuggestions = false
        landing.pending = true
        runCatching { firstResultFocus.requestFocus() }
    }

    Column(Modifier.fillMaxSize()) {
        // Row 1: Compact Top Search Bar
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = queryValue,
                onValueChange = { newVal ->
                    val textChanged = newVal.text != queryValue.text
                    queryValue = newVal
                    if (textChanged) {
                        showSuggestions = true
                        landing.pending = false
                    }
                },
                placeholder = { Text("Search YouTube", fontSize = 17.sp) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, Modifier.size(22.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(27.dp),
                textStyle = TextStyle(fontSize = 18.sp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = StreamTubeTheme.extra.brand,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .focusRequester(fieldFocus)
                    .onFocusChanged {
                        if (it.isFocused || it.hasFocus) {
                            memory?.lastKey = "search:field"
                            landing.pending = false
                        }
                    }
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.DirectionDown -> {
                                keyboard?.hide()
                                moveDownFromTopBar()
                                true
                            }
                            Key.DirectionUp -> true
                            Key.DirectionRight -> {
                                if (queryValue.selection.collapsed && queryValue.selection.end >= queryValue.text.length) {
                                    keyboard?.hide()
                                    val target = if (query.isNotEmpty()) clearBtnFocus else searchBtnFocus
                                    runCatching { target.requestFocus() }
                                    true
                                } else false
                            }
                            Key.DirectionLeft -> {
                                if (queryValue.selection.collapsed && queryValue.selection.start == 0) {
                                    val blocked = memory?.shouldBlockEdgeLeft(
                                        e.nativeKeyEvent.repeatCount,
                                        e.nativeKeyEvent.eventTime,
                                    ) ?: (e.nativeKeyEvent.repeatCount > 0)
                                    if (!blocked) {
                                        keyboard?.hide()
                                        onOpenDrawer()
                                    }
                                    true
                                } else false
                            }
                            Key.Enter, Key.NumPadEnter -> {
                                if (query.isNotBlank()) submit(query, filter)
                                true
                            }
                            Key.DirectionCenter -> {
                                keyboard?.show()
                                false
                            }
                            Key.Escape -> {
                                keyboard?.hide()
                                if (results.isNotEmpty()) {
                                    showSuggestions = false
                                    landing.pending = true
                                    runCatching { firstResultFocus.requestFocus() }
                                    true
                                } else {
                                    moveDownFromTopBar()
                                }
                            }
                            else -> false
                        }
                    },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
            )

            if (query.isNotEmpty()) {
                TvPill(
                    label = "Clear",
                    modifier = Modifier
                        .focusRequester(clearBtnFocus)
                        .tvRowLeftRight(fieldFocus, searchBtnFocus, memory)
                        .onPreviewKeyEvent { e ->
                            if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) {
                                moveDownFromTopBar()
                                true
                            } else false
                        },
                ) {
                    queryValue = TextFieldValue("")
                    results = emptyList()
                    submittedQuery = null
                    nextPage = null
                    showSuggestions = true
                    landing.pending = false
                    runCatching { fieldFocus.requestFocus() }
                }
            }

            TvPill(
                label = "Search",
                modifier = Modifier
                    .focusRequester(searchBtnFocus)
                    .tvRowLeftRight(if (query.isNotEmpty()) clearBtnFocus else fieldFocus, micBtnFocus, memory)
                    .onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) {
                            moveDownFromTopBar()
                            true
                        } else false
                    },
            ) { submit() }

            var micFocused by remember { mutableStateOf(false) }
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (micFocused) StreamTubeTheme.extra.brand else MaterialTheme.colorScheme.surfaceVariant)
                    .border(
                        width = if (micFocused) 2.dp else 0.dp,
                        color = if (micFocused) StreamTubeTheme.extra.onBrand.copy(alpha = 0.6f) else Color.Transparent,
                        shape = CircleShape,
                    )
                    .focusRequester(micBtnFocus)
                    .onFocusChanged { micFocused = it.isFocused || it.hasFocus }
                    .tvRowLeftRight(searchBtnFocus, null, memory)
                    .onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) {
                            moveDownFromTopBar()
                            true
                        } else false
                    }
                    .tvActivateOnCenter(launchVoice)
                    .focusable()
                    .focusProperties { canFocus = false }
                    .clickable(onClick = launchVoice),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Mic,
                    contentDescription = "Voice search",
                    tint = if (micFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (showingSuggestionsPanel) {
            if (suggestionItems.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().widthIn(max = 640.dp).padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (query.isBlank()) "Recent searches" else "Suggestions",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (query.isBlank() && recents.isNotEmpty()) {
                        TvPill(
                            label = "Clear history",
                            compact = true,
                            modifier = Modifier
                                .focusRequester(clearHistoryFocus)
                                .onPreviewKeyEvent { e ->
                                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (e.key) {
                                        Key.DirectionUp -> {
                                            runCatching { fieldFocus.requestFocus() }
                                            true
                                        }
                                        Key.DirectionLeft, Key.DirectionDown -> {
                                            val first = suggestionItems.firstOrNull()
                                            if (first != null) {
                                                runCatching { suggestionRequesters[first.key]?.requestFocus() }
                                                true
                                            } else false
                                        }
                                        else -> false
                                    }
                                },
                        ) {
                            scope.launch { container.library.clearSearches() }
                            runCatching { fieldFocus.requestFocus() }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                LazyColumn(
                    state = suggestionsListState,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize().widthIn(max = 640.dp),
                ) {
                    itemsIndexed(
                        items = suggestionItems,
                        key = { _, it -> it.key },
                        contentType = { _, it -> if (it.isHistory) "history" else "suggestion" },
                    ) { index, item ->
                        val req = suggestionRequesters.getOrPut(item.key) { FocusRequester() }
                        tvRegisterFocusKey("search:sugg:${item.key}", req)
                        var focused by remember { mutableStateOf(false) }
                        val annotated = remember(item.query, query) {
                            buildAnnotatedString {
                                val t = query.trim()
                                if (t.isNotEmpty() && item.query.startsWith(t, ignoreCase = true)) {
                                    append(item.query.substring(0, t.length))
                                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                        append(item.query.substring(t.length))
                                    }
                                } else {
                                    append(item.query)
                                }
                            }
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 42.dp)
                                .focusRequester(req)
                                .onFocusChanged {
                                    val now = it.isFocused || it.hasFocus
                                    focused = now
                                    if (now) {
                                        memory?.lastKey = "search:sugg:${item.key}"
                                        landing.pending = false
                                    }
                                }
                                .onPreviewKeyEvent { e ->
                                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (e.key) {
                                        Key.DirectionUp -> {
                                            if (index == 0) {
                                                runCatching { fieldFocus.requestFocus() }
                                                true
                                            } else {
                                                val prev = suggestionRequesters[suggestionItems[index - 1].key]
                                                prev != null && runCatching { prev.requestFocus() }.getOrDefault(false)
                                            }
                                        }
                                        Key.DirectionDown -> {
                                            if (index + 1 < suggestionItems.size) {
                                                val next = suggestionRequesters[suggestionItems[index + 1].key]
                                                next != null && runCatching { next.requestFocus() }.getOrDefault(false)
                                            } else true
                                        }
                                        Key.DirectionLeft -> {
                                            val blocked = memory?.shouldBlockEdgeLeft(
                                                e.nativeKeyEvent.repeatCount,
                                                e.nativeKeyEvent.eventTime,
                                            ) ?: (e.nativeKeyEvent.repeatCount > 0)
                                            if (!blocked) onOpenDrawer()
                                            true
                                        }
                                        Key.DirectionRight -> {
                                            if (query.isBlank() && recents.isNotEmpty()) {
                                                runCatching { clearHistoryFocus.requestFocus() }
                                            }
                                            true
                                        }
                                        else -> false
                                    }
                                }
                                .tvActivateOnCenter { pickSuggestion(item.query) }
                                .focusable()
                                .focusProperties { canFocus = false }
                                .clickable { pickSuggestion(item.query) }
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (focused) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .border(
                                    width = if (focused) 2.dp else 0.dp,
                                    color = if (focused) StreamTubeTheme.extra.brand else Color.Transparent,
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (item.isHistory) Icons.Outlined.History else Icons.Outlined.Search,
                                contentDescription = null,
                                tint = if (focused) StreamTubeTheme.extra.brand else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = annotated,
                                fontSize = 17.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (focused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
                    Text(
                        text = if (query.isBlank()) {
                            "Type with the remote keyboard, press the mic to speak, or pick a suggestion."
                        } else {
                            "Press Search or Enter to search for \"${query.trim()}\""
                        },
                        fontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        } else {
            // Results view: full-width filter chips + responsive multi-column grid
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SearchFilter.entries.forEachIndexed { index, f ->
                    tvRegisterFocusKey("search:filter:${f.contentFilter}", filterFocusers[index])
                    TvChip(
                        label = f.label,
                        selected = f == filter,
                        modifier = Modifier
                            .focusRequester(filterFocusers[index])
                            .onFocusChanged {
                                if (it.isFocused || it.hasFocus) {
                                    memory?.lastKey = "search:filter:${f.contentFilter}"
                                    landing.pending = false
                                }
                            }
                            .onPreviewKeyEvent { e ->
                                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (e.key) {
                                    Key.DirectionUp -> {
                                        runCatching { fieldFocus.requestFocus() }
                                        true
                                    }
                                    Key.DirectionDown -> {
                                        if (results.isNotEmpty()) {
                                            runCatching { firstResultFocus.requestFocus() }
                                            true
                                        } else false
                                    }
                                    else -> false
                                }
                            }
                            .tvRowLeftRight(
                                filterFocusers.getOrNull(index - 1),
                                filterFocusers.getOrNull(index + 1),
                                memory,
                            ),
                    ) {
                        filter = f
                        submit(submittedQuery ?: query, f)
                    }
                }
                Spacer(Modifier.weight(1f))
                val statusText = when {
                    searching -> "Searching…"
                    results.isNotEmpty() -> "${results.size}${if (nextPage != null) "+" else ""} results"
                    else -> null
                }
                if (statusText != null) {
                    Text(
                        text = statusText,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            val screenWidthDp = LocalConfiguration.current.screenWidthDp
            val columnCount = when {
                screenWidthDp >= 872 -> 4
                screenWidthDp >= 652 -> 3
                else -> 2
            }

            when {
                searching && results.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Searching…", fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                !searching && results.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "No results found for \"${submittedQuery.orEmpty()}\".",
                        fontSize = 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> {
                    LaunchedEffect(gridState, results.size, nextPage) {
                        if (nextPage == null) return@LaunchedEffect
                        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                            .collect { lastVisible ->
                                if (results.isNotEmpty() && lastVisible >= results.size - columnCount * 2) {
                                    loadMore()
                                }
                            }
                    }

                    val videos = remember(results) { results.filterIsInstance<VideoItem>() }
                    val lastRow = results.lastIndex / columnCount

                    fun requesterAt(idx: Int): FocusRequester? {
                        val target = results.getOrNull(idx) ?: return null
                        return if (idx == 0) firstResultFocus else resultRequesters[target.key]
                    }

                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(columnCount),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 36.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(
                            items = results,
                            key = { _, it -> it.key },
                            contentType = { _, it ->
                                when (it) {
                                    is VideoItem -> "video"
                                    is ChannelItem -> "channel"
                                    is PlaylistItem -> "playlist"
                                }
                            },
                        ) { index, item ->
                            val col = index % columnCount
                            val row = index / columnCount
                            val req = if (index == 0) firstResultFocus else resultRequesters.getOrPut(item.key) { FocusRequester() }
                            val memKey = "search:result:${item.key}"

                            val gridNavModifier = Modifier.onPreviewKeyEvent { e ->
                                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (e.key) {
                                    Key.DirectionLeft -> if (col > 0) {
                                        memory?.recordLeftStep(e.nativeKeyEvent.eventTime)
                                        requesterAt(index - 1)?.let { runCatching { it.requestFocus() } }
                                        true
                                    } else {
                                        val blocked = memory?.shouldBlockEdgeLeft(
                                            e.nativeKeyEvent.repeatCount,
                                            e.nativeKeyEvent.eventTime,
                                        ) ?: (e.nativeKeyEvent.repeatCount > 0)
                                        if (!blocked) onOpenDrawer()
                                        true
                                    }
                                    Key.DirectionRight -> if (col < columnCount - 1 && index + 1 < results.size) {
                                        requesterAt(index + 1)?.let { runCatching { it.requestFocus() } }
                                        true
                                    } else true
                                    Key.DirectionUp -> if (row == 0) {
                                        runCatching { filterFocusers[filter.ordinal].requestFocus() }
                                        true
                                    } else {
                                        val target = requesterAt(index - columnCount)
                                        target != null && runCatching { target.requestFocus() }.getOrDefault(false)
                                    }
                                    Key.DirectionDown -> if (row < lastRow) {
                                        val targetIdx = (index + columnCount).coerceAtMost(results.lastIndex)
                                        val target = requesterAt(targetIdx)
                                        target != null && runCatching { target.requestFocus() }.getOrDefault(false)
                                    } else {
                                        loadMore()
                                        true
                                    }
                                    else -> false
                                }
                            }

                            when (item) {
                                is VideoItem -> TvCard(
                                    video = item,
                                    container = container,
                                    preview = preview,
                                    memoryKey = memKey,
                                    externalFocusRequester = req,
                                    cardWidth = Dp.Unspecified,
                                    focusedScale = 1.05f,
                                    compact = true,
                                    modifier = Modifier.fillMaxWidth().then(gridNavModifier),
                                    onFocused = { landing.pending = false },
                                    onClick = { onPlay(item, videos) },
                                )
                                is ChannelItem -> TvChannelGridCard(
                                    item = item,
                                    memoryKey = memKey,
                                    focusRequester = req,
                                    modifier = Modifier.fillMaxWidth().then(gridNavModifier),
                                    onFocused = { landing.pending = false },
                                    onClick = { onOpenChannel(item.url, item.name) },
                                )
                                is PlaylistItem -> TvPlaylistGridCard(
                                    item = item,
                                    memoryKey = memKey,
                                    focusRequester = req,
                                    modifier = Modifier.fillMaxWidth().then(gridNavModifier),
                                    onFocused = { landing.pending = false },
                                    onClick = { onOpenPlaylist(item.url) },
                                )
                            }
                        }

                        if (loadingMore) {
                            item(
                                key = "loading-more",
                                contentType = "loading",
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                Box(
                                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "Loading more…",
                                        fontSize = 15.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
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
                    focused -> StreamTubeTheme.extra.brand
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
                focused -> StreamTubeTheme.extra.onBrand
                selected -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun TvSearchGridCardShell(
    title: String,
    subtitle: String,
    memoryKey: String?,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    titleWeightUnfocused: FontWeight = FontWeight.Normal,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    artwork: @Composable BoxScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val memory = LocalTvFocusMemory.current
    tvRegisterFocusKey(memoryKey, focusRequester)

    Box(
        modifier
            .tvFocusZoom(1.05f) { now ->
                focused = now
                if (now) {
                    if (memoryKey != null && memory != null) memory.lastKey = memoryKey
                    onFocused()
                }
            }
            .clip(RoundedCornerShape(14.dp))
            .border(
                width = if (focused) 3.dp else 0.dp,
                color = if (focused) StreamTubeTheme.extra.brand else Color.Transparent,
                shape = RoundedCornerShape(14.dp),
            )
            .background(if (focused) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.background)
            .focusRequester(focusRequester)
            .tvActivateOnCenter(onClick)
            .focusable()
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(6.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                artwork()
            }
            Column(Modifier.fillMaxWidth().height(62.dp).padding(top = 6.dp)) {
                Text(
                    title,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = if (focused) FontWeight.SemiBold else titleWeightUnfocused,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = if (focused) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.88f),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (focused) 1f else 0.72f),
                )
            }
        }
    }
}

@Composable
private fun TvChannelGridCard(
    item: ChannelItem,
    memoryKey: String?,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
) {
    val res = LocalResources.current
    val subtitle = remember(item, res) {
        listOfNotNull(
            item.handle,
            item.subscribers.takeIf { it >= 0 }?.let { Format.subscribers(res, it) },
            item.videoCount.takeIf { it >= 0 }?.let { "$it videos" },
        ).joinToString(" • ").ifBlank { "Channel" }
    }
    TvSearchGridCardShell(
        title = item.name,
        subtitle = subtitle,
        memoryKey = memoryKey,
        focusRequester = focusRequester,
        modifier = modifier,
        titleWeightUnfocused = FontWeight.Medium,
        onFocused = onFocused,
        onClick = onClick,
    ) {
        AsyncImage(
            model = item.avatar,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .align(Alignment.Center)
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface),
        )
        Text(
            "CHANNEL",
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Color.Black.copy(alpha = 0.82f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun TvPlaylistGridCard(
    item: PlaylistItem,
    memoryKey: String?,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
) {
    TvSearchGridCardShell(
        title = item.name,
        subtitle = item.uploader.ifBlank { "Playlist" },
        memoryKey = memoryKey,
        focusRequester = focusRequester,
        modifier = modifier,
        onFocused = onFocused,
        onClick = onClick,
    ) {
        AsyncImage(
            model = item.thumbnail,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Text(
            text = if (item.count >= 0) "${item.count} videos" else "PLAYLIST",
            fontSize = 11.sp,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Color.Black.copy(alpha = 0.82f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
