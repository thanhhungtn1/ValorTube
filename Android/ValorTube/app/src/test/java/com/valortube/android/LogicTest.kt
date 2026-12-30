package com.valortube.android

import android.app.Application
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.valortube.android.data.ContentFilter
import com.valortube.android.data.backup.SubscriptionFormats
import com.valortube.android.data.db.Subscription
import com.valortube.android.data.location.DeviceRegion
import com.valortube.android.data.model.VideoItem
import com.valortube.android.data.prefs.AppSettings
import com.valortube.android.data.prefs.SbCategory
import com.valortube.android.data.prefs.SegmentAction
import com.valortube.android.data.prefs.decodeSbActions
import com.valortube.android.data.prefs.encodeSbActions
import com.valortube.android.ui.FormFactor
import com.valortube.android.ui.components.parseTimestamp
import com.valortube.android.player.QualityOption
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.snapshotFlow
import com.valortube.android.ui.detectFormFactor
import com.valortube.android.ui.screens.library.dayLabel
import com.valortube.android.ui.screens.watch.PlayerSheetState
import com.valortube.android.ui.screens.watch.SheetProgress
import com.valortube.android.ui.tv.TvFocusMemory
import com.valortube.android.ui.tv.appendUniqueVideos
import com.valortube.android.ui.tv.splitIntoShelves
import com.valortube.android.ui.tv.tvQualityLabel
import com.valortube.android.util.Format
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import java.time.LocalDate
import java.time.ZoneId
import com.valortube.android.download.DownloadRepository
import com.valortube.android.player.PlayerState
import com.valortube.android.ui.youTubeReason

/** Pure logic: formats, filters, settings encoding and subscription file formats. */
@RunWith(RobolectricTestRunner::class)
class LogicTest {
    private val id1 = "UCXuqSBlHAE6Xw-yeJA0Tunw"
    private val id2 = "UC-lHJZR3Gqxm24_Vd_AJ5Yw"

    @Test fun formatting() {
        assertEquals("3:05", Format.duration(185))
        assertEquals("1:01:01", Format.duration(3661))
        assertEquals("0:00", Format.position(0))
        assertEquals("a • b", Format.meta("a", null, "", "b"))
    }

    @Test fun timestamps() {
        assertEquals(65L, parseTimestamp("1:05"))
        assertEquals(3723L, parseTimestamp("1:02:03"))
    }

    @Test fun automaticRegionFollowsDeviceLocation() {
        // Explicit region always wins, wherever the device is.
        assertEquals("US", DeviceRegion.resolveRegion("US", "VN", "DE"))
        // Automatic: current device location, normalised.
        assertEquals("VN", DeviceRegion.resolveRegion("", "vn", "DE"))
        assertEquals("JP", DeviceRegion.resolveRegion("  ", " jp ", "DE"))
        // No location fix: system locale, then US — never a blank or junk code.
        assertEquals("DE", DeviceRegion.resolveRegion("", null, "de"))
        assertEquals("DE", DeviceRegion.resolveRegion("", "UK", "DE"))
        assertEquals("US", DeviceRegion.resolveRegion("", null, ""))
        assertEquals("US", DeviceRegion.resolveRegion("", "vietnam", "xx"))
    }

    @Test fun countryCodesAreValidated() {
        assertEquals("VN", DeviceRegion.validCountry("vn"))
        assertEquals(null, DeviceRegion.validCountry("UK")) // ISO code is GB
        assertEquals(null, DeviceRegion.validCountry("VNM"))
        assertEquals(null, DeviceRegion.validCountry(null))
        assertEquals(null, DeviceRegion.validCountry(""))
    }

    @Test fun sponsorBlockActionsRoundTrip() {
        val m = SbCategory.entries.associate { it.key to SegmentAction.Ask }.toMutableMap()
        m["sponsor"] = SegmentAction.Off
        val back = decodeSbActions(encodeSbActions(m))
        assertEquals(SegmentAction.Off, back["sponsor"])
        assertEquals(SegmentAction.Ask, back["intro"])
        // Missing or broken entries fall back to the defaults.
        assertEquals(SbCategory.Sponsor.default, decodeSbActions("garbage")["sponsor"])
    }

    @Test fun contentFilter() {
        val s = AppSettings(hideShorts = true, hideWatched = true, blockedKeywords = setOf("Reaction"))
        val f = ContentFilter(s, setOf("https://www.youtube.com/channel/blocked"), setOf("watched"))
        val ok = VideoItem("a", "Normal video", channelUrl = "x")
        assertTrue(f.allowsVideo(ok))
        assertFalse(f.allowsVideo(ok.copy(isShort = true)))
        assertTrue(f.allowsVideo(ok.copy(isShort = true), allowShorts = true))
        assertFalse(f.allowsVideo(ok.copy(id = "watched")))
        assertFalse(f.allowsVideo(ok.copy(title = "My reaction to this")))
        assertFalse(f.allowsVideo(ok.copy(channelUrl = "https://www.youtube.com/channel/blocked")))
    }

    @Test fun notInterestedVideosStayOutOfFeeds() {
        val f = ContentFilter(AppSettings(notInterested = setOf("gone")), emptySet(), emptySet())
        assertFalse(f.allowsVideo(VideoItem("gone", "Marked")))
        assertTrue(f.allowsVideo(VideoItem("kept", "Not marked")))
    }

    @Test fun recommendedVideoKeepsTheCurrentOneForPrevious() {
        fun v(id: String) = VideoItem(id, id)
        val a = PlayerState(current = v("a"), queue = listOf(v("a")), queueIndex = 0)
        val b = a.withRecommended(v("b"))
        assertEquals(listOf("a", "b"), b.queue.map { it.id })
        assertEquals(1, b.queueIndex)
        assertTrue(b.hasPrevious)
        // a second pick keeps the whole way back, and nothing is queued after it: autoplay decides what follows
        val c = b.copy(current = v("b")).withRecommended(v("c"))
        assertEquals(listOf("a", "b", "c"), c.queue.map { it.id })
        assertEquals(c.queue.lastIndex, c.queueIndex)
        // picking an earlier video again moves it instead of repeating it
        assertEquals(listOf("b", "c", "a"), c.copy(current = v("c")).withRecommended(v("a")).queue.map { it.id })
        assertEquals(listOf("a", "b"), PlayerState(current = v("a")).withRecommended(v("b")).queue.map { it.id })
    }

    @Test fun captionAlignmentMovesTextCuesToTheChosenSide() {
        val cue = androidx.media3.common.text.Cue.Builder().setText("Hello").setPosition(0f).setPositionAnchor(androidx.media3.common.text.Cue.ANCHOR_TYPE_START).setSize(1f).build()
        val left = com.valortube.android.ui.screens.watch.alignCaptionCue(cue, "left")
        assertEquals(android.text.Layout.Alignment.ALIGN_NORMAL, left.textAlignment)
        assertEquals(androidx.media3.common.text.Cue.ANCHOR_TYPE_START, left.positionAnchor)
        assertEquals(0.05f, left.position, 0.0001f)
        assertEquals(androidx.media3.common.text.Cue.DIMEN_UNSET, left.size, 0.0001f)
        val center = com.valortube.android.ui.screens.watch.alignCaptionCue(cue, "center")
        assertEquals(android.text.Layout.Alignment.ALIGN_CENTER, center.textAlignment)
        assertEquals(androidx.media3.common.text.Cue.ANCHOR_TYPE_MIDDLE, center.positionAnchor)
        assertEquals(0.5f, center.position, 0.0001f)
        val right = com.valortube.android.ui.screens.watch.alignCaptionCue(cue, "right")
        assertEquals(android.text.Layout.Alignment.ALIGN_OPPOSITE, right.textAlignment)
        assertEquals(androidx.media3.common.text.Cue.ANCHOR_TYPE_END, right.positionAnchor)
        assertEquals(0.95f, right.position, 0.0001f)
        assertEquals("center", com.valortube.android.ui.screens.watch.normalizeCaptionAlign("top"))
        assertEquals("right", com.valortube.android.ui.screens.watch.normalizeCaptionAlign("right"))
    }

    @Test fun filmstripMovesTimeWithTheFinger() {
        val board = com.valortube.android.data.model.StoryboardSet(listOf("u"), 160, 90, 60, 2_000, 5, 5)
        val scale = com.valortube.android.ui.screens.watch.FilmScale(board, 120_000)
        assertEquals(12_000L, scale.moved(10_000, -100f, 100f, 120_000))
        assertEquals(9_000L, scale.moved(10_000, 50f, 100f, 120_000))
        assertEquals(0L, scale.moved(1_000, 500f, 100f, 120_000))
        assertEquals(120_000L, scale.moved(119_000, -500f, 100f, 120_000))
        assertEquals(1_000L, com.valortube.android.ui.screens.watch.FilmScale(null, 20_000).frameMs)
    }

    @Test fun theIconFollowsThePickedAccent() {
        assertEquals(AppIcon.Ember, AppIcon.of(null))
        AppIcon.entries.forEach { assertEquals(it, AppIcon.of(it.accent)) }
        assertEquals(AppIcon.Blue, AppIcon.of(0xFF3090F0))
    }

    @Test fun historyDayLabels() {
        val today = LocalDate.of(2026, 3, 18)
        fun ms(d: LocalDate) = d.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals("Today", dayLabel(ms(today), today))
        assertEquals("Yesterday", dayLabel(ms(today.minusDays(1)), today))
        assertEquals("Monday", dayLabel(ms(LocalDate.of(2026, 3, 16)), today))
        assertEquals("Jan 2", dayLabel(ms(LocalDate.of(2026, 1, 2)), today))
        assertEquals("Dec 31, 2025", dayLabel(ms(LocalDate.of(2025, 12, 31)), today))
    }

    private val subs = listOf(
        Subscription(SubscriptionFormats.channelUrl(id1), id1, "Marques Brownlee", null),
        Subscription(SubscriptionFormats.channelUrl(id2), id2, "Tom, \"Scott\" & Co", null),
    )

    @Test fun newPipeRoundTrip() {
        val text = SubscriptionFormats.toNewPipe(subs)
        assertEquals(SubscriptionFormats.Format.NewPipe, SubscriptionFormats.detect(text))
        assertEquals(subs.map { it.channelId to it.name }, SubscriptionFormats.parse(text, SubscriptionFormats.Format.NewPipe).map { it.channelId to it.name })
    }

    @Test fun opmlRoundTrip() {
        val text = SubscriptionFormats.toOpml(subs)
        assertEquals(SubscriptionFormats.Format.Opml, SubscriptionFormats.detect(text))
        assertEquals(subs.map { it.channelId to it.name }, SubscriptionFormats.parse(text, SubscriptionFormats.Format.Opml).map { it.channelId to it.name })
    }

    @Test fun takeoutRoundTrip() {
        val text = SubscriptionFormats.toTakeoutCsv(subs)
        assertEquals(SubscriptionFormats.Format.Takeout, SubscriptionFormats.detect(text))
        assertEquals(subs.map { it.channelId to it.name }, SubscriptionFormats.parse(text, SubscriptionFormats.Format.Takeout).map { it.channelId to it.name })
    }

    @Test fun realTakeoutFile() {
        // Exactly what Google Takeout writes, including the BOM and Windows line endings.
        val text = "﻿Channel Id,Channel Url,Channel Title\r\n$id1,http://www.youtube.com/channel/$id1,Marques Brownlee\r\n\r\n"
        val parsed = SubscriptionFormats.parse(text, SubscriptionFormats.detect(text)!!)
        assertEquals(listOf(id1 to "Marques Brownlee"), parsed.map { it.channelId to it.name.trim() })
    }

    @Test fun freeTubeProfiles() {
        val text = """{"name":"All Channels","bgColor":"#000","textColor":"#fff","subscriptions":[{"id":"$id1","name":"MKBHD","thumbnail":"https://yt3.ggpht.com/a.jpg"},{"id":"$id2","name":"Tom"}],"_id":"allChannels"}
{"name":"Tech","subscriptions":[{"id":"$id1","name":"MKBHD"}],"_id":"x1"}
"""
        assertEquals(SubscriptionFormats.Format.FreeTube, SubscriptionFormats.detect(text))
        val parsed = SubscriptionFormats.parse(text, SubscriptionFormats.Format.FreeTube)
        assertEquals(listOf(id1, id2), parsed.map { it.channelId })
        assertEquals("https://yt3.ggpht.com/a.jpg", parsed.first().avatar)
    }

    @Test fun newPipeIgnoresOtherServices() {
        val text = """{"app_version":"0.27.0","app_version_int":1001,"subscriptions":[
            {"service_id":0,"url":"https://www.youtube.com/channel/$id1","name":"A"},
            {"service_id":1,"url":"https://soundcloud.com/someone","name":"B"}]}"""
        assertEquals(listOf(id1), SubscriptionFormats.parse(text, SubscriptionFormats.detect(text)!!).map { it.channelId })
    }

    @Test fun formFactorDetection() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val pm = Shadows.shadowOf(ctx.packageManager)
        val ui = Shadows.shadowOf(ctx.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager)
        val portraitPhone = Configuration().apply {
            orientation = Configuration.ORIENTATION_PORTRAIT
            screenWidthDp = 411
        }
        val landscapeWide = Configuration().apply {
            orientation = Configuration.ORIENTATION_LANDSCAPE
            screenWidthDp = 853
        }

        pm.setSystemFeature(PackageManager.FEATURE_TOUCHSCREEN, true)
        pm.setSystemFeature(PackageManager.FEATURE_LEANBACK, false)
        pm.setSystemFeature(PackageManager.FEATURE_AUTOMOTIVE, false)
        ui.currentModeType = Configuration.UI_MODE_TYPE_NORMAL

        assertEquals(FormFactor.Phone, detectFormFactor(ctx, portraitPhone, "auto"))
        assertEquals(FormFactor.CarBox, detectFormFactor(ctx, landscapeWide, "auto"))

        // Explicit overrides always win.
        assertEquals(FormFactor.Tv, detectFormFactor(ctx, portraitPhone, "tv"))
        assertEquals(FormFactor.CarBox, detectFormFactor(ctx, portraitPhone, "car"))
        assertEquals(FormFactor.Phone, detectFormFactor(ctx, landscapeWide, "phone"))

        // Missing touchscreen (generic AOSP TV box without Leanback) routes to Tv.
        pm.setSystemFeature(PackageManager.FEATURE_TOUCHSCREEN, false)
        assertEquals(FormFactor.Tv, detectFormFactor(ctx, landscapeWide, "auto"))

        // Leanback or TV UI mode routes to Tv even with touchscreen reported.
        pm.setSystemFeature(PackageManager.FEATURE_TOUCHSCREEN, true)
        pm.setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        assertEquals(FormFactor.Tv, detectFormFactor(ctx, portraitPhone, "auto"))
        pm.setSystemFeature(PackageManager.FEATURE_LEANBACK, false)
        ui.currentModeType = Configuration.UI_MODE_TYPE_TELEVISION
        assertEquals(FormFactor.Tv, detectFormFactor(ctx, portraitPhone, "auto"))

        // Automotive feature or CAR UI mode routes to CarBox even in portrait.
        ui.currentModeType = Configuration.UI_MODE_TYPE_CAR
        assertEquals(FormFactor.CarBox, detectFormFactor(ctx, portraitPhone, "auto"))
        ui.currentModeType = Configuration.UI_MODE_TYPE_NORMAL
        pm.setSystemFeature(PackageManager.FEATURE_AUTOMOTIVE, true)
        assertEquals(FormFactor.CarBox, detectFormFactor(ctx, portraitPhone, "auto"))
    }

    @Test fun tvQuickQualityLabels() {
        val qualities = listOf(
            QualityOption(2160, 60, "2160p60"),
            QualityOption(1080, 30, "1080p"),
            QualityOption(720, 30, "720p"),
            QualityOption(480, 30, "480p"),
        )
        // Automatic: shows the rung actually playing, once known.
        assertEquals("Auto (1080p)", tvQualityLabel(0, 1080, qualities))
        assertEquals("Auto", tvQualityLabel(0, 0, qualities))
        // Explicit rung: its label from the track list, else "<height>p".
        assertEquals("2160p60", tvQualityLabel(2160, 1080, qualities))
        assertEquals("720p", tvQualityLabel(720, 1080, qualities))
        assertEquals("360p", tvQualityLabel(360, 1080, qualities))
    }

    @Test fun tvHomeShelfPaginationHelpers() {
        val v1 = VideoItem("a1", "One")
        val v2 = VideoItem("a2", "Two")
        val v3 = VideoItem("a3", "Three")
        val merged = appendUniqueVideos(listOf(v1, v2), listOf(v2, v3, v1))
        assertEquals(listOf("a1", "a2", "a3"), merged.map { it.id })

        val many = (1..20).map { VideoItem("id$it", "Video $it") }
        val shelves = splitIntoShelves(many, "cat:Music", listOf("Top in Music", "Popular in Music"), chunkSize = 14)
        assertEquals(2, shelves.size)
        assertEquals("Top in Music", shelves[0].title)
        assertEquals(14, shelves[0].videos.size)
        assertEquals("Popular in Music", shelves[1].title)
        assertEquals(6, shelves[1].videos.size)
    }

    @Test fun tvEdgeLeftGuardBlocksRepeatAndFastTaps() {
        val memory = TvFocusMemory()
        // Initial deliberate edge Left opens sidebar.
        assertFalse(memory.shouldBlockEdgeLeft(repeatCount = 0, eventTimeMs = 1_000L))

        // Held Left repeat (repeatCount > 0) is always blocked.
        assertTrue(memory.shouldBlockEdgeLeft(repeatCount = 1, eventTimeMs = 1_500L))
        assertTrue(memory.shouldBlockEdgeLeft(repeatCount = 4, eventTimeMs = 1_800L))

        // Fast Left step right before hitting index 0 is blocked within cooldownMs (220ms).
        memory.recordLeftStep(2_000L)
        assertTrue(memory.shouldBlockEdgeLeft(repeatCount = 0, eventTimeMs = 2_080L))
        assertTrue(memory.shouldBlockEdgeLeft(repeatCount = 0, eventTimeMs = 2_250L))

        // Deliberate Left press after pausing > 220ms is allowed to open the sidebar.
        assertFalse(memory.shouldBlockEdgeLeft(repeatCount = 0, eventTimeMs = 2_600L))
    }

    @Test fun sheetProgressClampsOvershoot() = runBlocking {
        val progress = SheetProgress(1f)
        progress.snapTo(-0.5f)
        assertEquals(0f, progress.value, 0f)
        assertEquals(0f, progress.targetValue, 0f)
        progress.snapTo(1.5f)
        assertEquals(1f, progress.value, 0f)
        assertEquals(1f, progress.targetValue, 0f)

        val stepClock = object : MonotonicFrameClock {
            private var timeNanos = 0L
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                timeNanos += 8_000_000L
                return onFrame(timeNanos)
            }
        }

        val observed = mutableListOf<Float>()
        suspend fun runAndAssert(start: Float, target: Float, velocity: Float) {
            progress.snapTo(start)
            observed.clear()
            val collector = launch {
                snapshotFlow { progress.value }.collect { observed += it }
            }
            kotlinx.coroutines.withContext(stepClock) {
                progress.animateTo(target, velocity)
            }
            collector.cancel()
            assertEquals(target, progress.value, 0f)
            assertEquals(target, progress.targetValue, 0f)
            assertTrue("Expected all frames in 0..1, saw $observed", observed.all { it in 0f..1f })
        }

        runAndAssert(start = 0f, target = 1f, velocity = 0f)
        runAndAssert(start = 0f, target = 1f, velocity = 15f)
        runAndAssert(start = 1f, target = 0f, velocity = 0f)
        runAndAssert(start = 1f, target = 0f, velocity = -15f)
    }

    @Test fun playerSheetCollapseFromFullscreenMinimizesDirectly() = runBlocking {
        val sheet = PlayerSheetState().apply {
            fullscreen = true
            panel = com.valortube.android.ui.screens.watch.WatchPanel.Comments
        }
        val stepClock = object : MonotonicFrameClock {
            private var timeNanos = 0L
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                timeNanos += 8_000_000L
                return onFrame(timeNanos)
            }
        }
        sheet.panel = null
        kotlinx.coroutines.withContext(stepClock) {
            sheet.collapse()
        }
        assertFalse(sheet.fullscreen)
        assertEquals(0f, sheet.progress.value, 0f)
        assertEquals(0f, sheet.progress.targetValue, 0f)
    }

    @Test fun playerSheetExpandToFullscreenSetsFullscreenAndClearsPanel() = runBlocking {
        val sheet = PlayerSheetState().apply {
            fullscreen = false
            panel = com.valortube.android.ui.screens.watch.WatchPanel.Comments
            progress.snapTo(0f)
        }
        val stepClock = object : MonotonicFrameClock {
            private var timeNanos = 0L
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                timeNanos += 8_000_000L
                return onFrame(timeNanos)
            }
        }
        kotlinx.coroutines.withContext(stepClock) {
            sheet.expandToFullscreen()
        }
        assertTrue(sheet.fullscreen)
        assertEquals(null, sheet.panel)
        assertEquals(1f, sheet.progress.value, 0f)
        assertEquals(1f, sheet.progress.targetValue, 0f)
    }

    @Test fun coreFallbackDecisionSkipsAgeAndPrivateErrors() {
        assertTrue(
            com.valortube.android.data.shouldFallbackToCore(
                org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException("This video is not available"),
            ),
        )
        assertFalse(
            com.valortube.android.data.shouldFallbackToCore(
                org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException("age-restricted"),
            ),
        )
        assertTrue(
            com.valortube.android.data.shouldFallbackToCore(
                org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException("age-restricted"),
                hasAccountAuth = true,
            ),
        )
        assertFalse(
            com.valortube.android.data.shouldFallbackToCore(
                org.schabi.newpipe.extractor.exceptions.PrivateContentException("private"),
            ),
        )
        assertFalse(
            com.valortube.android.data.shouldFallbackToCore(
                kotlinx.coroutines.CancellationException("cancelled"),
            ),
        )
    }

    @Test fun coreDetailsMappingProducesPlayableHlsVideoDetailsAndStoryboard() {
        val core = uniffi.rusttube_android_ffi.FfiStreamInfo(
            id = "-l-HZXD59vI",
            title = "Doraemon",
            author = "POPS Kids",
            channelId = "UC1234567890123456789012",
            lengthSecs = 1469uL,
            viewCount = 12345uL,
            description = "Episode 688",
            isLive = false,
            hlsUrl = "https://manifest.googlevideo.com/api/manifest/hls_variant/example.m3u8",
            hlsOnly = true,
            source = "ios_kids",
            loudnessDb = -18.5,
            originalLanguage = "vi",
            defaultCaptionIndex = null,
            formats = emptyList(),
            captions = listOf(
                uniffi.rusttube_android_ffi.FfiCaption(
                    lang = "vi",
                    name = "Vietnamese",
                    url = "https://www.youtube.com/api/timedtext?lang=vi&fmt=vtt",
                    json3Url = null,
                    auto = false,
                ),
            ),
            storyboard = uniffi.rusttube_android_ffi.FfiStoryboard(
                urlTemplate = "https://i.ytimg.com/sb/-l-HZXD59vI/storyboard3_L2/\$M.jpg?sigh=abc",
                width = 160u,
                height = 90u,
                count = 51u,
                cols = 5u,
                rows = 5u,
                intervalMs = 10000u,
            ),
        )
        val details = com.valortube.android.data.mapCoreDetails("-l-HZXD59vI", core)
        assertEquals("Doraemon", details.title)
        assertEquals("https://www.youtube.com/channel/UC1234567890123456789012", details.channelUrl)
        assertEquals(1469L, details.durationSec)
        assertEquals("https://manifest.googlevideo.com/api/manifest/hls_variant/example.m3u8", details.hlsUrl)
        assertTrue(details.videoStreams.isEmpty())
        assertTrue(details.audioStreams.isEmpty())
        assertTrue(details.muxedStreams.isEmpty())
        assertEquals(1, details.captions.size)
        assertEquals("vi", details.captions[0].language)
        assertEquals(1, details.storyboards.size)
        assertEquals(
            listOf(
                "https://i.ytimg.com/sb/-l-HZXD59vI/storyboard3_L2/0.jpg?sigh=abc",
                "https://i.ytimg.com/sb/-l-HZXD59vI/storyboard3_L2/1.jpg?sigh=abc",
                "https://i.ytimg.com/sb/-l-HZXD59vI/storyboard3_L2/2.jpg?sigh=abc",
            ),
            details.storyboards[0].urls,
        )
        val source = com.valortube.android.player.MediaSources.build(details, audioOnly = false)
        assertTrue(source is androidx.media3.exoplayer.hls.HlsMediaSource)
    }

    @Test fun coreDetailsMappingProducesPlayableMuxedVideoDetails() {
        val core = uniffi.rusttube_android_ffi.FfiStreamInfo(
            id = "C_Wt5jFtOQs",
            title = "Doraemon Ep 687",
            author = "POPS Kids",
            channelId = "UC1234567890123456789012",
            lengthSecs = 1072uL,
            viewCount = 50000uL,
            description = "Episode 687",
            isLive = false,
            hlsUrl = null,
            hlsOnly = false,
            source = "tv_simply",
            loudnessDb = -14.0,
            originalLanguage = "vi",
            defaultCaptionIndex = null,
            formats = listOf(
                uniffi.rusttube_android_ffi.FfiStreamFormat(
                    itag = 18u,
                    url = "https://rr1---sn.googlevideo.com/videoplayback?itag=18",
                    mimeType = "video/mp4",
                    codecs = "avc1.42001E, mp4a.40.2",
                    bitrate = 500_000uL,
                    width = 640u,
                    height = 360u,
                    fps = 24u,
                    qualityLabel = "360p",
                    audioLanguage = null,
                    audioDefault = true,
                    contentLength = null,
                    isAudio = false,
                    isMuxed = true,
                    initStart = null,
                    initEnd = null,
                    indexStart = null,
                    indexEnd = null,
                ),
            ),
            captions = emptyList(),
            storyboard = null,
        )
        val details = com.valortube.android.data.mapCoreDetails("C_Wt5jFtOQs", core)
        assertEquals("Doraemon Ep 687", details.title)
        assertEquals(null, details.hlsUrl)
        assertTrue(details.videoStreams.isEmpty())
        assertTrue(details.audioStreams.isEmpty())
        assertEquals(1, details.muxedStreams.size)
        assertEquals("360p", details.muxedStreams[0].qualityLabel)
        val source = com.valortube.android.player.MediaSources.build(details, audioOnly = false)
        assertTrue(source is androidx.media3.exoplayer.source.ProgressiveMediaSource)
    }

    @Test fun coreAdaptiveFormatsBuildDashMediaSource() {
        val core = uniffi.rusttube_android_ffi.FfiStreamInfo(
            id = "C_Wt5jFtOQs",
            title = "Doraemon Ep 687",
            author = "POPS Kids",
            channelId = "UC1234567890123456789012",
            lengthSecs = 1072uL,
            viewCount = 50000uL,
            description = "Episode 687",
            isLive = false,
            hlsUrl = null,
            hlsOnly = false,
            source = "tv-account",
            loudnessDb = -14.0,
            originalLanguage = "vi",
            defaultCaptionIndex = null,
            formats = listOf(
                uniffi.rusttube_android_ffi.FfiStreamFormat(
                    itag = 137u,
                    url = "https://rr1---sn.googlevideo.com/videoplayback?itag=137",
                    mimeType = "video/mp4",
                    codecs = "avc1.640028",
                    bitrate = 2_500_000uL,
                    width = 1920u,
                    height = 1080u,
                    fps = 24u,
                    qualityLabel = "1080p",
                    audioLanguage = null,
                    audioDefault = true,
                    contentLength = 175_449_001uL,
                    isAudio = false,
                    isMuxed = false,
                    initStart = 0uL,
                    initEnd = 740uL,
                    indexStart = 741uL,
                    indexEnd = 3256uL,
                ),
                uniffi.rusttube_android_ffi.FfiStreamFormat(
                    itag = 136u,
                    url = "https://rr1---sn.googlevideo.com/videoplayback?itag=136",
                    mimeType = "video/mp4",
                    codecs = "avc1.4D401F",
                    bitrate = 1_200_000uL,
                    width = 1280u,
                    height = 720u,
                    fps = 24u,
                    qualityLabel = "720p",
                    audioLanguage = null,
                    audioDefault = true,
                    contentLength = 90_000_000uL,
                    isAudio = false,
                    isMuxed = false,
                    initStart = 0uL,
                    initEnd = 740uL,
                    indexStart = 741uL,
                    indexEnd = 3256uL,
                ),
                uniffi.rusttube_android_ffi.FfiStreamFormat(
                    itag = 140u,
                    url = "https://rr1---sn.googlevideo.com/videoplayback?itag=140",
                    mimeType = "audio/mp4",
                    codecs = "mp4a.40.2",
                    bitrate = 128_000uL,
                    width = 0u,
                    height = 0u,
                    fps = 0u,
                    qualityLabel = "",
                    audioLanguage = "vi",
                    audioDefault = true,
                    contentLength = 17_344_388uL,
                    isAudio = true,
                    isMuxed = false,
                    initStart = 0uL,
                    initEnd = 631uL,
                    indexStart = 632uL,
                    indexEnd = 1900uL,
                ),
            ),
            captions = emptyList(),
            storyboard = null,
        )
        val details = com.valortube.android.data.mapCoreDetails("C_Wt5jFtOQs", core)
        assertEquals(2, details.videoStreams.size)
        assertEquals(1, details.audioStreams.size)
        assertTrue(details.videoStreams.all { it.hasIndex })
        assertTrue(details.audioStreams.all { it.hasIndex })
        val fromCore = com.valortube.android.player.MediaSources.buildFromCore(details, core, audioOnly = false)
        assertTrue(fromCore is androidx.media3.exoplayer.dash.DashMediaSource)
        val fromDetails = com.valortube.android.player.MediaSources.build(details, audioOnly = false)
        assertTrue(fromDetails is androidx.media3.exoplayer.dash.DashMediaSource)
    }

    @Test fun sponsorSkipsResetOnlyOnLoopTransition() {
        assertTrue(
            com.valortube.android.player.shouldResetSponsorSkips(
                androidx.media3.common.Player.DISCONTINUITY_REASON_AUTO_TRANSITION,
                androidx.media3.common.Player.REPEAT_MODE_ONE,
            ),
        )
        assertFalse(
            com.valortube.android.player.shouldResetSponsorSkips(
                androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK,
                androidx.media3.common.Player.REPEAT_MODE_ONE,
            ),
        )
        assertFalse(
            com.valortube.android.player.shouldResetSponsorSkips(
                androidx.media3.common.Player.DISCONTINUITY_REASON_AUTO_TRANSITION,
                androidx.media3.common.Player.REPEAT_MODE_OFF,
            ),
        )
    }

    @Test fun liveEdgeThresholdTracksOffsetAndNonLiveVideos() {
        assertFalse(com.valortube.android.player.isBehindLiveEdge(isLive = false, liveOffsetMs = 60_000L, positionMs = 0L, durationMs = 120_000L))
        assertFalse(com.valortube.android.player.isBehindLiveEdge(isLive = true, liveOffsetMs = 12_000L, positionMs = 50_000L, durationMs = 62_000L))
        assertTrue(com.valortube.android.player.isBehindLiveEdge(isLive = true, liveOffsetMs = 45_000L, positionMs = 50_000L, durationMs = 95_000L))
        // Fallback when liveOffsetMs is TIME_UNSET uses duration - position.
        assertFalse(com.valortube.android.player.isBehindLiveEdge(isLive = true, liveOffsetMs = androidx.media3.common.C.TIME_UNSET, positionMs = 90_000L, durationMs = 100_000L))
        assertTrue(com.valortube.android.player.isBehindLiveEdge(isLive = true, liveOffsetMs = androidx.media3.common.C.TIME_UNSET, positionMs = 60_000L, durationMs = 100_000L))
    }

    @Test fun abRepeatLoopsOnlyWhenValidRangePassed() {
        assertEquals(null, com.valortube.android.player.nextAbRepeatSeekMs(5_000L, null, null))
        assertEquals(null, com.valortube.android.player.nextAbRepeatSeekMs(5_000L, 1_000L, null))
        assertEquals(null, com.valortube.android.player.nextAbRepeatSeekMs(5_000L, 5_000L, 5_000L))
        assertEquals(null, com.valortube.android.player.nextAbRepeatSeekMs(5_000L, 10_000L, 4_000L))
        assertEquals(null, com.valortube.android.player.nextAbRepeatSeekMs(9_999L, 3_000L, 10_000L))
        assertEquals(3_000L, com.valortube.android.player.nextAbRepeatSeekMs(10_000L, 3_000L, 10_000L))
        assertEquals(3_000L, com.valortube.android.player.nextAbRepeatSeekMs(12_500L, 3_000L, 10_000L))
    }

    @Test fun localizationResourcesResolveForEnglishRussianAndVietnamese() {
        val base = ApplicationProvider.getApplicationContext<Application>()
        fun stringsFor(tag: String): Pair<String, String> {
            val cfg = Configuration(base.resources.configuration).apply {
                setLocale(java.util.Locale.forLanguageTag(tag))
            }
            val ctx = base.createConfigurationContext(cfg)
            return ctx.getString(R.string.nav_home) to ctx.getString(R.string.settings_title)
        }
        assertEquals("Home" to "Settings", stringsFor("en"))
        assertEquals("Главная" to "Настройки", stringsFor("ru"))
        assertEquals("Trang chủ" to "Cài đặt", stringsFor("vi"))
    }

    @Test fun captionTranslateUrlAndDashManifestHelpers() {
        assertEquals("https://example.com/timedtext?v=1&tlang=es", com.valortube.android.player.withTlang("https://example.com/timedtext?v=1", "es"))
        assertEquals("https://example.com/timedtext?tlang=ja", com.valortube.android.player.withTlang("https://example.com/timedtext", "ja"))
        assertEquals("https://example.com/timedtext?v=1&tlang=fr", com.valortube.android.player.withTlang("https://example.com/timedtext?v=1&tlang=es", "fr"))
        assertEquals("https://example.com/timedtext?v=1", com.valortube.android.player.withTlang("https://example.com/timedtext?v=1", "  "))
        assertEquals("https://example.com/timedtext?v=1&fmt=vtt", com.valortube.android.player.ensureVttFormat("https://example.com/timedtext?v=1&fmt=srv3"))

        val ordered = com.valortube.android.player.orderedTranslateLangs("vi")
        assertEquals("vi", ordered.first().code)
        val orderedZh = com.valortube.android.player.orderedTranslateLangs("zh")
        assertEquals("zh-Hans", orderedZh.first().code)

        val tracks = listOf(
            com.valortube.android.data.model.CaptionTrack("https://example.com/auto?lang=en", "en", "English (auto)", autoGenerated = true, mimeType = "text/vtt"),
            com.valortube.android.data.model.CaptionTrack("https://example.com/manual?lang=en", "en", "English", autoGenerated = false, mimeType = "text/vtt"),
        )
        val picked = com.valortube.android.player.translatedCaption(tracks, "es")!!
        assertEquals("https://example.com/manual?lang=en&tlang=es", picked.url)
        assertTrue(picked.label.contains("English") && picked.label.contains("Spanish"))

        val mpd = com.valortube.android.player.DashManifest.build(
            durationSec = 60,
            video = emptyList(),
            audio = emptyList(),
            captions = tracks,
            translateLang = "es",
        )
        assertTrue(mpd.contains("""id="auto_translate""""))
        assertTrue(mpd.contains("tlang=es"))
        assertTrue(mpd.contains("fmt=vtt"))
    }

    @Test fun watchLaterPlaylistUrlDetection() {
        assertTrue(com.valortube.android.ui.screens.library.isWatchLaterPlaylistUrl("https://www.youtube.com/playlist?list=WL"))
        assertTrue(com.valortube.android.ui.screens.library.isWatchLaterPlaylistUrl("https://m.youtube.com/watch?v=abc&list=WL&index=2"))
        assertTrue(com.valortube.android.ui.screens.library.isWatchLaterPlaylistUrl("VLWL"))
        assertFalse(com.valortube.android.ui.screens.library.isWatchLaterPlaylistUrl("https://www.youtube.com/playlist?list=PL123456"))
        assertFalse(com.valortube.android.ui.screens.library.isWatchLaterPlaylistUrl("https://www.youtube.com/playlist?list=WL_extra"))
    }

    @Test fun historyGroupedByDaySeparatesShortsAndVideos() {
        val entries = listOf(
            com.valortube.android.data.db.HistoryEntry("s1", "", "Ch", "Short 1", "", 25, 1000L, 0, 1, isShort = true),
            com.valortube.android.data.db.HistoryEntry("v1", "", "Ch", "Video 1", "", 120, 900L, 0, 1, isShort = false),
            com.valortube.android.data.db.HistoryEntry("s2", "", "Ch", "Short 2", "", 30, 800L, 0, 1, isShort = true),
            com.valortube.android.data.db.HistoryEntry("v2", "", "Ch", "Older Video", "", 200, 100L, 0, 1, isShort = false),
        )
        val groups = com.valortube.android.ui.screens.library.groupHistoryByDay(entries) { if (it >= 500L) "Today" else "Yesterday" }
        assertEquals(listOf("Today", "Yesterday"), groups.map { it.label })
        assertEquals(listOf("s1", "s2"), groups[0].shorts.map { it.videoId })
        assertEquals(listOf("v1"), groups[0].videos.map { it.videoId })
        assertTrue(groups[1].shorts.isEmpty())
        assertEquals(listOf("v2"), groups[1].videos.map { it.videoId })
    }
}
