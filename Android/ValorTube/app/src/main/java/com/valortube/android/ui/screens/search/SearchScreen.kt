package com.valortube.android.ui.screens.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.CallMade
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.valortube.android.data.innertube.SearchFilters
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.valortube.android.AppContainer
import com.valortube.android.data.ContentFilter
import com.valortube.android.data.SearchFilter
import com.valortube.android.data.model.ChannelItem
import com.valortube.android.data.model.ContentItem
import com.valortube.android.data.model.PlaylistItem
import com.valortube.android.data.model.VideoItem
import com.valortube.android.ui.AppActions
import com.valortube.android.ui.ListState
import com.valortube.android.ui.LocalActions
import com.valortube.android.ui.LocalContainer
import com.valortube.android.ui.LocalFormFactor
import com.valortube.android.ui.FormFactor
import com.valortube.android.ui.Pager
import com.valortube.android.ui.components.ChannelRow
import com.valortube.android.ui.components.ChipRow
import com.valortube.android.ui.components.ErrorState
import com.valortube.android.ui.components.OnNearEnd
import com.valortube.android.ui.components.PlaylistRow
import com.valortube.android.ui.components.StateMessage
import com.valortube.android.ui.components.VideoCard
import com.valortube.android.ui.components.VideoCardSkeleton
import com.valortube.android.ui.components.VideoRow
import com.valortube.android.ui.theme.StreamTubeTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import com.valortube.android.ui.LocalSettings
import com.valortube.android.ui.focusClickable

/** Where a submitted search looks (ytm-rs scope chips, adapted). */
enum class SearchScope(val label: String) { Everywhere("Everywhere"), Library("Your library") }

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(private val c: AppContainer) : ViewModel() {
    val input = MutableStateFlow("")
    val suggestions: StateFlow<List<String>> = input.debounce(180).mapLatest { q ->
        runCatching { c.youtube.suggestions(q.trim()) }.getOrDefault(emptyList())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val history = c.library.searches.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _submitted = MutableStateFlow<String?>(null)
    val submitted: StateFlow<String?> = _submitted.asStateFlow()
    private val _filter = MutableStateFlow(SearchFilter.All)
    val filter: StateFlow<SearchFilter> = _filter.asStateFlow()
    private val _filters = MutableStateFlow(SearchFilters())
    /** The "Search filters" sheet: sort, upload date, type, duration and features. */
    val filters: StateFlow<SearchFilters> = _filters.asStateFlow()
    private var pager: Pager<ContentItem>? = null
    private val _results = MutableStateFlow(ListState<ContentItem>())
    val results: StateFlow<ListState<ContentItem>> = _results.asStateFlow()
    private var collectJob: kotlinx.coroutines.Job? = null

    val contentFilter = combine(c.settings.settings, c.library.blocked) { s, b -> ContentFilter(s, b.map { it.url }.toSet(), emptySet()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val progress = c.library.progress.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _scope = MutableStateFlow(SearchScope.Everywhere)
    val scope: StateFlow<SearchScope> = _scope.asStateFlow()
    val signedIn = c.account.account.map { it != null }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private val _scoped = MutableStateFlow<List<ContentItem>>(emptyList())
    /** Results for the "Your library" scope. */
    val scoped: StateFlow<List<ContentItem>> = _scoped.asStateFlow()
    private val _showingFor = MutableStateFlow<String?>(null)
    val showingFor: StateFlow<String?> = _showingFor.asStateFlow()
    private val _didYouMean = MutableStateFlow<String?>(null)
    val didYouMean: StateFlow<String?> = _didYouMean.asStateFlow()

    fun submit(query: String, filter: SearchFilter = _filter.value) {
        val q = query.trim()
        if (q.isEmpty()) return
        _submitted.value = q
        _filter.value = filter
        _showingFor.value = null
        _didYouMean.value = null
        if (_scope.value == SearchScope.Library) refreshScoped()
        viewModelScope.launch { c.library.addSearch(q) }
        val adv = _filters.value
        val p = if (adv.isDefault) {
            Pager(viewModelScope, { c.youtube.search(q, filter) }, { page -> c.youtube.searchMore(q, filter, page) }, { it.key })
        } else {
            // Filters NewPipe doesn't offer go through youtube.com's own search, as the desktop app does.
            val web = com.valortube.android.data.innertube.YouTubeWeb
            var firstWebPage = true
            fun page(r: com.valortube.android.data.innertube.ItemPage): com.valortube.android.data.model.PagedResult<ContentItem> {
                if (firstWebPage) {
                    firstWebPage = false
                    _showingFor.value = r.showingFor
                    _didYouMean.value = r.didYouMean
                }
                return com.valortube.android.data.model.PagedResult(r.items, r.continuation?.let { org.schabi.newpipe.extractor.Page(it) })
            }
            Pager(viewModelScope, { page(web.search(q, adv)) }, { pg -> page(web.searchMore(pg.url)) }, { it.key })
        }
        pager = p
        collectJob?.cancel()
        collectJob = viewModelScope.launch { p.state.collect { _results.value = it } }
        p.load()
    }

    fun setFilter(f: SearchFilter) {
        // The quick chips and the sheet's "Type" are the same choice.
        val type = when (f) { SearchFilter.Videos -> 1; SearchFilter.Channels -> 2; SearchFilter.Playlists -> 3; else -> 0 }
        if (!_filters.value.isDefault) _filters.value = _filters.value.copy(type = type)
        _submitted.value?.let { submit(it, f) }
    }

    fun setFilters(f: SearchFilters) {
        _filters.value = f
        _filter.value = when (f.type) { 1 -> SearchFilter.Videos; 2 -> SearchFilter.Channels; 3 -> SearchFilter.Playlists; else -> if (_filter.value == SearchFilter.Music) SearchFilter.Music else SearchFilter.All }
        _submitted.value?.let { submit(it, _filter.value) }
    }
    fun setScope(s: SearchScope) {
        _scope.value = s
        if (s == SearchScope.Library) refreshScoped()
    }

    /**
     * "Your library" (ytm-rs scope chips, adapted): the local library —
     * watch history, subscriptions, saved playlists and playlist videos —
     * filtered by the submitted query. "Your uploads" has no backing API
     * here (AccountInfo carries no channel id), so it is not offered.
     */
    private fun refreshScoped() {
        val q = _submitted.value?.trim()?.lowercase().orEmpty()
        viewModelScope.launch {
            if (q.isEmpty()) { _scoped.value = emptyList(); return@launch }
            fun hit(vararg fields: String) = fields.any { it.lowercase().contains(q) }
            val videos = c.library.history.first().filter { hit(it.title, it.channelName) }.map { it.toVideo() }
            val channels = c.library.subscriptions.first().filter { hit(it.name) }
                .map { ChannelItem(it.channelUrl, it.channelId, it.name, it.avatar) }
            val saved = c.library.savedPlaylists.first().filter { hit(it.name, it.uploader) }
                .map { PlaylistItem(it.url, it.url.substringAfter("list=").substringBefore("&"), it.name, it.thumbnail, it.uploader, it.count) }
            val local = ArrayList<VideoItem>()
            for (p in c.library.playlists.first()) {
                local += c.library.playlistVideos(p.id).first().filter { hit(it.title, it.channelName) }.map { it.toVideo() }
            }
            _scoped.value = (videos + channels + saved + local).distinctBy { it.key }
        }
    }

    fun clearHistory() = viewModelScope.launch { c.library.clearSearches() }
    fun loadMore() = pager?.loadMore()
    fun retryMore() = pager?.retryMore()
    fun retry() = pager?.load(refresh = true)
    fun deleteHistory(q: String) = viewModelScope.launch { c.library.deleteSearch(q) }
}

@Composable
fun SearchScreen(
    initial: String?,
    externalQuery: String? = null,
    hideSearchField: Boolean = false,
    externalEditing: Boolean? = null,
    externalSubmitToken: Int = 0,
    onExternalQueryChange: ((query: String, fillOnly: Boolean) -> Unit)? = null,
    onExternalEditingChange: ((Boolean) -> Unit)? = null,
) {
    val c = LocalContainer.current
    val actions = LocalActions.current
    val vm: SearchViewModel = viewModel { SearchViewModel(c) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial.orEmpty(), TextRange(initial.orEmpty().length)))
    }
    var editing by remember { mutableStateOf(externalEditing ?: initial.isNullOrBlank()) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    val submitted by vm.submitted.collectAsState()

    val dismissKeyboard = remember(focusManager, keyboard) {
        {
            focusManager.clearFocus()
            keyboard?.hide()
            Unit
        }
    }

    LaunchedEffect(Unit) {
        if (!initial.isNullOrBlank()) {
            vm.input.value = initial
            if (submitted == null && !editing) vm.submit(initial)
        }
        if (editing && !hideSearchField) runCatching { focus.requestFocus() }
    }

    fun go(q: String) {
        val trimmed = q.trim()
        if (trimmed.isEmpty()) return
        if (actions.handleLink(trimmed)) {
            dismissKeyboard()
            return
        }
        // Flip editing = false BEFORE clearFocus() so any synchronous/queued IME
        // finishComposingText() -> onValueChange callback during blur is ignored
        // and cannot revert the field or keep Suggestions open (fixes double-tap).
        editing = false
        field = TextFieldValue(trimmed, TextRange(trimmed.length))
        vm.input.value = trimmed
        onExternalQueryChange?.invoke(trimmed, false)
        onExternalEditingChange?.invoke(false)
        dismissKeyboard()
        vm.submit(trimmed)
    }

    val voiceLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val spoken = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) go(spoken)
    }

    // Car shell (ytm-rs pattern): the top-bar pill owns the query and this
    // screen's own field is hidden; typing there drives live suggestions
    // while keeping the field focused until the user picks/submits or taps away.
    LaunchedEffect(externalQuery) {
        if (externalQuery == null || !hideSearchField) return@LaunchedEffect
        if (externalQuery != field.text) {
            field = TextFieldValue(externalQuery, TextRange(externalQuery.length))
            vm.input.value = externalQuery
        }
        if (externalQuery.isBlank()) {
            editing = true
            onExternalEditingChange?.invoke(true)
        }
    }
    LaunchedEffect(externalEditing) {
        if (externalEditing != null && hideSearchField) {
            editing = externalEditing
        }
    }
    LaunchedEffect(externalSubmitToken) {
        if (externalSubmitToken > 0 && hideSearchField) {
            val q = externalQuery.orEmpty().trim()
            if (q.isNotEmpty() && (q != vm.submitted.value || editing)) {
                go(q)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (!hideSearchField) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { dismissKeyboard(); actions.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Row(
                Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(26.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(26.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        editing = true
                        runCatching { focus.requestFocus() }
                        keyboard?.show()
                    }
                    .padding(start = 20.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = field,
                    onValueChange = { next ->
                        // Ignore blur / finishComposingText() callbacks after go() set editing = false.
                        if (!editing) return@BasicTextField
                        val textChanged = next.text != field.text
                        field = next
                        if (textChanged) {
                            vm.input.value = next.text
                            editing = true
                        }
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { go(field.text) }),
                    modifier = Modifier.weight(1f).focusRequester(focus).onFocusChanged { if (it.isFocused) editing = true },
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (field.text.isEmpty()) Text("Search", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            inner()
                        }
                    },
                )
                IconButton(
                    onClick = {
                        runCatching {
                            voiceLauncher.launch(android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Search")
                            })
                        }
                    },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(Icons.Outlined.Mic, "Voice search", Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (field.text.isNotEmpty()) IconButton(onClick = {
                    editing = true
                    field = TextFieldValue("")
                    vm.input.value = ""
                    runCatching { focus.requestFocus() }
                    keyboard?.show()
                }) {
                    Icon(Icons.Filled.Close, "Clear", Modifier.size(20.dp))
                }
            }
        }
        }
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .pointerInput(Unit) { detectTapGestures(onTap = { dismissKeyboard() }) },
        ) {
            AnimatedContent(editing || submitted == null, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "search") { showSuggestions ->
                if (showSuggestions) {
                    Suggestions(
                        vm,
                        field.text,
                        onPick = { go(it) },
                        onFill = {
                            editing = true
                            field = TextFieldValue("$it ", TextRange(it.length + 1))
                            vm.input.value = it
                            onExternalQueryChange?.invoke(it, true)
                        },
                        onDelete = { confirmDelete = it },
                    )
                } else {
                    Results(vm, onDismissKeyboard = dismissKeyboard) { go(it) }
                }
            }
        }
    }

    confirmDelete?.let { q ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(q) },
            text = { Text("Remove from search history?") },
            confirmButton = { TextButton(onClick = { vm.deleteHistory(q); confirmDelete = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Suggestions(vm: SearchViewModel, text: String, onPick: (String) -> Unit, onFill: (String) -> Unit, onDelete: (String) -> Unit) {
    val suggestions by vm.suggestions.collectAsState()
    val history by vm.history.collectAsState()
    val matchingHistory = history.map { it.query }.filter { text.isBlank() || it.contains(text.trim(), ignoreCase = true) }.take(if (text.isBlank()) 20 else 4)
    val rest = suggestions.filter { s -> matchingHistory.none { it.equals(s, true) } }
    LazyColumn(Modifier.fillMaxSize()) {
        if (text.isBlank() && matchingHistory.isNotEmpty()) {
            item(key = "recent-header", contentType = "recent-header") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Recent searches", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { vm.clearHistory() }) { Text("Clear") }
                }
            }
        }
        items(matchingHistory, key = { "h$it" }, contentType = { "history" }) { q -> SuggestionRow(Icons.Outlined.History, q, text, { onPick(q) }, { onFill(q) }, { onDelete(q) }) }
        if (text.isNotBlank()) items(rest, key = { "s$it" }, contentType = { "suggestion" }) { q -> SuggestionRow(Icons.Outlined.Search, q, text, { onPick(q) }, { onFill(q) }, null) }
    }
}

@Composable
private fun SuggestionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, q: String, typed: String, onClick: () -> Unit, onFill: () -> Unit, onLongClick: (() -> Unit)?) {
    val isCar = LocalFormFactor.current == FormFactor.CarBox
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = if (isCar) 58.dp else 48.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = if (isCar) 24.dp else 16.dp, end = if (isCar) 12.dp else 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon, null,
            tint = if (icon == Icons.Outlined.History) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(if (isCar) 26.dp else 22.dp),
        )
        Spacer(Modifier.width(if (isCar) 22.dp else 20.dp))
        val label = buildAnnotatedString {
            val t = typed.trim()
            if (t.isNotEmpty() && q.startsWith(t, ignoreCase = true)) {
                append(q.substring(0, t.length))
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(q.substring(t.length)) }
            } else append(q)
        }
        Text(
            label,
            style = if (isCar) MaterialTheme.typography.bodyLarge.copy(fontSize = 19.sp) else MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
            maxLines = 2,
        )
        if (onLongClick != null) {
            // History rows carry a visible remove affordance (ytm-rs pattern);
            // the tap still goes through SearchScreen's confirm dialog.
            IconButton(onClick = onLongClick, modifier = Modifier.size(if (isCar) 56.dp else 44.dp)) {
                Icon(Icons.Filled.Close, "Remove recent search", Modifier.size(if (isCar) 22.dp else 18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            IconButton(onClick = onFill, modifier = Modifier.size(if (isCar) 56.dp else 44.dp)) {
                Icon(Icons.AutoMirrored.Outlined.CallMade, "Use", Modifier.size(if (isCar) 24.dp else 20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Results(vm: SearchViewModel, onDismissKeyboard: () -> Unit, onRedoSearch: (String) -> Unit) {
    val state by vm.results.collectAsState()
    val filter by vm.filter.collectAsState()
    val filters by vm.filters.collectAsState()
    var sheet by remember { mutableStateOf(false) }
    val cf by vm.contentFilter.collectAsState()
    val progress by vm.progress.collectAsState()
    val scope by vm.scope.collectAsState()
    val signedIn by vm.signedIn.collectAsState()
    val scoped by vm.scoped.collectAsState()
    val showingFor by vm.showingFor.collectAsState()
    val didYouMean by vm.didYouMean.collectAsState()
    val listState = rememberLazyListState()
    listState.OnNearEnd { vm.loadMore() }
    val wideSearch = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    val items = remember(state.items, cf) { cf?.apply(state.items, allowShorts = true) ?: state.items }
    val baseActions = LocalActions.current
    val resultActions = remember(baseActions, onDismissKeyboard) {
        object : AppActions by baseActions {
            override fun playVideo(video: VideoItem, queue: List<VideoItem>?, queueTitle: String?, startMs: Long?) {
                onDismissKeyboard()
                baseActions.playVideo(video, queue, queueTitle, startMs)
            }
            override fun playOffline(video: VideoItem, uri: android.net.Uri) {
                onDismissKeyboard()
                baseActions.playOffline(video, uri)
            }
            override fun openShort(video: VideoItem, list: List<VideoItem>) {
                onDismissKeyboard()
                baseActions.openShort(video, list)
            }
            override fun openChannel(url: String, name: String?) {
                onDismissKeyboard()
                baseActions.openChannel(url, name)
            }
            override fun openPlaylist(url: String) {
                onDismissKeyboard()
                baseActions.openPlaylist(url)
            }
            override fun openLocalPlaylist(id: Long) {
                onDismissKeyboard()
                baseActions.openLocalPlaylist(id)
            }
            override fun showVideoMenu(video: VideoItem, playlistId: Long?, fromHistory: Boolean) {
                onDismissKeyboard()
                baseActions.showVideoMenu(video, playlistId, fromHistory)
            }
        }
    }
    if (sheet) FiltersSheet(filters, onDismiss = { sheet = false }) { vm.setFilters(it); sheet = false }
    CompositionLocalProvider(LocalActions provides resultActions) {
    Column(Modifier.fillMaxSize()) {
        if (signedIn) {
            ChipRow(SearchScope.entries.map { it.label }, scope.ordinal, { onDismissKeyboard(); vm.setScope(SearchScope.entries[it]) }, contentPadding = PaddingValues(start = 16.dp, end = 12.dp, top = 8.dp))
        }
        if (scope == SearchScope.Library) {
            if (scoped.isEmpty()) {
                StateMessage(Icons.Outlined.SearchOff, "Nothing found in your library", "Try a different search, or search everywhere.")
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                    items(scoped, key = { it.key }) { item ->
                        when (item) {
                            is VideoItem -> if (wideSearch) VideoRow(item, Modifier.animateItem(), progress = progress[item.id] ?: 0f, queue = null)
                            else VideoCard(item, Modifier.animateItem(), progress = progress[item.id] ?: 0f, queue = null)
                            is ChannelItem -> ChannelRow(item)
                            is PlaylistItem -> PlaylistRow(item)
                        }
                    }
                }
            }
        } else {
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterButton(filters.activeCount) { onDismissKeyboard(); sheet = true }
            ChipRow(SearchFilter.entries.map { it.label }, filter.ordinal, { onDismissKeyboard(); vm.setFilter(SearchFilter.entries[it]) }, contentPadding = PaddingValues(start = 4.dp, end = 12.dp))
        }
        if (showingFor != null) {
            Text("Showing results for \"${showingFor}\"", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        } else if (didYouMean != null) {
            Text(
                "Did you mean: $didYouMean",
                style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold),
                modifier = Modifier.clickable { onDismissKeyboard(); onRedoSearch(didYouMean!!) }.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        when {
            state.loading && state.items.isEmpty() -> Column { repeat(4) { VideoCardSkeleton() } }
            state.error != null && state.items.isEmpty() -> ErrorState(state.error!!, onRetry = { vm.retry() })
            state.loaded && items.isEmpty() -> StateMessage(Icons.Outlined.SearchOff, "No results", "Try different keywords or remove filters.")
            else -> {
                // ytm-rs search sections (adapted): Top result hero first,
                // Shorts shelf, then the remaining results in API order.
                val hero = if (filter == SearchFilter.All) items.firstOrNull { it is VideoItem && !it.isShort } as? VideoItem else null
                val shorts = items.filterIsInstance<VideoItem>().filter { it.isShort }
                val rest = items.filter { it !== hero && !(it is VideoItem && it.isShort) }
                LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
                if (hero != null) {
                    item(key = "top-header") {
                        Text("Top result", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp))
                    }
                    item(key = "top:${hero.id}") {
                        if (wideSearch) VideoRow(hero, Modifier.animateItem(), progress = progress[hero.id] ?: 0f, queue = null)
                        else VideoCard(hero, Modifier.animateItem(), progress = progress[hero.id] ?: 0f, queue = null)
                    }
                }
                if (shorts.isNotEmpty() && filter == SearchFilter.All) {
                    item(key = "shorts") { com.valortube.android.ui.screens.home.ShortsShelf(shorts) }
                }
                if (filter == SearchFilter.All) {
                    // ytm-rs sections (adapted): Videos / Channels / Playlists
                    // groups, each with a "Show all" that switches the filter
                    // chip (this app's section page).
                    val videos = rest.filterIsInstance<VideoItem>()
                    val channels = rest.filterIsInstance<ChannelItem>()
                    val playlists = rest.filterIsInstance<PlaylistItem>()
                    if (videos.isNotEmpty()) {
                        item(key = "sec-videos") { Text("Videos", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp)) }
                        items(videos, key = { it.key }) { v ->
                            if (wideSearch) VideoRow(v, Modifier.animateItem(), progress = progress[v.id] ?: 0f, queue = null)
                            else VideoCard(v, Modifier.animateItem(), progress = progress[v.id] ?: 0f, queue = null)
                        }
                        item(key = "all-videos") { TextButton(onClick = { onDismissKeyboard(); vm.setFilter(SearchFilter.Videos) }) { Text("Show all videos") } }
                    }
                    if (channels.isNotEmpty()) {
                        item(key = "sec-channels") { Text("Channels", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp)) }
                        items(channels, key = { it.key }) { ChannelRow(it) }
                        item(key = "all-channels") { TextButton(onClick = { onDismissKeyboard(); vm.setFilter(SearchFilter.Channels) }) { Text("Show all channels") } }
                    }
                    if (playlists.isNotEmpty()) {
                        item(key = "sec-playlists") { Text("Playlists", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp)) }
                        items(playlists, key = { it.key }) { PlaylistRow(it) }
                        item(key = "all-playlists") { TextButton(onClick = { onDismissKeyboard(); vm.setFilter(SearchFilter.Playlists) }) { Text("Show all playlists") } }
                    }
                } else {
                    items(rest, key = { it.key }) { item ->
                        when (item) {
                            is VideoItem -> if (wideSearch) VideoRow(item, Modifier.animateItem(), progress = progress[item.id] ?: 0f, queue = null)
                            else VideoCard(item, Modifier.animateItem(), progress = progress[item.id] ?: 0f, queue = null)
                            is ChannelItem -> ChannelRow(item)
                            is PlaylistItem -> PlaylistRow(item)
                        }
                    }
                }
                if (state.loadingMore) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) } }
                if (state.moreError != null) item { ErrorState(state.moreError!!, onRetry = { vm.retryMore() }) }
                }
            }
        }
        }
    }
    }
}

@Composable
private fun FilterButton(active: Int, onClick: () -> Unit) {
    val isCar = LocalFormFactor.current == FormFactor.CarBox
    Box(
        Modifier.padding(start = 12.dp, end = 4.dp).height(if (isCar) 48.dp else 40.dp).clip(RoundedCornerShape(8.dp))
            .background(if (active > 0) MaterialTheme.colorScheme.onSurface else StreamTubeTheme.extra.chip)
            .clickable(onClick = onClick).padding(horizontal = if (isCar) 14.dp else 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val tint = if (active > 0) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface
            Icon(Icons.Outlined.Tune, "Search filters", Modifier.size(18.dp), tint = tint)
            if (active > 0) { Spacer(Modifier.width(4.dp)); Text("$active", style = MaterialTheme.typography.labelLarge, color = tint) }
        }
    }
}
