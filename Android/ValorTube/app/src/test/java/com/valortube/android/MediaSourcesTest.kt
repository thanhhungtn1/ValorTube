package com.valortube.android

import androidx.media3.exoplayer.hls.HlsMediaSource
import com.valortube.android.data.model.MediaStream
import com.valortube.android.data.model.VideoDetails
import com.valortube.android.player.MediaSources
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Stream source choice: see [MediaSources.build]. */
@RunWith(RobolectricTestRunner::class)
class MediaSourcesTest {
    private fun details(
        hlsUrl: String?,
        videoStreams: List<MediaStream> = emptyList(),
        audioStreams: List<MediaStream> = emptyList(),
        muxedStreams: List<MediaStream> = emptyList(),
    ) = VideoDetails(
        id = "CzZ6Xan7RLY",
        title = "Short",
        description = "",
        descriptionIsHtml = false,
        channelName = "Channel",
        channelUrl = "",
        channelAvatar = null,
        channelSubscribers = -1,
        channelVerified = false,
        viewCount = -1,
        likeCount = -1,
        uploadedText = null,
        uploadedAt = null,
        durationSec = 148,
        thumbnail = "",
        isLive = false,
        isShort = true,
        hlsUrl = hlsUrl,
        dashUrl = null,
        videoStreams = videoStreams,
        audioStreams = audioStreams,
        muxedStreams = muxedStreams,
        chapters = emptyList(),
        captions = emptyList(),
        storyboards = emptyList(),
        related = emptyList(),
        tags = emptyList(),
        category = null,
        license = null,
        ageLimit = 0,
    )

    @Test
    fun appleClientStreamsPreferHlsOverUnplayableAdaptiveUrls() {
        // NewPipeExtractor's visionOS response carries both its HLS manifest and
        // adaptive DASH streams. The adaptive URLs get 403 after a short prefix
        // without a PO token, so playback must pick HLS.
        val video = MediaStream(
            url = "https://rr1---sn.googlevideo.com/videoplayback?itag=243",
            itag = 243,
            mimeType = "video/webm",
            codec = "vp9",
            bitrate = 209_667,
            width = 360,
            height = 640,
            initStart = 0,
            initEnd = 219,
            indexStart = 220,
            indexEnd = 702,
        )
        val audio = MediaStream(
            url = "https://rr1---sn.googlevideo.com/videoplayback?itag=251",
            itag = 251,
            mimeType = "audio/webm",
            codec = "opus",
            bitrate = 131_686,
            initStart = 0,
            initEnd = 258,
            indexStart = 259,
            indexEnd = 510,
        )
        val d = details(
            hlsUrl = "https://manifest.googlevideo.com/api/manifest/hls_variant/index.m3u8",
            videoStreams = listOf(video),
            audioStreams = listOf(audio),
        )

        val source = MediaSources.build(d, audioOnly = false)

        assertTrue("expected HLS source, got ${source::class.java.simpleName}", source is HlsMediaSource)
    }
}
