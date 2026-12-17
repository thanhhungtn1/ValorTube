package com.valortube.android.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.valortube.android.data.model.CaptionTrack
import com.valortube.android.data.model.MediaStream
import com.valortube.android.data.model.VideoDetails
import com.valortube.android.data.net.Http
import uniffi.rusttube_android_ffi.FfiStreamInfo
import java.io.ByteArrayInputStream

/** Turns a [VideoDetails] into the best ExoPlayer [MediaSource] for it. */
object MediaSources {
    val dataSourceFactory: DataSource.Factory by lazy {
        RetryingDataSourceFactory(
            OkHttpDataSource.Factory(Http.mediaClient).setUserAgent(Http.BROWSER_UA),
        )
    }

    fun metadata(d: VideoDetails): MediaMetadata = MediaMetadata.Builder()
        .setTitle(d.title)
        .setArtist(d.channelName)
        .setDisplayTitle(d.title)
        .setArtworkUri(Uri.parse(d.thumbnail))
        .setMediaType(if (d.isLive) MediaMetadata.MEDIA_TYPE_VIDEO else MediaMetadata.MEDIA_TYPE_VIDEO)
        .build()

    fun build(d: VideoDetails, audioOnly: Boolean): MediaSource {
        val base = MediaItem.Builder().setMediaId(d.id).setMediaMetadata(metadata(d))

        if (d.isLive) {
            val hls = d.hlsUrl ?: d.dashUrl ?: throw IllegalStateException("This live stream has no playable source")
            val item = base.setUri(hls)
                .setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(8_000).build())
                .build()
            return if (d.hlsUrl != null) HlsMediaSource.Factory(dataSourceFactory).createMediaSource(item)
            else DashMediaSource.Factory(dataSourceFactory).createMediaSource(item)
        }

        val video = if (audioOnly) emptyList() else d.videoStreams.filter { it.hasIndex }
        val audio = d.audioStreams.filter { it.hasIndex }
        if (audio.isNotEmpty() && (audioOnly || video.isNotEmpty())) {
            val mpd = DashManifest.build(d.durationSec, video, audio, d.captions)
            val uri = Uri.parse("https://www.youtube.com/watch?v=${d.id}")
            val manifest = DashManifestParser().parse(uri, ByteArrayInputStream(mpd.toByteArray()))
            val item = base.setUri(uri).setMimeType(MimeTypes.APPLICATION_MPD).build()
            return DashMediaSource.Factory(dataSourceFactory).createMediaSource(manifest, item)
        }

        // Older or unusual videos: a muxed progressive stream, then YouTube's own manifests.
        d.muxedStreams.maxByOrNull { it.height }?.let { s ->
            return ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(base.setUri(s.url).build())
        }
        d.hlsUrl?.let { return HlsMediaSource.Factory(dataSourceFactory).createMediaSource(base.setUri(it).build()) }
        d.dashUrl?.let { return DashMediaSource.Factory(dataSourceFactory).createMediaSource(base.setUri(it).build()) }
        throw IllegalStateException("No playable streams were found for this video")
    }

    /**
     * Builds a source from the Rust core's resolution (`FfiStreamInfo`), or
     * null when it has nothing playable (caller falls back to [build]).
     * HLS first (the visionOS manifest needs no PO token), then a muxed
     * file, then a DASH manifest from the core's init/index ranges.
     */
    fun buildFromCore(d: VideoDetails, core: FfiStreamInfo, audioOnly: Boolean): MediaSource? {
        val base = MediaItem.Builder().setMediaId(d.id).setMediaMetadata(metadata(d))

        if (core.hlsUrl != null && (core.hlsOnly || d.isLive)) {
            val item = if (d.isLive) {
                base.setUri(core.hlsUrl)
                    .setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(8_000).build())
                    .build()
            } else {
                base.setUri(core.hlsUrl).build()
            }
            return HlsMediaSource.Factory(dataSourceFactory).createMediaSource(item)
        }

        val video = core.formats.filter { !it.isAudio && !it.isMuxed }
        val audio = core.formats.filter { it.isAudio }
        val muxed = core.formats.filter { it.isMuxed }

        fun toStream(f: uniffi.rusttube_android_ffi.FfiStreamFormat) = MediaStream(
            url = f.url,
            itag = f.itag.toInt(),
            mimeType = f.mimeType,
            codec = f.codecs,
            bitrate = f.bitrate.toInt(),
            width = f.width.toInt(),
            height = f.height.toInt(),
            fps = f.fps.toInt(),
            qualityLabel = f.qualityLabel,
            contentLength = f.contentLength?.toLong() ?: -1,
            initStart = f.initStart?.toInt() ?: -1,
            initEnd = f.initEnd?.toInt() ?: -1,
            indexStart = f.indexStart?.toInt() ?: -1,
            indexEnd = f.indexEnd?.toInt() ?: -1,
            audioSampleRate = if (f.isAudio) 48000 else 0,
            audioTrackId = f.audioLanguage,
            isOriginalAudio = f.audioDefault,
            language = f.audioLanguage,
        )

        if (audioOnly) {
            audio.maxByOrNull { it.bitrate }?.let { f ->
                return ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(base.setUri(toStream(f).url).build())
            }
            return null
        }
        val v = video.map(::toStream).filter { it.hasIndex }
        val a = audio.map(::toStream).filter { it.hasIndex }
        if (v.isNotEmpty() && a.isNotEmpty()) {
            val captions = core.captions.map {
                CaptionTrack(url = it.url, language = it.lang, label = it.name, autoGenerated = it.auto, mimeType = "text/vtt")
            }
            val mpd = DashManifest.build(d.durationSec, v, a, captions)
            val uri = Uri.parse("https://www.youtube.com/watch?v=${d.id}")
            val manifest = DashManifestParser().parse(uri, ByteArrayInputStream(mpd.toByteArray()))
            val item = base.setUri(uri).setMimeType(MimeTypes.APPLICATION_MPD).build()
            return DashMediaSource.Factory(dataSourceFactory).createMediaSource(manifest, item)
        }
        muxed.maxByOrNull { it.height }?.let { f ->
            return ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(base.setUri(toStream(f).url).build())
        }
        return null
    }

    const val UNSET = C.TIME_UNSET
}
