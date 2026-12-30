package com.valortube.android

import androidx.compose.ui.test.hasClickAction
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import coil3.request.allowHardware
import coil3.request.crossfade
import com.valortube.android.data.db.AppDatabase
import com.valortube.android.data.db.DownloadEntity
import com.valortube.android.data.model.VideoItem
import com.valortube.android.data.prefs.K
import com.valortube.android.ui.ActivityHooks
import com.valortube.android.ui.AppActions
import com.valortube.android.ui.LocalActions
import com.valortube.android.ui.LocalContainer
import com.valortube.android.ui.LocalSettings
import com.valortube.android.ui.StreamTubeRoot
import com.valortube.android.ui.screens.channel.ChannelScreen
import com.valortube.android.ui.screens.downloads.DownloadsScreen
import com.valortube.android.ui.screens.library.ChannelsScreen
import com.valortube.android.ui.screens.library.HistoryScreen
import com.valortube.android.ui.screens.library.LibraryScreen
import com.valortube.android.ui.screens.library.LocalPlaylistScreen
import com.valortube.android.ui.screens.playlist.PlaylistScreen
import com.valortube.android.ui.screens.search.FiltersSheet
import com.valortube.android.ui.screens.search.SearchScreen
import com.valortube.android.data.innertube.SearchFilters
import com.valortube.android.ui.screens.settings.SettingsScreen
import com.valortube.android.ui.theme.StreamTubeTheme
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.valortube.android.data.model.ChannelItem
import com.valortube.android.ui.components.Chip
import com.valortube.android.ui.components.VideoCard
import com.valortube.android.ui.rememberFocusRingIndication
import com.valortube.android.data.update.UpdateState
import com.valortube.android.ui.screens.settings.UpdateStatusRow

/**
 * Robolectric's native graphics caches its JNI class table on first use; if that first use is
 * an image decode on a background thread (Coil), the lookup fails and the JVM aborts. Decoding
 * one image on the test's main thread first sets the table up correctly.
 */
internal fun warmUpNativeGraphics() {
    val bmp = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
    val out = java.io.ByteArrayOutputStream()
    bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
    android.graphics.BitmapFactory.decodeByteArray(out.toByteArray(), 0, out.size())
    android.graphics.BitmapFactory.decodeStream(java.io.ByteArrayInputStream(out.toByteArray()))
    java.nio.ByteBuffer.allocateDirect(64).asFloatBuffer()
    // Hardware bitmaps don't exist under Robolectric: decode thumbnails into normal bitmaps.
    val app = ApplicationProvider.getApplicationContext<StreamTubeApp>()
    coil3.SingletonImageLoader.setUnsafe(
        app.newImageLoader(app).newBuilder().allowHardware(false).crossfade(false)
            .decoderCoroutineContext(kotlinx.coroutines.Dispatchers.Main).build()
    )
}

internal fun assumeLiveScreens() {
    org.junit.Assume.assumeTrue(
        "Live YouTube screen tests skipped unless -PliveScreens=true",
        System.getProperty("valortube.liveScreens") == "true",
    )
}

private const val PHONE_DARK = "w411dp-h891dp-normal-long-notround-port-night-420dpi-keyshidden-nonav"
private const val PHONE_LIGHT = "w411dp-h891dp-normal-long-notround-port-notnight-420dpi-keyshidden-nonav"

/**
 * Renders real screens with Robolectric's native graphics and saves screenshots to
 * app/screenshots/ for review. Screens that show YouTube content load it live.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE_DARK)
class ScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val c get() = ApplicationProvider.getApplicationContext<StreamTubeApp>().container
    private val opened = mutableListOf<String>()

    @org.junit.Before fun warmUp() = warmUpNativeGraphics()

    private val actions = object : AppActions {
        override fun playVideo(video: VideoItem, queue: List<VideoItem>?, queueTitle: String?, startMs: Long?) { opened += "play:${video.id}" }
        override fun playOffline(video: VideoItem, uri: Uri) { opened += "offline:${video.id}" }
        override fun openShort(video: VideoItem, list: List<VideoItem>) { opened += "short:${video.id}" }
        override fun openChannel(url: String, name: String?) { opened += "channel:$url" }
        override fun openPlaylist(url: String) { opened += "playlist:$url" }
        override fun openLocalPlaylist(id: Long) { opened += "local:$id" }
        override fun openSearch(query: String?) { opened += "search:$query" }
        override fun openSettings(category: String?) { opened += "settings:$category" }
        override fun openHistory() { opened += "history" }
        override fun openAccount() { opened += "account" }
        override fun openDownloads() { opened += "downloads" }
        override fun openSubscriptionsManager() { opened += "subs" }
        override fun showVideoMenu(video: VideoItem, playlistId: Long?, fromHistory: Boolean) { opened += "menu:${video.id}" }
        override fun share(title: String, url: String) {}
        override fun openUrl(url: String) {}
        override fun toast(message: String, actionLabel: String?, action: (() -> Unit)?) { opened += "toast:$message" }
        override fun back() { opened += "back" }
        override fun handleLink(url: String) = false
    }

    private val hooks = object : ActivityHooks {
        override val isInPictureInPicture = false
        override fun setFullscreen(on: Boolean, portraitVideo: Boolean) {}
        override fun ensureMediaSession() {}
    }

    private fun host(content: @Composable () -> Unit) = compose.setContent {
        val s by c.settings.settings.collectAsState()
        StreamTubeTheme(s) {
            CompositionLocalProvider(LocalContainer provides c, LocalSettings provides s, LocalActions provides actions) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() }
            }
        }
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    /** Waits for live content, polling the semantics tree. */
    private fun waitFor(timeoutMs: Long = 90_000, what: SemanticsNodeInteractionsProvider.() -> Boolean) {
        compose.waitUntil(timeoutMs) {
            // Coroutines on the main dispatcher run when the paused main looper is idled.
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            runCatching { compose.what() }.getOrDefault(false)
        }
    }

    private fun exists(text: String, substring: Boolean = true) =
        compose.onAllNodes(hasText(text, substring = substring, ignoreCase = true)).fetchSemanticsNodes().isNotEmpty()

    /** Lets network images arrive before a screenshot. */
    private fun settle(ms: Long = 4_000) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            compose.mainClock.advanceTimeBy(100)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(100)
        }
        compose.waitForIdle()
    }

    private fun seedLibrary() = runBlocking {
        c.settings.set(K.saveWatchHistory, true)
        val ids = listOf("dQw4w9WgXcQ" to "Rick Astley - Never Gonna Give You Up (Official Video)", "jNQXAC9IVRw" to "Me at the zoo",
            "9bZkp7q19f0" to "PSY - GANGNAM STYLE(강남스타일) M/V", "kJQP7kiw5Fk" to "Luis Fonsi - Despacito ft. Daddy Yankee")
        ids.forEachIndexed { i, (id, title) ->
            val v = VideoItem(id, title, channelName = listOf("Rick Astley", "jawed", "officialpsy", "Luis Fonsi")[i], durationSec = 200L + i * 37)
            c.db.history().upsert(com.valortube.android.data.db.HistoryEntry(v.id, v.title, v.channelName, v.channelUrl, v.thumbnail, v.durationSec,
                watchedAt = System.currentTimeMillis() - i * 30L * 3_600_000, positionMs = (v.durationSec * 1000 * (i + 1)) / 6))
            c.library.addToPlaylist(AppDatabase.WATCH_LATER, v)
            if (i % 2 == 0) c.library.setLiked(v, true)
        }
        val mix = c.library.createPlaylist("Road trip")
        ids.reversed().forEach { (id, title) -> c.library.addToPlaylist(mix, VideoItem(id, title, "Various", durationSec = 240)) }
        listOf("UCBJycsmduvYEL83R_U4JriQ" to "Marques Brownlee", "UCXuqSBlHAE6Xw-yeJA0Tunw" to "Linus Tech Tips", "UCsBjURrPoezykLs9EqgamOA" to "Fireship")
            .forEach { (id, name) -> c.library.subscribe("https://www.youtube.com/channel/$id", name, null) }
    }

    @Test fun settingsPages() {
        host { SettingsScreen(null) }
        shot("settings_root")
        compose.onNode(hasSetTextAction()).performTextInput("skip")
        shot("settings_search")
    }

    @Test fun settingsSponsorBlock() { host { SettingsScreen("sponsorblock") }; settle(3000); shot("settings_sponsorblock") }
    @Test fun settingsPlayer() { host { SettingsScreen("player") }; shot("settings_player") }
    @Test fun settingsGeneral() { host { SettingsScreen("general") }; shot("settings_general") }
    @Test fun settingsBackup() { host { SettingsScreen("backup") }; shot("settings_backup") }

    @Test fun settingsChoiceDialog() {
        host { SettingsScreen("player") }
        compose.onNode(hasText("Preferred codec")).performClick()
        settle(600)
        shot("settings_codec_dialog")
        // Picking from the dropdown stores the setting and the row shows the new value.
        compose.onNode(hasText("VP9") and hasClickAction()).performClick()
        settle(600)
        compose.waitUntil(10_000) { c.settings.settings.value.preferredCodec == "vp9" }
        compose.onNode(hasText("VP9")).assertExists()

        compose.onNode(hasText("Default speed")).performClick()
        settle(600)
        shot("settings_speed_dropdown")
        compose.onNode(hasText("1.5x") and hasClickAction()).performClick()
        settle(600)
        compose.waitUntil(10_000) { c.settings.settings.value.defaultSpeed == 1.5f }
        compose.onNode(hasText("1.5x")).assertExists()
    }

    @Test fun library() {
        seedLibrary()
        host { LibraryScreen() }
        settle()
        shot("library")
    }

    @Test fun history() {
        seedLibrary()
        host { HistoryScreen() }
        settle()
        shot("history")
    }

    @Test fun localPlaylist() {
        seedLibrary()
        host { LocalPlaylistScreen(AppDatabase.WATCH_LATER) }
        settle()
        shot("watch_later")
    }

    @Test fun subscriptionsManager() {
        seedLibrary()
        host { ChannelsScreen() }
        settle(1000)
        shot("channels")
    }

    @Test fun downloads() {
        runBlocking {
            val base = DownloadEntity(videoId = "dQw4w9WgXcQ", title = "Rick Astley - Never Gonna Give You Up", channelName = "Rick Astley",
                thumbnail = VideoItem.thumbnailFor("dQw4w9WgXcQ"), durationSec = 213, audioOnly = false, qualityLabel = "1080p", status = DownloadEntity.DONE, progress = 1f, totalBytes = 52_000_000)
            c.db.downloads().insert(base)
            c.db.downloads().insert(base.copy(videoId = "jNQXAC9IVRw", title = "Me at the zoo", channelName = "jawed", thumbnail = VideoItem.thumbnailFor("jNQXAC9IVRw"), status = DownloadEntity.RUNNING, progress = 0.42f, totalBytes = 4_100_000))
            c.db.downloads().insert(base.copy(videoId = "kJQP7kiw5Fk", title = "Luis Fonsi - Despacito", channelName = "Luis Fonsi", thumbnail = VideoItem.thumbnailFor("kJQP7kiw5Fk"), audioOnly = true, qualityLabel = "Audio", status = DownloadEntity.FAILED, error = "Network lost. Tap to retry."))
        }
        host { DownloadsScreen() }
        settle()
        shot("downloads")
    }

    @Test fun searchLive() {
        assumeLiveScreens()
        host { SearchScreen("lofi hip hop") }
        waitFor { exists(" views") || exists("subscribers") }
        settle(6000)
        shot("search_results")
    }

    @Test fun channelLive() {
        assumeLiveScreens()
        host { ChannelScreen("https://www.youtube.com/channel/UCBJycsmduvYEL83R_U4JriQ", "Marques Brownlee") }
        waitFor { exists("sections") }
        settle(6000)
        shot("channel")
    }

    @Test fun playlistLive() {
        assumeLiveScreens()
        host { PlaylistScreen("https://www.youtube.com/playlist?list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI") }
        waitFor { exists("Play all") }
        settle(6000)
        shot("playlist")
    }

    @Test fun accountSignedOut() {
        host { com.valortube.android.ui.screens.account.AccountScreen(onWebSignIn = { opened += "web-sign-in" }) }
        settle(800)
        shot("account_signed_out")
        compose.onNode(hasText("Sign in with Google")).performClick()
        assert("web-sign-in" in opened)
    }

    /** The TV sign-in asks Google for a real code (nothing is approved, so nothing is stored). */
    @Test fun accountCodeLive() {
        assumeLiveScreens()
        host { com.valortube.android.ui.screens.account.AccountScreen(onWebSignIn = {}) }
        compose.onNode(hasText("Sign in with a code")).performClick()
        waitFor(60_000) { exists("youtube.com/activate") && exists("Waiting for you to approve") }
        settle(1000)
        shot("account_code")
        assert(c.account.tv.value == null)
    }

    @Test fun commentsLive() {
        assumeLiveScreens()
        val ctrl = com.valortube.android.ui.screens.comments.CommentsController(kotlinx.coroutines.MainScope(), c, "dQw4w9WgXcQ")
        host {
            com.valortube.android.ui.screens.comments.CommentsSection(
                ctrl, onLink = {}, progress = kotlinx.coroutines.flow.MutableStateFlow(com.valortube.android.player.Progress(positionMs = 120_000)), onSeek = {},
            )
        }
        waitFor { ctrl.state.value.items.isNotEmpty() }
        settle(4000)
        shot("comments_top")
        assert(exists("Sign in to add a comment"))
        compose.onNode(hasText("Newest")).performClick()
        waitFor { ctrl.state.value.sort == com.valortube.android.ui.screens.comments.CommentSort.Newest && ctrl.state.value.items.isNotEmpty() && !ctrl.state.value.loading }
        settle(3000)
        shot("comments_newest")
        compose.onNode(hasText("Timed")).performClick()
        waitFor { !ctrl.state.value.timedLoading }
        settle(2000)
        shot("comments_timed")
        val firstReplies = ctrl.state.value.items.firstOrNull { it.repliesToken != null }
        if (firstReplies != null) {
            ctrl.loadReplies(firstReplies)
            waitFor { ctrl.replies.value[firstReplies.id]?.items?.isNotEmpty() == true }
        }
    }

    /** The sheet itself needs no network: applying it must return the selected filters. */
    @Test fun searchFiltersSheet() {
        var applied: SearchFilters? = null
        host { FiltersSheet(SearchFilters(), onDismiss = {}) { applied = it } }
        settle(1000)
        compose.onNode(hasText("This week")).performClick()
        shot("search_filters")
        compose.onNode(hasText("Apply")).performClick()
        compose.waitUntil(5_000) { applied != null }
        assert(applied?.date == 3) { "Applying the sheet should request This week, got $applied" }
    }

    @Test fun shortsLive() {
        assumeLiveScreens()
        host { com.valortube.android.ui.screens.shorts.ShortsScreen(session = null) }
        waitFor(90_000) { exists("Comments") || exists("Couldn't") }
        settle(5000)
        shot("shorts")
        assert(!exists("Couldn't")) { "Shorts failed to load" }
        assert(!exists("Something went wrong")) { "A Short failed to open" }
    }

    /** The whole app: Home feed, tabs and navigation, and the watch page with a real video. */
    @Test fun appTour() {
        assumeLiveScreens()
        compose.setContent { StreamTubeRoot(c, hooks, emptyFlow(), emptyFlow(), emptyFlow()) }
        waitFor(120_000) { exists(" views") }
        settle(8000)
        shot("app_home")

        compose.onNode(hasText("Subscriptions") and !hasSetTextAction()).performClick()
        settle(1500)
        shot("app_subscriptions_empty")

        compose.onAllNodes(hasText("You")).onFirst().performClick()
        settle(1500)
        shot("app_you")

        compose.onAllNodes(hasText("Home")).onFirst().performClick()
        settle(1500)
        compose.onAllNodes(hasContentDescription("Search")).onFirst().performClick()
        settle(800)
        compose.onNode(hasSetTextAction()).performTextInput("never gonna give you up")
        settle(2500)
        shot("app_search_suggestions")
        compose.onNode(hasSetTextAction()).performImeAction()
        waitFor { exists("Rick Astley") }
        settle(5000)
        shot("app_search_results")

        compose.onAllNodes(hasText("Never Gonna Give You Up", substring = true, ignoreCase = true) and !hasSetTextAction()).onFirst().performClick()
        waitFor { exists("Subscribe") || exists("Subscribed") }
        settle(8000)
        shot("app_watch")

        compose.onAllNodes(hasContentDescription("Dislike")).onFirst().performClick()
        settle(1500)
        assert(exists("Remove dislike") || compose.onAllNodes(hasContentDescription("Remove dislike")).fetchSemanticsNodes().isNotEmpty())
        compose.onAllNodes(hasText("Comments")).onFirst().performClick()
        waitFor { exists("Newest") }
        settle(5000)
        shot("app_watch_comments")
    }

    @Test
    fun topBarConsumesTouchesOverTheFeed() {
        var feedClicks = 0
        host {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().clickable { feedClicks++ })
                com.valortube.android.ui.components.MainTopBar()
            }
        }
        compose.onNodeWithText("Valor Tube").performTouchInput { click() }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(0, feedClicks)
        compose.onNodeWithContentDescription("Search").performClick()
        org.junit.Assert.assertEquals("search:null", opened.last())
    }

    @Test
    fun onlyAPullFromTheTopRefreshes() {
        var refreshes = 0
        val list = androidx.compose.foundation.lazy.LazyListState(firstVisibleItemIndex = 3)
        host {
            com.valortube.android.ui.components.RefreshBox(false, { refreshes++ }, 0.dp, Modifier.fillMaxSize().testTag("feed")) {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), list) {
                    repeat(30) { item { Box(Modifier.fillMaxWidth().height(100.dp)) } }
                }
            }
        }
        fun pull() {
            compose.onNodeWithTag("feed").performTouchInput {
                down(androidx.compose.ui.geometry.Offset(centerX, height * 0.05f))
                repeat(20) { moveBy(androidx.compose.ui.geometry.Offset(0f, height * 0.045f)) }
                up()
            }
            compose.waitForIdle()
        }
        pull()
        org.junit.Assert.assertEquals(0, list.firstVisibleItemIndex)
        org.junit.Assert.assertEquals(0, list.firstVisibleItemScrollOffset)
        org.junit.Assert.assertEquals(0, refreshes)
        pull()
        org.junit.Assert.assertEquals(1, refreshes)
    }

    @Test
    fun panelsKeepTouchesFromThePageUnderThem() {
        var played = 0
        host {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().clickable { played++ })
                com.valortube.android.ui.screens.watch.PanelScaffold("Comments", onClose = {}) { Box(Modifier.fillMaxSize().testTag("empty")) }
            }
        }
        compose.onNodeWithTag("empty").performTouchInput { click(bottomCenter - androidx.compose.ui.geometry.Offset(0f, 5f)) }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(0, played)
    }

    @Test
    fun pullingUpFromTheSeekbarStartsPreciseSeeking() {
        var scrub: Long? = null
        var sought = -1L
        var pulled = 0
        var moved = 0f
        host {
            var at by remember { mutableStateOf<Long?>(null) }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                com.valortube.android.ui.screens.watch.Seekbar(
                    0, 0, 100_000, emptyList(), emptyList(), showThumb = true, scrubMs = at,
                    onScrub = { at = it; scrub = it }, onSeek = { sought = it },
                    onPullUp = { pulled++ }, onFineDrag = { moved += it }, modifier = Modifier.testTag("bar"),
                )
            }
        }
        val bar = compose.onNodeWithTag("bar")
        fun o(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(x, y)
        bar.performTouchInput { down(o(width * 0.2f, centerY)); moveTo(o(width * 0.4f, centerY)); moveTo(o(width * 0.5f, centerY)); up() }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(50_000.0, sought.toDouble(), 500.0)
        org.junit.Assert.assertEquals(null, scrub)

        sought = -1
        bar.performTouchInput {
            down(o(width * 0.2f, centerY)); moveTo(o(width * 0.5f, centerY))
            moveTo(o(width * 0.5f, centerY - 60.dp.toPx())); moveTo(o(width * 0.5f + 30f, centerY - 60.dp.toPx())); up()
        }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(1, pulled)
        org.junit.Assert.assertEquals(30f, moved, 0.5f)
        org.junit.Assert.assertEquals(-1L, sought)
        org.junit.Assert.assertEquals(50_000.0, scrub!!.toDouble(), 500.0)
    }

    @Test
    fun launcherIconFollowsTheAccent() {
        val app = compose.activity.applicationContext
        val launcher = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER).setPackage(app.packageName)
        fun shown() = app.packageManager.queryIntentActivities(launcher, 0).map { it.activityInfo.name.substringAfterLast('.') }.filter { it == "MainActivity" || it.startsWith("Icon") }
        org.junit.Assert.assertEquals(listOf("MainActivity"), shown())
        AppIcon.applyLauncher(app, 0xFF3EA6FF)
        org.junit.Assert.assertEquals(listOf("IconBlue"), shown())
        AppIcon.applyLauncher(app, 0xFFF0307E)
        org.junit.Assert.assertEquals(listOf("IconPink"), shown())
        AppIcon.applyLauncher(app, 0xFFF0642D)
        org.junit.Assert.assertEquals(listOf("MainActivity"), shown())
    }

    @Test
    fun settingsHidesExtraPlayerButtons() {
        host { SettingsScreen(null) }
        compose.onNode(hasSetTextAction()).performTextInput("Hide extra player buttons")
        compose.onAllNodes(hasText("Hide extra player buttons") and hasClickAction()).onLast().performClick()
        waitFor(10_000) { c.settings.settings.value.hidePlayerActions }
        runBlocking { c.settings.set(K.hidePlayerActions, false) }
        waitFor(10_000) { !c.settings.settings.value.hidePlayerActions }
    }

    @Test
    fun extraPlayerButtonsAreHiddenWhenSettingIsOn() {
        runBlocking { c.settings.set(K.hidePlayerActions, true) }
        waitFor(10_000) { c.settings.settings.value.hidePlayerActions }
        host {
            com.valortube.android.ui.screens.watch.FullscreenActions(
                com.valortube.android.ui.screens.watch.WatchViewModel(c), c.player.state.value, {}, {},
            )
        }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(0, compose.onAllNodes(hasText("Like")).fetchSemanticsNodes().size)
        org.junit.Assert.assertEquals(0, compose.onAllNodes(hasText("Dislike")).fetchSemanticsNodes().size)
        runBlocking { c.settings.set(K.hidePlayerActions, false) }
    }

    @Test
    fun settingsControlsTimeoutShowsTwoSeconds() {
        host { SettingsScreen(null) }
        compose.onNode(hasSetTextAction()).performTextInput("Hide controls after")
        compose.onAllNodes(hasText("Hide controls after") and hasClickAction()).onLast().performClick()
        settle(600)
        compose.onNode(hasText("2 seconds") and hasClickAction()).performClick()
        waitFor(10_000) { c.settings.settings.value.controlsTimeoutSec == 2 }
        compose.onNode(hasText("2 seconds")).assertExists()
        runBlocking { c.settings.set(K.controlsTimeoutSec, 3) }
    }

    @Test
    fun settingsDoubleTapSeekShowsFiveSeconds() {
        host { SettingsScreen(null) }
        compose.onNode(hasSetTextAction()).performTextInput("Double-tap to seek")
        compose.onAllNodes(hasText("Double-tap to seek") and hasClickAction()).onLast().performClick()
        settle(600)
        compose.onNode(hasText("5 seconds") and hasClickAction()).performClick()
        waitFor(10_000) { c.settings.settings.value.doubleTapSeekSec == 5 }
        compose.onNode(hasText("5 seconds")).assertExists()
        runBlocking { c.settings.set(K.doubleTapSeekSec, 10) }
    }

    @Test
    fun shortsRemembersThePageItWasOn() {
        val list = (0 until 10).map { VideoItem("short$it", "Short $it", durationSec = 30) }
        val vm = com.valortube.android.ui.screens.shorts.ShortsViewModel(c, com.valortube.android.ui.ShortsSession(list, 1))
        vm.extendFrom(4)
        org.junit.Assert.assertEquals(4, vm.page)
    }

    @Test
    fun settingsCaptionAlignmentCanBeChanged() {
        host { SettingsScreen("captions") }
        compose.onNode(hasText("Caption alignment")).performClick()
        settle(600)
        compose.onNode(hasText("Left") and hasClickAction()).performClick()
        waitFor(10_000) { c.settings.settings.value.captionAlign == "left" }
        runBlocking { c.settings.set(K.captionAlign, "center") }
        waitFor(10_000) { c.settings.settings.value.captionAlign == "center" }
    }
}

/** A light-theme pass over a couple of pages. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE_LIGHT)
class LightScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val c get() = ApplicationProvider.getApplicationContext<StreamTubeApp>().container
    private val hooks = object : ActivityHooks {
        override val isInPictureInPicture = false
        override fun setFullscreen(on: Boolean, portraitVideo: Boolean) {}
        override fun ensureMediaSession() {}
    }

    @org.junit.Before fun warmUp() = warmUpNativeGraphics()

    @Test fun homeLight() {
        assumeLiveScreens()
        compose.setContent { StreamTubeRoot(c, hooks, emptyFlow(), emptyFlow(), emptyFlow()) }
        compose.waitUntil(120_000) { compose.onAllNodes(hasText(" views", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        val end = System.currentTimeMillis() + 8000
        while (System.currentTimeMillis() < end) { compose.mainClock.advanceTimeBy(100); Thread.sleep(100) }
        compose.onRoot().captureRoboImage("screenshots/app_home_light.png")
    }
}

/** Verifies Android TV player D-pad navigation in a 960x540dp TV viewport. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-normal-long-notround-land-television-night-320dpi-notouch-keyshidden-dpad")
class TvPlayerDpadTest {
    private val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain
        .outerRule(
            object : org.junit.rules.ExternalResource() {
                override fun before() {
                    androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
                }
            },
        )
        .around(composeRule)

    private val compose get() = composeRule
    private val c get() = ApplicationProvider.getApplicationContext<StreamTubeApp>().container

    @org.junit.Before fun warmUp() {
        warmUpNativeGraphics()
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun tvPlayerControlsDpadNavigation() {
        val video = VideoItem(id = "dQw4w9WgXcQ", title = "Test TV Video", channelName = "Test Channel", durationSec = 212)
        val keyboardInputMode = object : androidx.compose.ui.input.InputModeManager {
            override val inputMode = androidx.compose.ui.input.InputMode.Keyboard
            override fun requestInputMode(inputMode: androidx.compose.ui.input.InputMode) = true
        }
        compose.setContent {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides keyboardInputMode) {
                StreamTubeTheme(c.settings.current) {
                    com.valortube.android.ui.tv.TvPlayer(
                        container = c,
                        video = video,
                        onClose = {},
                        onOpenChannel = { _, _ -> },
                        onPlay = { _, _ -> },
                        onToast = {},
                    )
                }
            }
        }

        // Wait for LaunchedEffect(Unit) initial focus grant onto Play/Pause.
        compose.waitUntil(5_000) {
            runCatching {
                compose.onNode(hasContentDescription("Play")).fetchSemanticsNode()
                true
            }.getOrDefault(false)
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()

        fun press(key: androidx.compose.ui.input.key.Key) {
            compose.onRoot().performKeyInput {
                keyDown(key)
                keyUp(key)
            }
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }

        // Initial launch lands focus on Play/Pause.
        compose.onNode(hasContentDescription("Play")).assertIsFocused()

        // Left/Right navigate through transport controls without seeking away.
        press(androidx.compose.ui.input.key.Key.DirectionRight)
        compose.onNode(hasText("+10s")).assertIsFocused()

        press(androidx.compose.ui.input.key.Key.DirectionRight)
        compose.onNode(hasContentDescription("Next")).assertIsFocused()

        press(androidx.compose.ui.input.key.Key.DirectionRight)
        compose.onNode(hasContentDescription("Loop")).assertIsFocused()

        // Single Center press on Loop activates it.
        val initialLoop = c.player.state.value.loop
        press(androidx.compose.ui.input.key.Key.DirectionCenter)
        org.junit.Assert.assertEquals(!initialLoop, c.player.state.value.loop)

        // Left navigates back across transport buttons.
        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        compose.onNode(hasContentDescription("Next")).assertIsFocused()

        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        compose.onNode(hasText("+10s")).assertIsFocused()

        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        compose.onNode(hasContentDescription("Play")).assertIsFocused()

        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        compose.onNode(hasText("−10s")).assertIsFocused()

        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        compose.onNode(hasContentDescription("Previous")).assertIsFocused()

        // Navigate back to Play, then Up -> Seekbar (where Left/Right stay on Seekbar), then Up -> Top Bar.
        press(androidx.compose.ui.input.key.Key.DirectionRight)
        press(androidx.compose.ui.input.key.Key.DirectionRight)
        compose.onNode(hasContentDescription("Play")).assertIsFocused()

        press(androidx.compose.ui.input.key.Key.DirectionUp)
        compose.onNode(hasContentDescription("Seekbar")).assertIsFocused()
        press(androidx.compose.ui.input.key.Key.DirectionRight)
        compose.onNode(hasContentDescription("Seekbar")).assertIsFocused()
        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        compose.onNode(hasContentDescription("Seekbar")).assertIsFocused()

        press(androidx.compose.ui.input.key.Key.DirectionUp)
        val topBarFocused = listOf("Back", "Autoplay", "Captions", "Settings").any { desc ->
            runCatching { compose.onNode(hasContentDescription(desc)).assertIsFocused(); true }.getOrDefault(false)
        }
        org.junit.Assert.assertTrue("Expected Top Bar button to receive focus from Seekbar Up", topBarFocused)

        press(androidx.compose.ui.input.key.Key.DirectionDown)
        compose.onNode(hasContentDescription("Seekbar")).assertIsFocused()
        press(androidx.compose.ui.input.key.Key.DirectionDown)
        compose.onNode(hasContentDescription("Play")).assertIsFocused()

        // Back hides controls; while hidden, Right quick-seeks without opening controls.
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNode(hasText("+10s")).assertDoesNotExist()

        press(androidx.compose.ui.input.key.Key.DirectionRight)
        compose.onNode(hasText("+10s")).assertDoesNotExist()

        // Pressing Center brings up controls with focus on Play/Pause, then Right goes to +10s.
        press(androidx.compose.ui.input.key.Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onNode(hasContentDescription("Play")).assertIsFocused()
        press(androidx.compose.ui.input.key.Key.DirectionRight)
        compose.onNode(hasText("+10s")).assertIsFocused()

        // Hide again, then press Down -> brings up controls with focus on Play/Pause.
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        press(androidx.compose.ui.input.key.Key.DirectionDown)
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onNode(hasContentDescription("Play")).assertIsFocused()
        press(androidx.compose.ui.input.key.Key.DirectionRight)
        compose.onNode(hasText("+10s")).assertIsFocused()

        // Hide again, then press Up -> brings up controls with focus on Play/Pause.
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        press(androidx.compose.ui.input.key.Key.DirectionUp)
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onNode(hasContentDescription("Play")).assertIsFocused()
        press(androidx.compose.ui.input.key.Key.DirectionRight)
        compose.onNode(hasText("+10s")).assertIsFocused()

        // Open Settings via Menu, drill into Quality, Back to Settings, Back to controls ->
        // focus immediately restores to Play and Right navigates to +10s without auto-hide.
        press(androidx.compose.ui.input.key.Key.Menu)
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onNode(hasText("Quality")).assertIsFocused()

        press(androidx.compose.ui.input.key.Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onNode(hasText("Auto")).assertIsFocused()

        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNode(hasText("Quality")).assertIsFocused()

        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNode(hasContentDescription("Play")).assertIsFocused()
        press(androidx.compose.ui.input.key.Key.DirectionRight)
        compose.onNode(hasText("+10s")).assertIsFocused()

        // Open Top Bar Captions via D-pad, Back to controls -> focus restores to Play.
        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        compose.onNode(hasContentDescription("Play")).assertIsFocused()
        press(androidx.compose.ui.input.key.Key.DirectionUp)
        press(androidx.compose.ui.input.key.Key.DirectionUp)
        val isCaptionsFocused = {
            runCatching { compose.onNode(hasContentDescription("Captions")).assertIsFocused(); true }.getOrDefault(false)
        }
        repeat(3) {
            if (!isCaptionsFocused()) press(androidx.compose.ui.input.key.Key.DirectionRight)
        }
        repeat(3) {
            if (!isCaptionsFocused()) press(androidx.compose.ui.input.key.Key.DirectionLeft)
        }
        compose.onNode(hasContentDescription("Captions")).assertIsFocused()
        press(androidx.compose.ui.input.key.Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onNode(hasText("Off")).assertIsFocused()

        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNode(hasContentDescription("Play")).assertIsFocused()
        press(androidx.compose.ui.input.key.Key.DirectionRight)
        compose.onNode(hasText("+10s")).assertIsFocused()
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun tvPlayerQuickQualityDpad() {
        // Seed the rung list the way PlayerManager.readTracks() would once
        // playback starts (reflection: _state has no setter, and playing a
        // real stream just to enumerate its rungs would be flaky).
        @Suppress("UNCHECKED_CAST")
        val stateFlow = com.valortube.android.player.PlayerManager::class.java
            .getDeclaredField("_state").apply { isAccessible = true }
            .get(c.player) as kotlinx.coroutines.flow.MutableStateFlow<com.valortube.android.player.PlayerState>
        stateFlow.value = stateFlow.value.copy(
            qualities = listOf(
                com.valortube.android.player.QualityOption(2160, 60, "2160p60"),
                com.valortube.android.player.QualityOption(1080, 30, "1080p"),
                com.valortube.android.player.QualityOption(720, 30, "720p"),
                com.valortube.android.player.QualityOption(480, 30, "480p"),
            ),
            selectedQuality = 0,
            playingQuality = 1080,
        )

        val video = VideoItem(id = "dQw4w9WgXcQ", title = "Test TV Video", channelName = "Test Channel", durationSec = 212)
        val keyboardInputMode = object : androidx.compose.ui.input.InputModeManager {
            override val inputMode = androidx.compose.ui.input.InputMode.Keyboard
            override fun requestInputMode(inputMode: androidx.compose.ui.input.InputMode) = true
        }
        compose.setContent {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides keyboardInputMode) {
                StreamTubeTheme(c.settings.current) {
                    com.valortube.android.ui.tv.TvPlayer(
                        container = c,
                        video = video,
                        onClose = {},
                        onOpenChannel = { _, _ -> },
                        onPlay = { _, _ -> },
                        onToast = {},
                    )
                }
            }
        }

        compose.waitUntil(5_000) {
            runCatching {
                compose.onNode(hasContentDescription("Play")).fetchSemanticsNode()
                true
            }.getOrDefault(false)
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()

        fun press(key: androidx.compose.ui.input.key.Key) {
            compose.onRoot().performKeyInput {
                keyDown(key)
                keyUp(key)
            }
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }

        compose.onNode(hasContentDescription("Play")).assertIsFocused()

        // Up -> Seekbar, Up again -> Top Bar (no quick-quality chip row).
        press(androidx.compose.ui.input.key.Key.DirectionUp)
        compose.onNode(hasContentDescription("Seekbar")).assertIsFocused()
        compose.onNode(hasText("Auto (1080p)")).assertDoesNotExist()
        compose.onNode(hasText("Queue")).assertDoesNotExist()
        compose.onNode(hasText("Test Channel", substring = true)).assertExists()

        // Down -> Play, then Right x4 (+10s -> Next -> Loop -> Quality) lands on Quality icon.
        press(androidx.compose.ui.input.key.Key.DirectionDown)
        compose.onNode(hasContentDescription("Play")).assertIsFocused()
        repeat(4) { press(androidx.compose.ui.input.key.Key.DirectionRight) }
        compose.onNode(hasContentDescription("Quality")).assertIsFocused()

        // Center opens the Quality menu directly; pick 720p -> state updates and menu closes.
        press(androidx.compose.ui.input.key.Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onNode(hasText("Auto")).assertIsFocused()
        repeat(3) { press(androidx.compose.ui.input.key.Key.DirectionDown) }
        compose.onNode(hasText("720p")).assertIsFocused()
        press(androidx.compose.ui.input.key.Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        org.junit.Assert.assertEquals(720, c.player.state.value.selectedQuality)
        compose.onNode(hasContentDescription("Play")).assertIsFocused()

        // Back hides the controls.
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNode(hasContentDescription("Quality")).assertDoesNotExist()
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun tvPlayerScrollDownRelatedVideosAndSplitComments() {
        @Suppress("UNCHECKED_CAST")
        val stateFlow = com.valortube.android.player.PlayerManager::class.java
            .getDeclaredField("_state").apply { isAccessible = true }
            .get(c.player) as kotlinx.coroutines.flow.MutableStateFlow<com.valortube.android.player.PlayerState>
        val relatedItems = listOf(
            VideoItem(id = "rel1", title = "Related Clip Alpha", channelName = "Chan A", durationSec = 180),
            VideoItem(id = "rel2", title = "Related Clip Beta", channelName = "Chan B", durationSec = 240),
        )
        stateFlow.value = stateFlow.value.copy(
            details = com.valortube.android.data.model.VideoDetails(
                id = "dQw4w9WgXcQ",
                title = "Test TV Video",
                description = "",
                descriptionIsHtml = false,
                channelName = "Test Channel",
                channelUrl = "https://www.youtube.com/channel/UC_test",
                channelAvatar = null,
                channelSubscribers = 1000,
                channelVerified = true,
                viewCount = 5000,
                likeCount = 200,
                uploadedText = "1 day ago",
                uploadedAt = null,
                durationSec = 212,
                thumbnail = VideoItem.thumbnailFor("dQw4w9WgXcQ"),
                isLive = false,
                isShort = false,
                hlsUrl = null,
                dashUrl = null,
                videoStreams = emptyList(),
                audioStreams = emptyList(),
                muxedStreams = emptyList(),
                chapters = emptyList(),
                captions = emptyList(),
                storyboards = emptyList(),
                related = relatedItems,
                tags = emptyList(),
                category = null,
                license = null,
                ageLimit = 0,
            ),
        )

        val video = VideoItem(id = "dQw4w9WgXcQ", title = "Test TV Video", channelName = "Test Channel", durationSec = 212)
        val keyboardInputMode = object : androidx.compose.ui.input.InputModeManager {
            override val inputMode = androidx.compose.ui.input.InputMode.Keyboard
            override fun requestInputMode(inputMode: androidx.compose.ui.input.InputMode) = true
        }
        compose.setContent {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides keyboardInputMode) {
                StreamTubeTheme(c.settings.current) {
                    com.valortube.android.ui.tv.TvPlayer(
                        container = c,
                        video = video,
                        onClose = {},
                        onOpenChannel = { _, _ -> },
                        onPlay = { _, _ -> },
                        onToast = {},
                    )
                }
            }
        }

        compose.waitUntil(5_000) {
            runCatching {
                compose.onNode(hasContentDescription("Play")).fetchSemanticsNode()
                true
            }.getOrDefault(false)
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()

        fun press(key: androidx.compose.ui.input.key.Key) {
            compose.onRoot().performKeyInput {
                keyDown(key)
                keyUp(key)
            }
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }

        // Queue button is gone.
        compose.onNode(hasText("Queue")).assertDoesNotExist()

        // Down from Play -> Actions row; Down again -> expands Related videos shelf & focuses first card.
        press(androidx.compose.ui.input.key.Key.DirectionDown)
        press(androidx.compose.ui.input.key.Key.DirectionDown)
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNode(hasText("Related Clip Alpha")).assertExists()
        compose.onNode(hasText("Related Clip Alpha")).assertIsFocused()

        // Up collapses Related videos back to Actions row.
        press(androidx.compose.ui.input.key.Key.DirectionUp)
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onNode(hasText("Related Clip Alpha")).assertDoesNotExist()

        // Open Comments -> Video container shrinks on the left while Comments slides in on the right without overlap.
        compose.onNode(hasText("Comments")).performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        val videoBounds = compose.onNode(hasContentDescription("VideoContainer")).fetchSemanticsNode().boundsInRoot
        val commentsBounds = compose.onNode(hasText("Comments")).fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue(
            "Expected VideoContainer right (${videoBounds.right}) <= Comments left (${commentsBounds.left})",
            videoBounds.right <= commentsBounds.left + 1f,
        )
        org.junit.Assert.assertTrue(
            "Expected VideoContainer width (${videoBounds.width}) < full width (${compose.onRoot().fetchSemanticsNode().boundsInRoot.width})",
            videoBounds.width < compose.onRoot().fetchSemanticsNode().boundsInRoot.width - 100f,
        )
    }
}

/** Verifies collapsed rail is non-focusable, sidebar traps Up/Down/Left, Right closes it, and Back opens sidebar -> Exit confirmation dialog. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-normal-long-notround-land-television-night-320dpi-notouch-keyshidden-dpad")
class TvSidebarAndBackTest {
    private val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain
        .outerRule(
            object : org.junit.rules.ExternalResource() {
                override fun before() {
                    androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
                }
            },
        )
        .around(composeRule)

    private val compose get() = composeRule
    private val c get() = ApplicationProvider.getApplicationContext<StreamTubeApp>().container

    @org.junit.Before fun warmUp() {
        warmUpNativeGraphics()
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun tvSidebarTrapBackAndExitDialog() {
        var exited = false
        val hooks = object : ActivityHooks {
            override val isInPictureInPicture = false
            override fun setFullscreen(on: Boolean, portraitVideo: Boolean) {}
            override fun ensureMediaSession() {}
        }
        val keyboardInputMode = object : androidx.compose.ui.input.InputModeManager {
            override val inputMode = androidx.compose.ui.input.InputMode.Keyboard
            override fun requestInputMode(inputMode: androidx.compose.ui.input.InputMode) = true
        }
        compose.setContent {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides keyboardInputMode) {
                StreamTubeTheme(c.settings.current) {
                    com.valortube.android.ui.tv.TvApp(
                        container = c,
                        hooks = hooks,
                        links = emptyFlow(),
                        onExit = { exited = true },
                    )
                }
            }
        }

        // Wait until splash clears and Home renders.
        compose.waitUntil(60_000) {
            runCatching { compose.onNode(hasText("Live")).fetchSemanticsNode(); true }.getOrDefault(false)
        }
        compose.mainClock.advanceTimeBy(1200)
        compose.waitForIdle()

        fun press(key: androidx.compose.ui.input.key.Key) {
            compose.onRoot().performKeyInput {
                keyDown(key)
                keyUp(key)
            }
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }

        fun pressBack() {
            compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
        }

        // First Back on Home opens the sidebar instead of closing the app.
        pressBack()
        compose.onNode(hasText("Subscriptions")).assertExists()
        org.junit.Assert.assertFalse(exited)

        // Pressing Up from the top item stays on Home inside the sidebar.
        repeat(3) { press(androidx.compose.ui.input.key.Key.DirectionUp) }
        compose.onAllNodes(hasText("Home")).filter(androidx.compose.ui.test.isFocused()).assertCountEquals(1)
        compose.onNode(hasText("Subscriptions")).assertExists()

        // Pressing Down past the end stays on Account inside the sidebar (never escapes to main page).
        repeat(8) { press(androidx.compose.ui.input.key.Key.DirectionDown) }
        compose.onAllNodes(hasContentDescription("Account")).filter(androidx.compose.ui.test.isFocused()).assertCountEquals(1)
        compose.onNode(hasText("Subscriptions")).assertExists()

        // Pressing Left keeps the sidebar open.
        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        compose.onAllNodes(hasContentDescription("Account")).filter(androidx.compose.ui.test.isFocused()).assertCountEquals(1)
        compose.onNode(hasText("Subscriptions")).assertExists()

        // Pressing Right closes the sidebar and returns to main page.
        press(androidx.compose.ui.input.key.Key.DirectionRight)
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNode(hasText("Subscriptions")).assertDoesNotExist()

        // Back opens sidebar again; second Back shows Exit confirmation dialog.
        pressBack()
        compose.onNode(hasText("Subscriptions")).assertExists()

        pressBack()
        compose.onNode(hasText("Exit Valor Tube?")).assertExists()
        compose.onNode(hasText("Exit")).assertIsFocused()
        org.junit.Assert.assertFalse(exited)

        // Back dismisses the confirmation dialog back to the sidebar.
        pressBack()
        compose.onNode(hasText("Exit Valor Tube?")).assertDoesNotExist()
        compose.onNode(hasText("Subscriptions")).assertExists()
        org.junit.Assert.assertFalse(exited)

        // Second Back opens confirmation dialog again -> Center on Exit calls onExit.
        pressBack()
        compose.onNode(hasText("Exit")).assertIsFocused()
        press(androidx.compose.ui.input.key.Key.DirectionCenter)
        org.junit.Assert.assertTrue(exited)
    }
}

/** Verifies Home category-chip D-pad navigation does not escape to the drawer mid-row. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-normal-long-notround-land-television-night-320dpi-notouch-keyshidden-dpad")
class TvHomeChipsDpadTest {
    private val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain
        .outerRule(
            object : org.junit.rules.ExternalResource() {
                override fun before() {
                    androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
                }
            },
        )
        .around(composeRule)

    private val compose get() = composeRule
    private val c get() = ApplicationProvider.getApplicationContext<StreamTubeApp>().container

    @org.junit.Before fun warmUp() {
        warmUpNativeGraphics()
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun tvHomeChipsLeftStaysInRow() {
        val hooks = object : ActivityHooks {
            override val isInPictureInPicture = false
            override fun setFullscreen(on: Boolean, portraitVideo: Boolean) {}
            override fun ensureMediaSession() {}
        }
        val keyboardInputMode = object : androidx.compose.ui.input.InputModeManager {
            override val inputMode = androidx.compose.ui.input.InputMode.Keyboard
            override fun requestInputMode(inputMode: androidx.compose.ui.input.InputMode) = true
        }
        compose.setContent {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides keyboardInputMode) {
                StreamTubeTheme(c.settings.current) {
                    com.valortube.android.ui.tv.TvApp(container = c, hooks = hooks, links = emptyFlow())
                }
            }
        }

        // Chips render once the initial feed load resolves (Loading… until then).
        compose.waitUntil(60_000) {
            runCatching { compose.onNode(hasText("Live")).fetchSemanticsNode(); true }.getOrDefault(false)
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()

        fun press(key: androidx.compose.ui.input.key.Key) {
            compose.onRoot().performKeyInput {
                keyDown(key)
                keyUp(key)
            }
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }

        // Focus the Live chip directly, then Left must walk the row (Sports,
        // News, …) — the drawer pressing Left mid-row was the reported bug.
        compose.onNode(hasText("Live")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onNode(hasText("Live")).assertIsFocused()

        // "Music"/"Gaming" also exist as trending-shelf titles; match the focused node only.
        fun assertChipFocused(label: String) {
            compose.onAllNodes(hasText(label)).filter(androidx.compose.ui.test.isFocused()).assertCountEquals(1)
        }

        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        assertChipFocused("Sports")
        compose.onNode(hasText("Subscriptions")).assertDoesNotExist()

        // Walk to the first chip; only there does Left open the drawer.
        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        assertChipFocused("News")
        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        assertChipFocused("Gaming")
        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        assertChipFocused("Music")
        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        assertChipFocused("Recently uploaded")
        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        assertChipFocused("All")
        compose.onNode(hasText("Subscriptions")).assertDoesNotExist()

        // Shelf cards had the same Left escape (verified by probe): Down to the
        // first shelf card, Right to the next, Left must return — no drawer.
        fun focusedText(): String {
            val nodes = compose.onAllNodes(androidx.compose.ui.test.isFocused()).fetchSemanticsNodes()
            return nodes.joinToString(" | ") { n ->
                val texts = mutableListOf<String>()
                fun walk(node: androidx.compose.ui.semantics.SemanticsNode) {
                    node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.forEach { texts += it.text }
                    node.children.forEach { walk(it) }
                }
                walk(n); texts.joinToString(",")
            }
        }
        press(androidx.compose.ui.input.key.Key.DirectionDown)
        val firstCard = focusedText()
        org.junit.Assert.assertTrue("expected a focused shelf card, was [$firstCard]", firstCard.isNotBlank() && firstCard != "All")
        press(androidx.compose.ui.input.key.Key.DirectionRight)
        val secondCard = focusedText()
        org.junit.Assert.assertNotEquals(firstCard, secondCard)
        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        org.junit.Assert.assertEquals(firstCard, focusedText())
        compose.onNode(hasText("Subscriptions")).assertDoesNotExist()

        // Back up to the chips (All or Recently uploaded, by x), walk to All,
        // and only there does Left open the drawer.
        press(androidx.compose.ui.input.key.Key.DirectionUp)
        if (focusedText().contains("Recently uploaded")) {
            press(androidx.compose.ui.input.key.Key.DirectionLeft)
        }
        assertChipFocused("All")
        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        compose.onNode(hasText("Subscriptions")).assertExists()
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun tvHomeHeldAndFastLeftDoesNotOpenSidebar() {
        val hooks = object : ActivityHooks {
            override val isInPictureInPicture = false
            override fun setFullscreen(on: Boolean, portraitVideo: Boolean) {}
            override fun ensureMediaSession() {}
        }
        val keyboardInputMode = object : androidx.compose.ui.input.InputModeManager {
            override val inputMode = androidx.compose.ui.input.InputMode.Keyboard
            override fun requestInputMode(inputMode: androidx.compose.ui.input.InputMode) = true
        }
        compose.setContent {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides keyboardInputMode) {
                StreamTubeTheme(c.settings.current) {
                    com.valortube.android.ui.tv.TvApp(container = c, hooks = hooks, links = emptyFlow())
                }
            }
        }

        compose.waitUntil(60_000) {
            runCatching { compose.onNode(hasText("Live")).fetchSemanticsNode(); true }.getOrDefault(false)
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()

        compose.onNode(hasText("Live")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onNode(hasText("Live")).assertIsFocused()

        // Rapid Left taps (60ms apart) past "All" must stop at "All" without opening sidebar.
        repeat(8) {
            compose.onRoot().performKeyInput {
                keyDown(androidx.compose.ui.input.key.Key.DirectionLeft)
                keyUp(androidx.compose.ui.input.key.Key.DirectionLeft)
            }
            compose.mainClock.advanceTimeBy(60)
            compose.waitForIdle()
        }
        compose.onAllNodes(hasText("All")).filter(androidx.compose.ui.test.isFocused()).assertCountEquals(1)
        compose.onNode(hasText("Subscriptions")).assertDoesNotExist()

        // Held Left repeat (repeatCount > 0) on "All" must NOT open sidebar.
        compose.onRoot().performKeyPress(
            androidx.compose.ui.input.key.KeyEvent(
                android.view.KeyEvent(0L, 0L, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_DPAD_LEFT, 2),
            ),
        )
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onAllNodes(hasText("All")).filter(androidx.compose.ui.test.isFocused()).assertCountEquals(1)
        compose.onNode(hasText("Subscriptions")).assertDoesNotExist()

        // Deliberate Left press after pausing > 220ms on "All" opens the sidebar.
        compose.mainClock.advanceTimeBy(350)
        compose.onRoot().performKeyInput {
            keyDown(androidx.compose.ui.input.key.Key.DirectionLeft)
            keyUp(androidx.compose.ui.input.key.Key.DirectionLeft)
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        compose.onNode(hasText("Subscriptions")).assertExists()
    }
}

/** Verifies TV Settings root & category D-pad navigation, focus landing, and search bar escape. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-normal-long-notround-land-television-night-320dpi-notouch-keyshidden-dpad")
class TvSettingsDpadTest {
    private val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain
        .outerRule(
            object : org.junit.rules.ExternalResource() {
                override fun before() {
                    androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
                }
            },
        )
        .around(composeRule)

    private val compose get() = composeRule
    private val c get() = ApplicationProvider.getApplicationContext<StreamTubeApp>().container

    @org.junit.Before fun warmUp() {
        warmUpNativeGraphics()
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun tvSettingsNavigationAndSearchDpad() {
        val hooks = object : ActivityHooks {
            override val isInPictureInPicture = false
            override fun setFullscreen(on: Boolean, portraitVideo: Boolean) {}
            override fun ensureMediaSession() {}
        }
        val keyboardInputMode = object : androidx.compose.ui.input.InputModeManager {
            override val inputMode = androidx.compose.ui.input.InputMode.Keyboard
            override fun requestInputMode(inputMode: androidx.compose.ui.input.InputMode) = true
        }
        compose.setContent {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides keyboardInputMode) {
                StreamTubeTheme(c.settings.current) {
                    com.valortube.android.ui.tv.TvApp(container = c, hooks = hooks, links = emptyFlow())
                }
            }
        }

        // Wait for splash to clear (850ms) without waiting on live network.
        compose.mainClock.advanceTimeBy(1200)
        compose.waitForIdle()

        fun press(key: androidx.compose.ui.input.key.Key) {
            compose.onRoot().performKeyInput {
                keyDown(key)
                keyUp(key)
            }
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }

        fun pressBack() {
            compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
        }

        fun assertFocusedText(text: String) {
            compose.onAllNodes(hasText(text)).filter(androidx.compose.ui.test.isFocused()).assertCountEquals(1)
        }

        // Open sidebar drawer -> select Settings -> landing focus lands on "Sign in" (settings list), NOT search field.
        pressBack()
        compose.onNode(hasText("Subscriptions")).assertExists()
        repeat(4) { press(androidx.compose.ui.input.key.Key.DirectionDown) }
        assertFocusedText("Settings")
        press(androidx.compose.ui.input.key.Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()

        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        assertFocusedText("Sign in")

        // Single DirectionDown steps cleanly row-by-row (1 focus stop per BaseRow).
        press(androidx.compose.ui.input.key.Key.DirectionDown)
        assertFocusedText("General")
        press(androidx.compose.ui.input.key.Key.DirectionDown)
        assertFocusedText("Feed & content")
        press(androidx.compose.ui.input.key.Key.DirectionDown)
        assertFocusedText("Player")

        // Single Center opens Player category and lands focus on first interactive setting row.
        press(androidx.compose.ui.input.key.Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        assertFocusedText("Default quality on Wi-Fi")

        // Navigate down to "Remember last quality" and toggle it with a single Center press.
        press(androidx.compose.ui.input.key.Key.DirectionDown)
        assertFocusedText("Default quality on mobile data")
        press(androidx.compose.ui.input.key.Key.DirectionDown)
        assertFocusedText("Remember last quality")
        val before = c.settings.settings.value.rememberQuality
        press(androidx.compose.ui.input.key.Key.DirectionCenter)
        compose.waitUntil(10_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
            c.settings.settings.value.rememberQuality != before
        }

        // Back to Settings root -> Up focuses "Search settings" pill -> Down returns to "Sign in" without trapping focus.
        pressBack()
        assertFocusedText("Sign in")
        press(androidx.compose.ui.input.key.Key.DirectionUp)
        assertFocusedText("Search settings")
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        press(androidx.compose.ui.input.key.Key.DirectionDown)
        assertFocusedText("Sign in")

        // Center on "Search settings" enters edit mode; typing filters results; Down exits edit mode to first result.
        press(androidx.compose.ui.input.key.Key.DirectionUp)
        assertFocusedText("Search settings")
        press(androidx.compose.ui.input.key.Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(200)
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.onNode(hasSetTextAction()).performTextInput("autoplay")
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onNode(hasText("Autoplay next video")).assertExists()

        press(androidx.compose.ui.input.key.Key.DirectionDown)
        compose.mainClock.advanceTimeBy(200)
        compose.waitForIdle()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        assertFocusedText("Autoplay next video")
    }
}
