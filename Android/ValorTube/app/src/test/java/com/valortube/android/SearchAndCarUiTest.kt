package com.valortube.android

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.valortube.android.data.model.VideoItem
import com.valortube.android.ui.ActivityHooks
import com.valortube.android.ui.AppActions
import com.valortube.android.ui.FormFactor
import com.valortube.android.ui.LocalActions
import com.valortube.android.ui.LocalContainer
import com.valortube.android.ui.LocalFormFactor
import com.valortube.android.ui.LocalHideMainTopBar
import com.valortube.android.ui.LocalSettings
import com.valortube.android.ui.car.CarBoxApp
import com.valortube.android.ui.components.ChipRow
import com.valortube.android.ui.components.HideOnScrollScaffold
import com.valortube.android.ui.components.extractArtworkColors
import com.valortube.android.ui.screens.search.SearchScreen
import com.valortube.android.ui.theme.StreamTubeTheme
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PHONE_QUALIFIERS = "w411dp-h891dp-normal-long-notround-port-night-420dpi-keyshidden-nonav"
private const val CAR_QUALIFIERS = "w1024dp-h600dp-normal-long-notround-land-night-320dpi-keyshidden-nonav"
private const val ULTRA_SHORT_CAR_QUALIFIERS = "w853dp-h411dp-normal-long-notround-land-night-320dpi-keyshidden-nonav"

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE_QUALIFIERS)
class SearchAndCarUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val c get() = ApplicationProvider.getApplicationContext<StreamTubeApp>().container

    @Before
    fun setUp() {
        warmUpNativeGraphics()
    }

    private val actions = object : AppActions {
        override fun playVideo(video: VideoItem, queue: List<VideoItem>?, queueTitle: String?, startMs: Long?) {}
        override fun playOffline(video: VideoItem, uri: Uri) {}
        override fun openShort(video: VideoItem, list: List<VideoItem>) {}
        override fun openChannel(url: String, name: String?) {}
        override fun openPlaylist(url: String) {}
        override fun openLocalPlaylist(id: Long) {}
        override fun openSearch(query: String?) {}
        override fun openSettings(category: String?) {}
        override fun openHistory() {}
        override fun openAccount() {}
        override fun openDownloads() {}
        override fun openSubscriptionsManager() {}
        override fun showVideoMenu(video: VideoItem, playlistId: Long?, fromHistory: Boolean) {}
        override fun share(title: String, url: String) {}
        override fun openUrl(url: String) {}
        override fun toast(message: String, actionLabel: String?, action: (() -> Unit)?) {}
        override fun back() {}
        override fun handleLink(url: String) = false
    }

    private val hooks = object : ActivityHooks {
        override val isInPictureInPicture = false
        override fun setFullscreen(on: Boolean, portraitVideo: Boolean) {}
        override fun ensureMediaSession() {}
    }

    private fun hostPhone(content: @Composable () -> Unit) = compose.setContent {
        val s by c.settings.settings.collectAsState()
        StreamTubeTheme(s) {
            CompositionLocalProvider(LocalContainer provides c, LocalSettings provides s, LocalActions provides actions) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() }
            }
        }
    }

    private fun hostCar() = compose.setContent {
        val s by c.settings.settings.collectAsState()
        StreamTubeTheme(s) {
            CompositionLocalProvider(LocalFormFactor provides FormFactor.CarBox) {
                CarBoxApp(c, hooks, emptyFlow())
            }
        }
    }

    @Test
    fun phoneSearchShortPlaceholderFocusAndSingleTap() {
        runBlocking {
            c.library.addSearch("lofi hip hop")
            c.library.addSearch("ambient chill")
        }
        hostPhone { SearchScreen(null) }

        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("lofi hip hop")).fetchSemanticsNodes().isNotEmpty()
        }

        // Short placeholder text instead of verbose prompt.
        compose.onNode(hasText("Search")).assertExists()
        compose.onNode(hasText("Search or paste a YouTube link")).assertDoesNotExist()
        compose.onNode(hasSetTextAction()).assertIsFocused()

        // Typing loads/filters suggestions without dropping focus.
        compose.onNode(hasSetTextAction()).performTextInput("lo")
        compose.mainClock.advanceTimeBy(800)
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.onNode(hasText("lofi hip hop")).assertExists()

        // Single tap on a suggestion submits immediately and unfocuses the search field.
        compose.onNode(hasText("lofi hip hop")).performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsNotFocused()
        compose.onNode(hasText("Videos")).assertExists()

        // Re-focusing brings suggestions back; tapping empty space below closes focus.
        compose.onNode(hasSetTextAction()).performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.onNode(hasText("lofi hip hop") and !hasSetTextAction()).assertExists()

        compose.onAllNodes(androidx.compose.ui.test.isRoot())[0].performTouchInput {
            val w = visibleSize.width.toFloat()
            val h = visibleSize.height.toFloat()
            click(Offset(w / 2f, h * 0.9f))
        }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsNotFocused()
    }

    @Test
    @Config(qualifiers = CAR_QUALIFIERS)
    fun carSearchSuggestionsNoAutoUnfocusAndSingleTap() {
        runBlocking {
            c.library.addSearch("road trip music")
        }
        hostCar()
        compose.waitForIdle()

        compose.onNode(hasSetTextAction() and hasText("Search")).assertExists()

        // Focusing the top-bar search pill opens Search suggestions and keeps focus while typing.
        compose.onNode(hasSetTextAction()).performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.onNode(hasSetTextAction()).performTextInput("road")

        // Advance well past the old 500ms auto-submit window: focus and suggestions must remain!
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.onNode(hasText("road trip music") and !hasSetTextAction()).assertExists()

        // Single tap on a suggestion submits, unfocuses, and shows results.
        compose.onNode(hasText("road trip music") and !hasSetTextAction()).performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsNotFocused()
        compose.onNode(hasText("Videos")).assertExists()
        compose.onNode(hasSetTextAction() and hasText("road trip music")).assertExists()
    }

    @Test
    @Config(qualifiers = CAR_QUALIFIERS)
    fun carSidebarCollapseAndExpand() {
        hostCar()
        compose.waitForIdle()

        compose.onNode(hasText("Subscriptions")).assertExists()
        compose.onNode(hasContentDescription("Collapse sidebar")).assertExists()
        val beforeLeft = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot.left

        compose.onNode(hasContentDescription("Collapse sidebar")).performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()

        compose.onNode(hasText("Subscriptions")).assertDoesNotExist()
        compose.onNode(hasContentDescription("Expand sidebar")).assertExists()
        val afterLeft = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot.left
        assertTrue("Expected search bar to shift left after collapsing 216dp sidebar (before=$beforeLeft, after=$afterLeft)", afterLeft < beforeLeft - 180f)

        compose.onNode(hasContentDescription("Expand sidebar")).performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()

        compose.onNode(hasText("Subscriptions")).assertExists()
        compose.onNode(hasContentDescription("Collapse sidebar")).assertExists()
    }

    @Test
    @Config(qualifiers = ULTRA_SHORT_CAR_QUALIFIERS)
    fun carUltraShortLandscapeSidebarCollapse() {
        hostCar()
        compose.waitForIdle()

        compose.onNode(hasContentDescription("Collapse sidebar")).assertExists()
        val beforeLeft = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot.left

        compose.onNode(hasContentDescription("Collapse sidebar")).performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()

        compose.onNode(hasContentDescription("Expand sidebar")).assertExists()
        val afterLeft = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot.left
        assertTrue("Expected search bar to shift left after collapsing 80dp rail (before=$beforeLeft, after=$afterLeft)", afterLeft < beforeLeft - 50f)

        compose.onNode(hasContentDescription("Expand sidebar")).performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()

        compose.onNode(hasContentDescription("Collapse sidebar")).assertExists()
    }

    @Test
    @Config(qualifiers = ULTRA_SHORT_CAR_QUALIFIERS)
    fun carLeftTaskbarInsetKeepsSidebarAndToggleClear() {
        hostCar()
        compose.waitForIdle()

        val density = compose.density.density
        val leftPx = (72f * density).toInt()
        val topPx = (24f * density).toInt()
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, topPx, 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(leftPx, 0, 0, 0))
            .build()
        compose.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(compose.activity.window.decorView, insets)
            compose.activity.findViewById<android.view.View>(android.R.id.content)?.let {
                ViewCompat.dispatchApplyWindowInsets(it, insets)
            }
        }
        compose.waitForIdle()

        val homeBounds = compose.onNode(hasContentDescription("Home")).fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected CarSidebar to clear left taskbar inset (left=${homeBounds.left}, expected >= $leftPx)",
            homeBounds.left >= leftPx - 1f,
        )
        assertTrue(
            "Expected CarSidebar to clear top status bar inset (top=${homeBounds.top}, expected >= $topPx)",
            homeBounds.top >= topPx - 1f,
        )

        val collapseBounds = compose.onNode(hasContentDescription("Collapse sidebar")).fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected Collapse sidebar button to sit right of sidebar (left=${collapseBounds.left}, leftPx=$leftPx)",
            collapseBounds.left >= leftPx + 75f * density,
        )

        compose.onRoot().performTouchInput { click(collapseBounds.center) }
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()

        val expandBounds = compose.onNode(hasContentDescription("Expand sidebar")).fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected Expand sidebar button to stay clear of left taskbar inset (left=${expandBounds.left}, expected >= $leftPx)",
            expandBounds.left >= leftPx - 1f,
        )

        compose.onRoot().performTouchInput { click(expandBounds.center) }
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()

        compose.onNode(hasContentDescription("Collapse sidebar")).assertExists()
        val restoredHomeBounds = compose.onNode(hasContentDescription("Home")).fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected restored CarSidebar to clear left taskbar inset (left=${restoredHomeBounds.left}, expected >= $leftPx)",
            restoredHomeBounds.left >= leftPx - 1f,
        )
    }

    @Test
    @Config(qualifiers = ULTRA_SHORT_CAR_QUALIFIERS)
    fun carScrolledHomeHeaderDoesNotBlockSidebarToggle() {
        var toggleClicks = 0
        var chipClicks = 0
        compose.setContent {
            val s by c.settings.settings.collectAsState()
            StreamTubeTheme(s) {
                CompositionLocalProvider(
                    LocalFormFactor provides FormFactor.CarBox,
                    LocalHideMainTopBar provides true,
                ) {
                    Column(Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 16.dp)) {
                            IconButton(
                                onClick = { toggleClicks++ },
                                modifier = Modifier.size(56.dp).semantics { contentDescription = "Toggle sidebar" },
                            ) {}
                        }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            HideOnScrollScaffold(header = {
                                ChipRow(
                                    listOf("All", "Recently uploaded", "Gaming"),
                                    0,
                                    { chipClicks++ },
                                    Modifier.padding(bottom = 8.dp),
                                )
                            }) { padding ->
                                LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                                    items(30) { i -> Text("Row $i", Modifier.fillMaxWidth().height(64.dp)) }
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()

        compose.onRoot().performTouchInput {
            swipeUp(startY = bottom * 0.85f, endY = bottom * 0.25f)
        }
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()

        val toggleBounds = compose.onNode(hasContentDescription("Toggle sidebar")).fetchSemanticsNode().boundsInRoot
        compose.onRoot().performTouchInput { click(toggleBounds.center) }
        compose.waitForIdle()

        assertEquals("Expected top bar toggle button to receive tap after scrolling", 1, toggleClicks)
        assertEquals("Expected scrolled ChipRow not to intercept top bar tap", 0, chipClicks)
    }

    @Test
    fun extractArtworkColorsProducesHarmoniousAmbientGlow() {
        val vivid = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        for (y in 0 until 32) {
            for (x in 0 until 32) {
                vivid.setPixel(x, y, if (y < 16) AndroidColor.rgb(30, 120, 240) else AndroidColor.rgb(240, 90, 70))
            }
        }
        val colors = extractArtworkColors(vivid)
        vivid.recycle()
        assertNotNull(colors.accent)
        assertNotNull(colors.primaryGlow)
        assertNotNull(colors.secondaryGlow)
        assertTrue(colors.primaryGlow != Color.Transparent)
        assertTrue(colors.secondaryGlow != Color.Transparent)

        val grey = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        for (y in 0 until 32) {
            for (x in 0 until 32) {
                grey.setPixel(x, y, AndroidColor.rgb(120, 120, 120))
            }
        }
        val greyColors = extractArtworkColors(grey)
        grey.recycle()
        assertNull(greyColors.accent)
    }
}
