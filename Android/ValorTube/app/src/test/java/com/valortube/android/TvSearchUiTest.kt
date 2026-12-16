package com.valortube.android

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.valortube.android.data.SearchFilter
import com.valortube.android.data.model.ChannelItem
import com.valortube.android.data.model.ContentItem
import com.valortube.android.data.model.PagedResult
import com.valortube.android.data.model.PlaylistItem
import com.valortube.android.data.model.VideoItem
import com.valortube.android.ui.FormFactor
import com.valortube.android.ui.LocalContainer
import com.valortube.android.ui.LocalFormFactor
import com.valortube.android.ui.LocalSettings
import com.valortube.android.ui.theme.StreamTubeTheme
import com.valortube.android.ui.tv.LocalTvFocusMemory
import com.valortube.android.ui.tv.TvFocusMemory
import com.valortube.android.ui.tv.TvSearch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val TV_QUALIFIERS = "w960dp-h540dp-normal-long-notround-land-television-night-320dpi-notouch-keyshidden-dpad"

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = TV_QUALIFIERS)
class TvSearchUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val c get() = ApplicationProvider.getApplicationContext<StreamTubeApp>().container

    @Before
    fun setUp() {
        warmUpNativeGraphics()
        runBlocking { c.library.clearSearches() }
    }

    private fun hostTv(content: @Composable () -> Unit) = compose.setContent {
        val s by c.settings.settings.collectAsState()
        val memory = remember { TvFocusMemory() }
        StreamTubeTheme(s) {
            CompositionLocalProvider(
                LocalContainer provides c,
                LocalSettings provides s,
                LocalFormFactor provides FormFactor.Tv,
                LocalTvFocusMemory provides memory,
            ) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    // Match TvApp's exact 72dp rail + padded content frame on 960x540dp TV.
                    Row(Modifier.fillMaxSize()) {
                        Spacer(Modifier.width(72.dp).fillMaxHeight())
                        Box(
                            Modifier.weight(1f).fillMaxHeight()
                                .padding(start = 32.dp, end = 48.dp, top = 27.dp, bottom = 27.dp),
                        ) {
                            content()
                        }
                    }
                }
            }
        }
    }

    private fun sampleItems(count: Int = 10): List<ContentItem> = List(count) { i ->
        when (i) {
            2 -> ChannelItem(
                url = "https://www.youtube.com/channel/UC$i",
                id = "UC$i",
                name = "Result Channel $i",
                avatar = null,
                subscribers = 120_000,
                videoCount = 42,
            )
            5 -> PlaylistItem(
                url = "https://www.youtube.com/playlist?list=PL$i",
                id = "PL$i",
                name = "Result Playlist $i",
                thumbnail = null,
                uploader = "Creator $i",
                count = 18,
            )
            else -> VideoItem(
                id = "vid_$i",
                title = "Result Video $i",
                channelName = "Channel $i",
                channelUrl = "https://www.youtube.com/channel/UC$i",
                durationSec = 180L + i * 15L,
                viewCount = 10_000L * (i + 1),
            )
        }
    }

    @Test
    fun dpadDownFromSearchFieldNavigatesSuggestionsAndSelectsToSearch() {
        val searchedQueries = mutableListOf<String>()
        hostTv {
            TvSearch(
                container = c,
                preview = null,
                initialQuery = null,
                onPlay = { _, _ -> },
                onOpenChannel = { _, _ -> },
                onOpenPlaylist = {},
                suggestionsLoader = { q ->
                    if (q == "lo") listOf("lofi hip hop", "lofi beats", "lofi study")
                    else emptyList()
                },
                searchLoader = { q, _ ->
                    searchedQueries += q
                    PagedResult(sampleItems(8), null)
                },
            )
        }

        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()

        compose.onNode(hasSetTextAction()).performTextInput("lo")
        compose.mainClock.advanceTimeBy(350)
        compose.waitUntil(3_000) {
            compose.onAllNodes(hasText("lofi hip hop") and !hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }

        // D-pad Down moves focus off the text field onto suggestion #0.
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsNotFocused()
        compose.onNode(hasText("lofi hip hop") and !hasSetTextAction()).assertIsFocused()

        // D-pad Down moves to suggestion #1.
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNode(hasText("lofi beats") and !hasSetTextAction()).assertIsFocused()

        // D-pad Up twice returns to suggestion #0, then back to search field.
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionUp) }
        compose.waitForIdle()
        compose.onNode(hasText("lofi hip hop") and !hasSetTextAction()).assertIsFocused()

        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionUp) }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()

        // D-pad Down + Center selects suggestion #0 and submits search.
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(200)
        compose.waitUntil(3_000) {
            compose.onAllNodes(hasText("Result Video 0")).fetchSemanticsNodes().isNotEmpty()
        }

        assertEquals(listOf("lofi hip hop"), searchedQueries)
        compose.onNode(hasText("lofi beats") and !hasSetTextAction()).assertDoesNotExist()
        compose.onNode(hasText("Result Video 0")).assertIsFocused()
    }

    @Test
    fun resultsGridRendersFourColumnsAndHandlesDpadWithoutDrawerLeak() {
        var drawerOpened = 0
        hostTv {
            TvSearch(
                container = c,
                preview = null,
                initialQuery = "music",
                onPlay = { _, _ -> },
                onOpenChannel = { _, _ -> },
                onOpenPlaylist = {},
                onOpenDrawer = { drawerOpened++ },
                searchLoader = { _, _ -> PagedResult(sampleItems(10), null) },
            )
        }

        compose.waitUntil(3_000) {
            compose.onAllNodes(hasText("Result Video 4")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()

        val rootBounds = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val b0 = compose.onNode(hasText("Result Video 0")).fetchSemanticsNode().boundsInRoot
        val b1 = compose.onNode(hasText("Result Video 1")).fetchSemanticsNode().boundsInRoot
        val b2 = compose.onNode(hasText("Result Channel 2")).fetchSemanticsNode().boundsInRoot
        val b3 = compose.onNode(hasText("Result Video 3")).fetchSemanticsNode().boundsInRoot
        val b4 = compose.onNode(hasText("Result Video 4")).fetchSemanticsNode().boundsInRoot

        // Items 0..3 share row 0 with strictly increasing x (allowing small focus-zoom offset on focused item 0);
        // item 4 starts row 1 inside viewport.
        assertTrue("Expected items 0 and 1 on same row (b0=$b0, b1=$b1)", kotlin.math.abs(b0.top - b1.top) < 24f)
        assertTrue("Expected items 1 and 2 on same row (b1=$b1, b2=$b2)", kotlin.math.abs(b1.top - b2.top) < 24f)
        assertTrue("Expected items 2 and 3 on same row (b2=$b2, b3=$b3)", kotlin.math.abs(b2.top - b3.top) < 24f)
        assertTrue("Expected strictly increasing columns (b0=$b0, b1=$b1, b2=$b2, b3=$b3)", b0.left < b1.left && b1.left < b2.left && b2.left < b3.left)
        assertTrue("Expected item 4 on row 1 below row 0 (b0=$b0, b4=$b4)", b4.top > b0.bottom)
        assertTrue("Expected row 1 completely visible inside 540dp TV viewport (bottom=${b4.bottom}, root=${rootBounds.bottom})", b4.bottom <= rootBounds.bottom)

        compose.onNode(hasText("Result Video 0")).assertIsFocused()

        // Right moves to item 1; Left returns to item 0 without opening drawer.
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNode(hasText("Result Video 1")).assertIsFocused()

        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionLeft) }
        compose.waitForIdle()
        compose.onNode(hasText("Result Video 0")).assertIsFocused()
        assertEquals(0, drawerOpened)

        // Deliberate Left after cooldown at column 0 opens drawer.
        compose.mainClock.advanceTimeBy(300)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionLeft) }
        compose.waitForIdle()
        assertEquals(1, drawerOpened)

        // Up from row 0 focuses the active filter chip; Up again focuses search field.
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionUp) }
        compose.waitForIdle()
        compose.onNode(hasText(SearchFilter.All.label)).assertIsFocused()

        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionUp) }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()
    }

    @Test
    fun topBarHorizontalNavigationAndEmptyEdgeLeft() {
        var drawerOpened = 0
        hostTv {
            TvSearch(
                container = c,
                preview = null,
                initialQuery = null,
                onPlay = { _, _ -> },
                onOpenChannel = { _, _ -> },
                onOpenPlaylist = {},
                onOpenDrawer = { drawerOpened++ },
                suggestionsLoader = { emptyList() },
            )
        }

        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()

        // Left at empty search field opens drawer.
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionLeft) }
        compose.waitForIdle()
        assertEquals(1, drawerOpened)

        // Non-empty query exposes Clear -> Search -> Mic to Right of field.
        compose.onNode(hasSetTextAction()).performTextInput("cats")
        compose.waitForIdle()

        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNode(hasText("Clear")).assertIsFocused()

        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNode(hasText("Search")).assertIsFocused()

        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNode(hasContentDescription("Voice search")).assertIsFocused()

        // Walk back Left to search field without triggering drawer.
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionLeft) }
        compose.waitForIdle()
        compose.onNode(hasText("Search")).assertIsFocused()

        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionLeft) }
        compose.waitForIdle()
        compose.onNode(hasText("Clear")).assertIsFocused()

        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionLeft) }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()
        assertEquals(1, drawerOpened)
    }

    @Test
    fun editingQueryAfterSearchReopensSuggestionsAndSelectingUpdatesResults() {
        val searched = mutableListOf<String>()
        hostTv {
            TvSearch(
                container = c,
                preview = null,
                initialQuery = "initial",
                onPlay = { _, _ -> },
                onOpenChannel = { _, _ -> },
                onOpenPlaylist = {},
                suggestionsLoader = { q ->
                    if (q.contains("jazz")) listOf("jazz piano", "jazz cafe") else emptyList()
                },
                searchLoader = { q, _ ->
                    searched += q
                    val prefix = if (q == "jazz piano") "Jazz" else "Init"
                    PagedResult(
                        listOf(
                            VideoItem(
                                id = "v_${prefix}_0",
                                title = "$prefix Track 0",
                                channelName = "Ch",
                                durationSec = 120L,
                                viewCount = 1000L,
                            ),
                        ),
                        null,
                    )
                },
            )
        }

        compose.waitUntil(3_000) {
            compose.onAllNodes(hasText("Init Track 0")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
        compose.onNode(hasText("Init Track 0")).assertIsFocused()

        // Navigate up to field (Row 0 -> Filter chip -> Field).
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionUp) }
        compose.waitForIdle()
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionUp) }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()

        // Type new text -> suggestions reopen -> Down + Center selects suggestion.
        compose.onNode(hasSetTextAction()).performTextInput(" jazz")
        compose.mainClock.advanceTimeBy(350)
        compose.waitUntil(3_000) {
            compose.onAllNodes(hasText("jazz piano") and !hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNode(hasText("jazz piano") and !hasSetTextAction()).assertIsFocused()

        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(200)
        compose.waitUntil(3_000) {
            compose.onAllNodes(hasText("Jazz Track 0")).fetchSemanticsNodes().isNotEmpty()
        }

        assertEquals(listOf("initial", "jazz piano"), searched)
        compose.onNode(hasText("Jazz Track 0")).assertIsFocused()
    }
}
