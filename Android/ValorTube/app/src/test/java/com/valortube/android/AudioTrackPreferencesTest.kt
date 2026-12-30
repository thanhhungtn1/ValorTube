package com.valortube.android

import androidx.media3.common.C
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.valortube.android.data.model.MediaStream
import com.valortube.android.data.model.VideoDetails
import com.valortube.android.data.prefs.AppSettings
import com.valortube.android.player.applyAudioLanguagePreference
import com.valortube.android.player.preferredAudioLanguage
import com.valortube.android.player.resolveOriginalAudioLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Shorts and the main player must pick the same audio language from a details page. */
@RunWith(RobolectricTestRunner::class)
class AudioTrackPreferencesTest {
    private val dub = MediaStream(
        url = "https://example.com/dub",
        itag = 140,
        mimeType = "audio/mp4",
        codec = "mp4a.40.2",
        bitrate = 128_000,
        audioTrackId = "en.1",
        isOriginalAudio = false,
        language = "vi-VN",
    )
    private val original = dub.copy(
        url = "https://example.com/original",
        audioTrackId = "en.4",
        isOriginalAudio = true,
        language = "en-US",
    )

    private fun details(audioStreams: List<MediaStream>) = VideoDetails(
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
        durationSec = 30,
        thumbnail = "",
        isLive = false,
        isShort = true,
        hlsUrl = "https://manifest.googlevideo.com/api/manifest/hls_variant/index.m3u8",
        dashUrl = null,
        videoStreams = emptyList(),
        audioStreams = audioStreams,
        muxedStreams = emptyList(),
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
    fun originalAudioComesFromTheOriginalTrackInDetails() {
        // Details list the dub first, as auto-dubbed videos often do.
        val d = details(listOf(dub, original))
        assertEquals("en-US", resolveOriginalAudioLanguage(d, null))
    }

    @Test
    fun forcedOriginalAudioPrefersOriginalLanguageOverContentLanguage() {
        val s = AppSettings(forceOriginalAudio = true, contentLanguage = "vi")
        assertEquals("en-US", preferredAudioLanguage(s, "en-US"))
    }

    @Test
    fun withoutForceOriginalAudioUsesContentLanguage() {
        val s = AppSettings(forceOriginalAudio = false, contentLanguage = "vi")
        assertEquals("vi", preferredAudioLanguage(s, "en-US"))
    }

    @Test
    fun forcedOriginalAudioSelectsOriginalLanguageAndMainRole() {
        val params = DefaultTrackSelector.Parameters.Builder()
            .applyAudioLanguagePreference(AppSettings(forceOriginalAudio = true, contentLanguage = "vi"), "en")
            .build()
        assertEquals(C.ROLE_FLAG_MAIN, params.preferredAudioRoleFlags)
        assertTrue(params.preferredAudioLanguages.contains("en"))
        assertEquals(1, params.preferredAudioLanguages.size)
    }

    @Test
    fun switchingToAShortWithoutAKnownOriginalClearsTheOldLanguage() {
        // Shorts reuse one track selector; a stale preference must not leak into the next Short.
        val first = DefaultTrackSelector.Parameters.Builder()
            .applyAudioLanguagePreference(AppSettings(forceOriginalAudio = true), "ja")
            .build()
        val next = first.buildUpon()
            .applyAudioLanguagePreference(AppSettings(forceOriginalAudio = true), null)
            .build()
        assertTrue(next.preferredAudioLanguages.isEmpty())
        assertEquals(C.ROLE_FLAG_MAIN, next.preferredAudioRoleFlags)
    }
}
