package com.valortube.android.player

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import com.valortube.android.data.LibraryRepository
import com.valortube.android.data.core.RustCore
import com.valortube.android.data.YouTubeRepository
import com.valortube.android.data.account.WatchReporter
import com.valortube.android.data.model.VideoDetails
import com.valortube.android.data.model.VideoItem
import com.valortube.android.data.prefs.K
import com.valortube.android.data.prefs.SegmentAction
import com.valortube.android.data.prefs.SettingsRepository
import com.valortube.android.data.services.Segment
import com.valortube.android.data.services.SponsorBlock
import com.valortube.android.ui.youTubeReason
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlin.math.min
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.media3.common.MimeTypes

@Immutable
data class QualityOption(val height: Int, val fps: Int, val label: String)

@Immutable
data class TrackOption(val id: String, val label: String, val language: String?, val isTranslated: Boolean = false)

@Immutable
data class PlayerState(
    val current: VideoItem? = null,
    val details: VideoDetails? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val isPlaying: Boolean = false,
    val buffering: Boolean = false,
    val ended: Boolean = false,
    val speed: Float = 1f,
    val loop: Boolean = false,
    val repeatA: Long? = null,
    val repeatB: Long? = null,
    val audioOnly: Boolean = false,
    val queue: List<VideoItem> = emptyList(),
    val queueIndex: Int = 0,
    val queueTitle: String? = null,
    val qualities: List<QualityOption> = emptyList(),
    val selectedQuality: Int = 0,
    val playingQuality: Int = 0,
    val audioTracks: List<TrackOption> = emptyList(),
    val selectedAudio: String? = null,
    val captions: List<TrackOption> = emptyList(),
    val selectedCaption: String? = null,
    val captionTranslate: String = "",
    val segments: List<Segment> = emptyList(),
    val skipPrompt: Segment? = null,
    val aspectRatio: Float = 16f / 9f,
    val sleepAt: Long = 0,
    val sleepAtEnd: Boolean = false,
    /** Playing a downloaded file instead of a YouTube stream. */
    val offline: Boolean = false,
    /** Seconds until autoplay moves on to Up next (0: no countdown). */
    val autoplayIn: Int = 0,
) {
    val hasNext: Boolean get() = queueIndex < queue.lastIndex || (details?.related?.any { it is VideoItem } == true)
    val hasPrevious: Boolean get() = queueIndex > 0
    /** Adds [video] to the queue, moving it if it was already there; the current video keeps its place. */
    fun withQueued(video: VideoItem, next: Boolean): PlayerState {
        val playing = current ?: return this
        fun moves(v: VideoItem) = v.id == video.id && v.id != playing.id
        val index = queueIndex - queue.take(queueIndex).count(::moves)
        val q = queue.filterNot(::moves).toMutableList()
        q.add(if (next) (index + 1).coerceAtMost(q.size) else q.size, video)
        return copy(queue = q, queueIndex = index)
    }

    val upNext: VideoItem? get() = queue.getOrNull(queueIndex + 1) ?: details?.related?.filterIsInstance<VideoItem>()?.firstOrNull { !it.isLive }
}

@Immutable
data class Progress(
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val bufferedMs: Long = 0,
    val behindLive: Boolean = false,
)

private const val LIVE_EDGE_THRESHOLD_MS = 20_000L

internal fun shouldResetSponsorSkips(reason: Int, repeatMode: Int): Boolean =
    reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION && repeatMode == Player.REPEAT_MODE_ONE

internal fun nextAbRepeatSeekMs(positionMs: Long, repeatA: Long?, repeatB: Long?): Long? =
    if (repeatA != null && repeatB != null && repeatB > repeatA && positionMs >= repeatB) repeatA else null

internal fun isBehindLiveEdge(isLive: Boolean, liveOffsetMs: Long, positionMs: Long, durationMs: Long): Boolean {
    if (!isLive) return false
    val offset = when {
        liveOffsetMs != C.TIME_UNSET && liveOffsetMs >= 0L -> liveOffsetMs
        durationMs > 0L -> (durationMs - positionMs).coerceAtLeast(0L)
        else -> 0L
    }
    return offset > LIVE_EDGE_THRESHOLD_MS
}

sealed interface PlayerEvent {
    data class Skipped(val segment: Segment, val fromMs: Long) : PlayerEvent
    data class Message(val text: String) : PlayerEvent
}

/**
 * Owns the app's single ExoPlayer: loading videos, the play queue, quality / audio /
 * caption choices, SponsorBlock skipping, resume positions and history.
 * The watch page, mini player, notification and picture-in-picture all show this player.
 */
private const val AUTOPLAY_SECONDS = 5

class PlayerManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val yt: YouTubeRepository,
    private val library: LibraryRepository,
    private val settings: SettingsRepository,
    private val sponsorBlock: SponsorBlock,
    private val hardwareProfile: VideoHardwareProfile = detectVideoHardwareProfile(context),
    private val bandwidthMeter: DefaultBandwidthMeter = createSharedBandwidthMeter(context),
    private val reporter: WatchReporter? = null,
) {
    val trackSelector: DefaultTrackSelector = createAdaptiveTrackSelector(context, hardwareProfile)

    val player: ExoPlayer = ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
        .setTrackSelector(trackSelector)
        .setBandwidthMeter(bandwidthMeter)
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(15_000, 50_000, 1_000, 2_000)
                .build()
        )
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .setSeekBackIncrementMs(10_000)
        .setSeekForwardIncrementMs(10_000)
        .build()

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val _progress = MutableStateFlow(Progress())
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    private val _events = MutableSharedFlow<PlayerEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PlayerEvent> = _events

    /** Set by the activity: while in picture-in-picture the app counts as visible. */
    @Volatile var inPictureInPicture = false

    private var loadJob: Job? = null
    /** Counts loads, so a slow answer for a video that was left can't replace the one playing now. */
    private var loadId = 0
    private var tickJob: Job? = null
    private var skippedThisView = mutableSetOf<String>()
    private var recordedHistory = false
    private var retriedAfterError = false
    private var pendingQualityApply = false
    private var lastSavedAt = 0L
    /** Language code of the video's original audio track, when known. */
    private var originalAudioLanguage: String? = null
    private var lastCore: uniffi.rusttube_android_ffi.FfiStreamInfo? = null
    private var pendingSelectTranslatedCaption = false
    /** Screens currently holding the main player paused (the Shorts player). */
    private var shortsHolders = 0
    private val suppressedByShorts get() = shortsHolders > 0

    init {
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                // A pending load or a media button must not start the main video under Shorts.
                if (suppressedByShorts && player.playWhenReady) player.pause()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
                if (isPlaying) startTicker() else savePosition()
                // A pause by the user (not buffering or the end) goes to the account's history at once.
                if (!isPlaying && player.playbackState == Player.STATE_READY && !player.playWhenReady) {
                    reporter?.progress(seconds(player.currentPosition), playing = false)
                }
            }

            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (shouldResetSponsorSkips(reason, player.repeatMode)) resetSponsorSkips()
                if (reason == Player.DISCONTINUITY_REASON_SEEK) reporter?.seeked(seconds(newPosition.positionMs))
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                _state.update {
                    it.copy(buffering = playbackState == Player.STATE_BUFFERING, ended = playbackState == Player.STATE_ENDED)
                }
                if (playbackState == Player.STATE_READY) {
                    retriedAfterError = false
                    if (!recordedHistory) {
                        recordedHistory = true
                        _state.value.details?.let { d ->
                            scope.launch { library.recordWatch(d.toVideoItem()) }
                            reporter?.begin(d.id, seconds(player.currentPosition), d.durationSec.toDouble())
                        }
                    }
                }
                if (playbackState == Player.STATE_ENDED) onEnded()
                updateProgress()
            }

            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                // Each time round a loop skips its segments again.
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) skippedThisView.clear()
            }

            override fun onTracksChanged(tracks: Tracks) = readTracks(tracks)

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    val ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                    _state.update { it.copy(aspectRatio = ratio, playingQuality = min(videoSize.width, videoSize.height)) }
                }
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                _state.update { it.copy(speed = playbackParameters.speed) }
            }

            override fun onPlayerError(error: PlaybackException) = handleError(error)
        })

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (!_state.value.audioOnly) {
                    trackSelector.parameters = trackSelector.buildUponParameters()
                        .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
                        .build()
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                savePosition()
                val s = settings.current
                if (!inPictureInPicture && !s.backgroundPlay && player.isPlaying) {
                    player.pause()
                } else if (!inPictureInPicture && s.backgroundPlay) {
                    // Drop video decoding while playing in the background so audio stays smooth and saves battery.
                    trackSelector.parameters = trackSelector.buildUponParameters()
                        .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                        .build()
                }
            }
        })
        applyTrackPreferences()
        Log.i(
            "PlayerManager",
            "hardwareProfile=$hardwareProfile initialBitrate=${bandwidthMeter.bitrateEstimate / 1_000_000}Mbps",
        )
    }

    // ------------------------------------------------------------------ loading

    /** Plays [video]. With [queue], plays through it; otherwise the related videos follow. */
    fun play(video: VideoItem, queue: List<VideoItem>? = null, queueTitle: String? = null, startMs: Long? = null) {
        val q = queue?.takeIf { it.isNotEmpty() } ?: listOf(video)
        val index = q.indexOfFirst { it.id == video.id }.coerceAtLeast(0)
        _state.update { it.copy(queue = q, queueIndex = index, queueTitle = if (queue != null) queueTitle else null) }
        load(video, startMs)
    }

    fun playQueueIndex(index: Int) {
        val q = _state.value.queue
        if (index !in q.indices) return
        _state.update { it.copy(queueIndex = index) }
        load(q[index], null)
        // OPTIMIZATION: Pre-fetch the next video after this one
        if (index + 1 < q.size) {
            scope.launch {
                try {
                    RustCore.resolveStreams(q[index + 1].id)
                } catch (e: Exception) {
                    // Ignore pre-fetch failures
                }
            }
        }
    }

    fun addToQueue(video: VideoItem, next: Boolean) {
        if (_state.value.current == null) play(video) else _state.update { it.withQueued(video, next) }
    }

    fun removeFromQueue(index: Int) {
        _state.update { s ->
            if (index == s.queueIndex || index !in s.queue.indices) return@update s
            val q = s.queue.toMutableList().apply { removeAt(index) }
            s.copy(queue = q, queueIndex = if (index < s.queueIndex) s.queueIndex - 1 else s.queueIndex)
        }
    }

    fun moveInQueue(from: Int, to: Int) {
        _state.update { s ->
            if (from !in s.queue.indices || to !in s.queue.indices) return@update s
            val q = s.queue.toMutableList()
            val item = q.removeAt(from)
            q.add(to, item)
            val cur = s.current?.id
            s.copy(queue = q, queueIndex = q.indexOfFirst { it.id == cur }.coerceAtLeast(0))
        }
    }

    /** Plays a downloaded file. Details (comments, related) still load from YouTube when online. */
    fun playOffline(video: VideoItem, uri: android.net.Uri) {
        cancelAutoplay()
        savePosition()
        finishReport()
        loadJob?.cancel()
        loadId++
        skippedThisView = mutableSetOf()
        recordedHistory = false
        pendingQualityApply = false
        originalAudioLanguage = null
        lastCore = null
        pendingSelectTranslatedCaption = false
        retriedAfterError = true
        val stub = VideoDetails(
            id = video.id, title = video.title, description = "", descriptionIsHtml = false,
            channelName = video.channelName, channelUrl = video.channelUrl, channelAvatar = video.channelAvatar,
            channelSubscribers = -1, channelVerified = false, viewCount = -1, likeCount = -1,
            uploadedText = null, uploadedAt = null, durationSec = video.durationSec, thumbnail = video.thumbnail,
            isLive = false, isShort = false, hlsUrl = null, dashUrl = null, videoStreams = emptyList(),
            audioStreams = emptyList(), muxedStreams = emptyList(), chapters = emptyList(), captions = emptyList(),
            storyboards = emptyList(), related = emptyList(), tags = emptyList(), category = null, license = null, ageLimit = 0,
        )
        _state.update {
            PlayerState(
                current = video, details = stub, queue = listOf(video), offline = true, speed = it.speed,
                aspectRatio = 16f / 9f, sleepAt = it.sleepAt, sleepAtEnd = it.sleepAtEnd,
            )
        }
        _progress.value = Progress(durationMs = video.durationSec * 1000)
        val meta = androidx.media3.common.MediaMetadata.Builder()
            .setTitle(video.title)
            .setArtist(video.channelName)
            .setDisplayTitle(video.title)
            .apply { if (video.thumbnail.isNotBlank()) setArtworkUri(android.net.Uri.parse(video.thumbnail)) }
            .build()
        player.stop()
        trackSelector.setParameters(
            trackSelector.buildUponParameters()
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                .apply { clearAllVideoQualityConstraints(this) }
        )
        player.setMediaItem(androidx.media3.common.MediaItem.Builder().setUri(uri).setMediaId(video.id).setMediaMetadata(meta).build())
        applyRepeat()
        player.prepare()
        player.playWhenReady = !suppressedByShorts
        loadJob = scope.launch {
            val start = library.resumePosition(video.id).takeIf { it > 5_000 }
            if (start != null) player.seekTo(start)
            // Fill in description, chapters and comments when the network allows it.
            runCatching { yt.video(video.id) }.onSuccess { d ->
                if (_state.value.current?.id == video.id) _state.update {
                    it.copy(details = d.copy(videoStreams = emptyList(), audioStreams = emptyList(), muxedStreams = emptyList(), storyboards = emptyList()), current = mergeItem(video, d))
                }
            }
        }
    }

    private fun load(video: VideoItem, startMs: Long?) {
        cancelAutoplay()
        savePosition()
        // A retry of the same video goes on with the same report.
        if (video.id != _state.value.current?.id) finishReport()
        loadJob?.cancel()
        loadId++
        skippedThisView = mutableSetOf()
        recordedHistory = false
        pendingQualityApply = true
        originalAudioLanguage = null
        lastCore = null
        val s = settings.current
        pendingSelectTranslatedCaption = s.captionTranslate.isNotBlank()
        _state.update {
            it.copy(
                current = video, details = null, loading = true, error = null, ended = false, offline = false,
                segments = emptyList(), skipPrompt = null, qualities = emptyList(), captions = emptyList(),
                audioTracks = emptyList(), aspectRatio = 16f / 9f, playingQuality = 0,
                audioOnly = s.audioOnly, loop = it.loop || (s.loop && it.current == null),
                repeatA = null, repeatB = null,
                captionTranslate = s.captionTranslate,
                selectedQuality = defaultQuality(),
            )
        }
        player.stop()
        player.clearMediaItems()
        _progress.value = Progress(durationMs = video.durationSec * 1000)
        loadJob = scope.launch {
            try {
                // OPTIMIZATION: Run video details fetch and stream resolution in parallel
                val detailsDeferred = async { yt.video(video.id) }
                val coreDeferred = async { RustCore.resolveStreams(video.id) }

                val details = detailsDeferred.await()
                val sbJob = if (s.sbEnabled && !details.isLive) scope.launch { loadSegments(details.id) } else null
                _state.update { it.copy(details = details, current = mergeItem(video, details)) }
                val start = if (details.isLive) 0L else startMs?.takeIf { it > 0 }
                    ?: if (s.resumePlayback) library.resumePosition(details.id).takeIf {
                        it > 5_000 && (details.durationSec == 0L || it < details.durationSec * 1000 - 15_000)
                    } ?: 0L else 0L
                // Rust core first (stream resolution incl. the visionOS
                // HLS path); the NewPipeExtractor formats in
                // `details` stay as the fallback inside prepare().
                val core = coreDeferred.await()
                prepare(details, start, core)
                applySpeed(details.channelUrl)
                sbJob?.join()

                // OPTIMIZATION: Pre-fetch next video in queue for faster autoplay/next
                prefetchNextVideo()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(loading = false, error = friendlyError(e)) }
            }
        }
    }

    /** Pre-fetches the next video in the queue (if any) for faster transitions. */
    private fun prefetchNextVideo() {
        val s = _state.value
        val nextVideo = if (s.queueIndex < s.queue.lastIndex) {
            s.queue[s.queueIndex + 1]
        } else if (settings.current.autoplayNext && s.upNext != null) {
            s.upNext!!
        } else {
            return
        }
        scope.launch {
            // Only pre-fetch streams, not full details (lighter)
            try {
                RustCore.resolveStreams(nextVideo.id)
            } catch (e: Exception) {
                // Ignore pre-fetch failures
            }
        }
    }

    private fun mergeItem(v: VideoItem, d: VideoDetails) = d.toVideoItem().copy(
        thumbnail = v.thumbnail.ifBlank { d.thumbnail },
        channelAvatar = d.channelAvatar ?: v.channelAvatar,
    )

    private fun prepare(details: VideoDetails, startMs: Long, core: uniffi.rusttube_android_ffi.FfiStreamInfo? = null) {
        lastCore = core
        originalAudioLanguage = resolveOriginalAudioLanguage(details, core)
        applyTrackPreferences()
        prepareQualityParameters(_state.value.selectedQuality)
        val tlang = _state.value.captionTranslate.ifBlank { settings.current.captionTranslate }
        val source = core?.let { runCatching { MediaSources.buildFromCore(details, it, _state.value.audioOnly, tlang) }.getOrNull() }
            ?: MediaSources.build(details, _state.value.audioOnly, tlang)
        if (details.isLive || startMs <= 0L) player.setMediaSource(source) else player.setMediaSource(source, startMs)
        applyRepeat()
        player.prepare()
        player.playWhenReady = !suppressedByShorts
        _state.update { it.copy(loading = false) }
    }

    private suspend fun loadSegments(id: String) {
        val s = settings.current
        val segs = RustCore.sponsorSegments(s.sbServer, id)
            ?: runCatching { sponsorBlock.segments(s.sbServer, id) }.getOrDefault(emptyList())
        val minMs = (s.sbMinDuration * 1000).toLong()
        val visible = segs.filter { seg ->
            s.sbAction(seg.category) != SegmentAction.Off && (seg.isHighlight || seg.durationMs >= minMs)
        }
        if (_state.value.details?.id == id) _state.update { it.copy(segments = visible) }
    }

    private suspend fun applySpeed(channelUrl: String) {
        val s = settings.current
        val speed = (if (s.rememberSpeedPerChannel) settings.channelSpeed(channelUrl) else null) ?: s.defaultSpeed
        player.setPlaybackSpeed(speed)
    }

    fun retry() {
        val cur = _state.value.current ?: return
        val pos = player.currentPosition.takeIf { it > 0 }
        val id = loadId
        _state.update { it.copy(loading = true, error = null) }
        scope.launch {
            RustCore.invalidateStream(cur.id)
            // OPTIMIZATION: Parallel refresh of details and streams
            val detailsDeferred = async { yt.video(cur.id, forceRefresh = true) }
            val coreDeferred = async { RustCore.resolveStreams(cur.id, forceRefresh = true) }
            try {
                detailsDeferred.await()
                coreDeferred.await()
            } catch (e: Exception) {
                // Ignore, load() will handle errors
            }
            if (loadId == id) load(cur, pos)
        }
    }

    private fun handleError(error: PlaybackException) {
        val d = _state.value.details
        // Stream URLs expire, and YouTube sometimes rejects one: refetch once and continue.
        if (d != null && !retriedAfterError && !_state.value.offline) {
            retriedAfterError = true
            val pos = player.currentPosition
            val id = loadId
            scope.launch {
                try {
                    RustCore.invalidateStream(d.id)
                    // OPTIMIZATION: Parallel refresh
                    val freshDeferred = async { yt.video(d.id, forceRefresh = true) }
                    val coreDeferred = async { RustCore.resolveStreams(d.id, forceRefresh = true) }
                    val fresh = freshDeferred.await()
                    val core = coreDeferred.await()
                    if (loadId != id) return@launch
                    _state.update { it.copy(details = fresh) }
                    prepare(fresh, pos, core)
                } catch (e: Exception) {
                    if (loadId == id) _state.update { it.copy(error = friendlyError(e)) }
                }
            }
            return
        }
        _state.update { it.copy(error = error.localizedMessage ?: "Playback failed (${error.errorCodeName})", loading = false) }
    }

    private fun friendlyError(e: Throwable): String {
        val name = e::class.java.simpleName
        val msg = e.message.orEmpty()
        return when {
            name.contains("AgeRestricted") -> "This video is age-restricted. Sign in with your Google account or the TV sign-in to play it."
            name.contains("Private") -> "This video is private."
            name.contains("Geographic") -> "This video isn't available in your country."
            name.contains("ReCaptcha") || msg.contains("bot", true) -> "YouTube asked to confirm you're not a bot. Try again in a little while, or switch networks."
            name.contains("ContentNotAvailable") -> youTubeReason(msg).ifBlank { "This video is unavailable." }
            e is java.io.IOException -> "Couldn't reach YouTube. Check your connection."
            else -> msg.ifBlank { "Something went wrong loading this video." }
        }
    }

    // ------------------------------------------------------------- transport

    fun togglePlay() {
        if (suppressedByShorts) return
        if (player.playbackState == Player.STATE_ENDED) {
            cancelAutoplay()
            resetSponsorSkips()
            player.seekTo(0)
            player.play()
            return
        }
        if (player.isPlaying) player.pause() else {
            if (player.playbackState == Player.STATE_IDLE && _state.value.details != null) player.prepare()
            player.play()
        }
    }

    fun seekToLiveEdge() {
        cancelAutoplay()
        if (player.isCurrentMediaItemLive || player.isCurrentMediaItemDynamic) {
            player.seekToDefaultPosition()
        } else {
            val dur = player.duration
            if (dur != C.TIME_UNSET && dur > 0) player.seekTo(dur)
        }
        if (!player.isPlaying) player.play()
        updateProgress()
        _state.update { it.copy(skipPrompt = null) }
    }

    fun seekTo(ms: Long) {
        cancelAutoplay()
        if (ms <= 0) skippedThisView.clear() // from the start again: segments skip again too
        player.seekTo(ms.coerceAtLeast(0))
        updateProgress()
        _state.update { it.copy(skipPrompt = null) }
    }

    fun seekBy(deltaMs: Long) {
        val dur = player.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        seekTo((player.currentPosition + deltaMs).coerceIn(0, dur))
    }

    fun next() {
        val s = _state.value
        if (s.queueIndex < s.queue.lastIndex) { playQueueIndex(s.queueIndex + 1); return }
        val nextVideo = s.upNext ?: return
        _state.update { it.copy(queue = it.queue + nextVideo, queueIndex = it.queue.size) }
        load(nextVideo, null)
        // OPTIMIZATION: Pre-fetch the next video after this one
        val newState = _state.value
        if (newState.upNext != null) {
            scope.launch {
                try {
                    RustCore.resolveStreams(newState.upNext!!.id)
                } catch (e: Exception) {
                    // Ignore pre-fetch failures
                }
            }
        }
    }

    fun previous() {
        if (player.currentPosition > 3_000 || _state.value.queueIndex == 0) {
            resetSponsorSkips()
            seekTo(0)
            return
        }
        playQueueIndex(_state.value.queueIndex - 1)
    }

    private fun onEnded() {
        savePosition(finished = true)
        finishReport()
        if (suppressedByShorts) return
        val s = _state.value
        if (s.sleepAtEnd) {
            _state.update { it.copy(sleepAtEnd = false) }
            applyRepeat()
            return
        }
        if (s.loop) return
        // A queue or playlist goes straight on; Up next counts down first, like YouTube, and can be cancelled.
        if (s.queueIndex < s.queue.lastIndex) { next(); return }
        if (!settings.current.autoplayNext || s.upNext == null) return
        autoplayJob?.cancel()
        autoplayJob = scope.launch {
            for (left in AUTOPLAY_SECONDS downTo 1) {
                _state.update { it.copy(autoplayIn = left) }
                kotlinx.coroutines.delay(1000)
            }
            _state.update { it.copy(autoplayIn = 0) }
            next()
        }
    }

    private var autoplayJob: kotlinx.coroutines.Job? = null

    /** Stops the Up next countdown (Cancel, a seek, or another video). */
    fun cancelAutoplay() {
        autoplayJob?.cancel()
        autoplayJob = null
        if (_state.value.autoplayIn != 0) _state.update { it.copy(autoplayIn = 0) }
    }

    /** Plays Up next now instead of waiting for the countdown. */
    fun playUpNext() {
        cancelAutoplay()
        next()
    }

    fun setSpeed(speed: Float) {
        player.setPlaybackSpeed(speed)
        val ch = _state.value.details?.channelUrl
        if (settings.current.rememberSpeedPerChannel && !ch.isNullOrBlank()) scope.launch { settings.setChannelSpeed(ch, speed) }
    }

    fun setLoop(loop: Boolean) {
        _state.update { it.copy(loop = loop) }
        applyRepeat()
    }

    /** A looping video never ends, so "sleep at the end of the video" holds the loop back. */
    private fun applyRepeat() {
        val s = _state.value
        player.repeatMode = if (s.loop && !s.sleepAtEnd) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    fun setRepeatA(ms: Long = player.currentPosition) {
        val st = _state.value
        if (st.current?.isLive == true || st.details?.isLive == true) return
        val a = ms.coerceAtLeast(0L)
        _state.update { cur ->
            val b = cur.repeatB?.takeIf { it > a }
            cur.copy(repeatA = a, repeatB = b)
        }
    }

    fun setRepeatB(ms: Long = player.currentPosition) {
        val st = _state.value
        if (st.current?.isLive == true || st.details?.isLive == true) return
        val b = ms.coerceAtLeast(0L)
        val a = st.repeatA ?: 0L
        if (b == a) return
        val (newA, newB) = if (b < a) b to a else a to b
        _state.update { it.copy(repeatA = newA, repeatB = newB) }
        if (player.currentPosition >= newB) player.seekTo(newA)
    }

    fun clearAbRepeat() {
        _state.update { it.copy(repeatA = null, repeatB = null) }
    }

    fun setAudioOnly(audioOnly: Boolean) {
        val d = _state.value.details ?: run { _state.update { it.copy(audioOnly = audioOnly) }; return }
        if (d.isLive) return
        val pos = player.currentPosition
        val playing = player.playWhenReady
        _state.update { it.copy(audioOnly = audioOnly) }
        pendingQualityApply = true
        prepare(d, pos, lastCore)
        player.playWhenReady = playing
    }

    fun setSleepTimer(minutes: Int) {
        _state.update { it.copy(sleepAt = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0, sleepAtEnd = minutes == -1) }
        applyRepeat()
        if (minutes != 0) startTicker()
    }

    /** Pauses the main player while Shorts is on screen so a pending load or Up next can't start it underneath. */
    fun pauseForShorts() {
        shortsHolders++
        cancelAutoplay()
        player.pause()
    }

    /** Releases the Shorts hold; the main player stays paused until the user plays it. */
    fun resumeAfterShorts() {
        shortsHolders = (shortsHolders - 1).coerceAtLeast(0)
    }

    fun stop() {
        cancelAutoplay()
        savePosition()
        finishReport()
        loadJob?.cancel()
        lastCore = null
        pendingSelectTranslatedCaption = false
        loadId++
        player.stop()
        player.clearMediaItems()
        _state.value = PlayerState()
        _progress.value = Progress()
    }

    // -------------------------------------------------------------- tracks

    private fun defaultQuality(): Int {
        val s = settings.current
        if (s.rememberQuality && s.lastQuality > 0) return s.lastQuality
        return if (isMetered()) s.qualityMobile else s.qualityWifi
    }

    private fun isMetered(): Boolean = isNetworkMetered(context)

    /**
     * The original language of the video, from the core's metadata, else the HLS
     * rendition marked original, else the fallback details' original audio track.
     */
    private fun resolveOriginalAudioLanguage(
        details: VideoDetails,
        core: uniffi.rusttube_android_ffi.FfiStreamInfo?,
    ): String? {
        core?.originalLanguage?.takeIf { it.isNotBlank() }?.let { return it }
        if (core != null && core.hlsOnly) {
            core.formats
                .firstOrNull { it.isAudio && it.audioDefault && it.qualityLabel.isNotBlank() }
                ?.qualityLabel?.takeIf { it.isNotBlank() }
                ?.let { return it }
        }
        return details.audioStreams
            .firstOrNull { it.isOriginalAudio && !it.language.isNullOrBlank() }
            ?.language?.takeIf { it.isNotBlank() }
    }

    /**
     * HLS audio renditions carry a language code but no role flags or default flag,
     * so without an explicit preference ExoPlayer falls back to the device locale
     * and plays a dub. Prefer the original language when forced, or the app
     * language (the dub) when not.
     */
    private fun preferredAudioLanguage(): String? {
        val s = settings.current
        return if (s.forceOriginalAudio) {
            originalAudioLanguage
        } else {
            s.contentLanguage.ifBlank { java.util.Locale.getDefault().language }.takeIf { it.isNotBlank() }
        }
    }

    private fun applyAudioLanguagePreference() {
        val lang = preferredAudioLanguage()
        val params = trackSelector.buildUponParameters()
        if (lang != null) params.setPreferredAudioLanguages(lang) else params.setPreferredAudioLanguages()
        trackSelector.setParameters(params)
    }

    /** Applies codec, audio-language and caption preferences from Settings to the selector. */
    fun applyTrackPreferences() {
        val s = settings.current
        val mimes = preferredVideoMimeTypesFor(s.preferredCodec)
        val captionLang = s.captionLanguage.ifBlank { java.util.Locale.getDefault().language }
        val audioLang = preferredAudioLanguage()
        val params = trackSelector.buildUponParameters()
            .setPreferredVideoMimeTypes(*mimes)
            .setPreferredAudioRoleFlags(if (s.forceOriginalAudio) C.ROLE_FLAG_MAIN else 0)
            .setPreferredTextLanguage(captionLang)
            .setPreferredTextRoleFlags(C.ROLE_FLAG_SUBTITLE)
            .setSelectUndeterminedTextLanguage(false)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !s.captionsByDefault && _state.value.selectedCaption == null && _state.value.captionTranslate.isBlank())
            .setAllowVideoMixedMimeTypeAdaptiveness(s.preferredCodec == "auto" && !hardwareProfile.isLegacyOrLowRam)
            .setExceedRendererCapabilitiesIfNecessary(false)
        if (audioLang != null) params.setPreferredAudioLanguages(audioLang) else params.setPreferredAudioLanguages()
        trackSelector.setParameters(params)
    }

    /**
     * Applies resolution/viewport constraints before [ExoPlayer.prepare] so the
     * very first segment request picks the target quality instead of cold-starting
     * low and re-selecting after [readTracks].
     */
    private fun prepareQualityParameters(targetHeight: Int) {
        val params = trackSelector.buildUponParameters().clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        if (targetHeight == 0) {
            applyAutoQualityConstraints(params, hardwareProfile)
            pendingQualityApply = false
        } else {
            applyExplicitQualityPreConstraints(params, targetHeight)
            pendingQualityApply = true
        }
        trackSelector.setParameters(params)
    }

    private fun readTracks(tracks: Tracks) {
        val qualities = mutableMapOf<Int, QualityOption>()
        val audio = mutableListOf<TrackOption>()
        val text = mutableListOf<TrackOption>()
        var selectedAudio: String? = null
        var selectedText: String? = null
        for (g in tracks.groups) {
            for (i in 0 until g.length) {
                if (!g.isTrackSupported(i)) continue
                val f = g.getTrackFormat(i)
                when (g.type) {
                    C.TRACK_TYPE_VIDEO -> {
                        val q = min(f.width, f.height)
                        if (q > 0) {
                            val fps = f.frameRate.takeIf { it > 0 }?.toInt() ?: 30
                            val prev = qualities[q]
                            if (prev == null || prev.fps < fps) qualities[q] = QualityOption(q, fps, DashManifest.qualityLabel(q, fps))
                        }
                    }
                    C.TRACK_TYPE_AUDIO -> if (i == 0) {
                        val id = g.mediaTrackGroup.id
                        audio += TrackOption(id, audioLabel(f), f.language)
                        if (g.isSelected) selectedAudio = id
                    }
                    C.TRACK_TYPE_TEXT -> {
                        val id = g.mediaTrackGroup.id
                        val isTranslated = f.id == AUTO_TRANSLATE_TRACK_ID
                        text += TrackOption(id, f.label ?: f.language ?: "Captions", f.language, isTranslated)
                        if (g.isTrackSelected(i)) selectedText = id
                    }
                }
            }
        }
        _state.update {
            it.copy(
                qualities = qualities.values.sortedByDescending { q -> q.height },
                audioTracks = audio.distinctBy { a -> a.label },
                selectedAudio = selectedAudio,
                captions = text,
                selectedCaption = selectedText,
            )
        }
        if (pendingSelectTranslatedCaption) {
            val translated = text.firstOrNull { it.isTranslated }
            if (translated != null) {
                pendingSelectTranslatedCaption = false
                selectCaption(translated.id, clearTranslate = false)
            }
        }
        if (pendingQualityApply && qualities.isNotEmpty()) {
            pendingQualityApply = false
            applyQuality(_state.value.selectedQuality, remember = false)
        }
    }

    private fun audioLabel(f: Format): String {
        val name = f.label ?: f.language?.let { java.util.Locale.forLanguageTag(it).displayName } ?: "Default"
        return when {
            f.roleFlags and C.ROLE_FLAG_MAIN != 0 -> "$name (original)"
            f.roleFlags and C.ROLE_FLAG_DESCRIBES_VIDEO != 0 -> "$name (descriptive)"
            else -> name
        }
    }

    /** [height] 0 means automatic: adaptive within the available qualities. */
    fun applyQuality(height: Int, remember: Boolean = true) {
        _state.update { it.copy(selectedQuality = height) }
        val params = trackSelector.buildUponParameters().clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        if (height > 0) {
            clearAllVideoQualityConstraints(params)
            val groups = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
            // Highest quality not above the request, in the group the selector prefers.
            val candidates = groups.sortedByDescending { it.isSelected }.flatMap { g ->
                (0 until g.length).filter { g.isTrackSupported(it) }.map { i -> Triple(g, i, g.getTrackFormat(i)) }
            }
            val pick = candidates.filter { min(it.third.width, it.third.height) <= height }
                .maxByOrNull {
                    min(it.third.width, it.third.height) * 1000 +
                        (if (it.first.isSelected) 100 else 0) +
                        (it.third.frameRate.takeIf { f -> f > 0 }?.toInt()?.coerceIn(0, 99) ?: 0)
                }
                ?: candidates.minByOrNull { min(it.third.width, it.third.height) }
            if (pick != null) params.addOverride(TrackSelectionOverride(pick.first.mediaTrackGroup, pick.second))
        } else {
            // Auto (0) is capped to what this device can decode smoothly;
            // an explicit quality choice always wins over the cap.
            applyAutoQualityConstraints(params, hardwareProfile)
        }
        trackSelector.setParameters(params)
        if (remember && settings.current.rememberQuality) scope.launch { settings.set(K.lastQuality, height) }
    }

    fun selectAudio(id: String) {
        val g = player.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.mediaTrackGroup.id == id } ?: return
        trackSelector.setParameters(
            trackSelector.buildUponParameters().clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .addOverride(TrackSelectionOverride(g.mediaTrackGroup, 0))
        )
    }

    /** [id] null turns captions off. */
    fun selectCaption(id: String?, clearTranslate: Boolean = true) {
        val picked = if (id != null) _state.value.captions.firstOrNull { it.id == id } else null
        if (clearTranslate && (id == null || picked?.isTranslated != true)) {
            pendingSelectTranslatedCaption = false
            _state.update { it.copy(captionTranslate = "") }
            scope.launch { settings.set(K.captionTranslate, "") }
        }
        val p = trackSelector.buildUponParameters().clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (id == null) {
            p.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            _state.update { it.copy(selectedCaption = null) }
        } else {
            val g = player.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_TEXT && it.mediaTrackGroup.id == id }
            p.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            if (g != null) p.addOverride(TrackSelectionOverride(g.mediaTrackGroup, 0))
        }
        trackSelector.setParameters(p)
    }

    /** Auto-translates captions into [lang] (ISO code, or blank to turn off). */
    fun selectCaptionTranslate(lang: String) {
        val clean = lang.trim()
        _state.update { it.copy(captionTranslate = clean) }
        scope.launch { settings.set(K.captionTranslate, clean) }
        if (clean.isBlank()) {
            pendingSelectTranslatedCaption = false
            val curId = _state.value.selectedCaption
            if (_state.value.captions.firstOrNull { it.id == curId }?.isTranslated == true) {
                selectCaption(null, clearTranslate = false)
            }
            return
        }
        if (_state.value.offline) return
        val d = _state.value.details ?: return
        if (d.captions.isEmpty()) return
        pendingSelectTranslatedCaption = true
        trackSelector.setParameters(
            trackSelector.buildUponParameters().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
        )
        val pos = player.currentPosition
        val playing = player.playWhenReady
        prepare(d, pos, lastCore)
        player.playWhenReady = playing
    }

    // ------------------------------------------------------- SponsorBlock

    private fun resetSponsorSkips() {
        skippedThisView.clear()
        if (_state.value.skipPrompt != null) _state.update { it.copy(skipPrompt = null) }
    }

    fun skipPrompted() {
        val seg = _state.value.skipPrompt ?: return
        skippedThisView += seg.uuid
        if (seg.isHighlight) seekTo(seg.startMs) else {
            val from = player.currentPosition
            seekTo(seg.endMs)
            _events.tryEmit(PlayerEvent.Skipped(seg, from))
        }
        _state.update { it.copy(skipPrompt = null) }
    }

    fun dismissSkipPrompt() {
        _state.value.skipPrompt?.let { skippedThisView += it.uuid }
        _state.update { it.copy(skipPrompt = null) }
    }

    fun undoSkip(event: PlayerEvent.Skipped) {
        player.seekTo(event.fromMs)
    }

    private fun checkSegments(pos: Long) {
        val s = settings.current
        if (!s.sbEnabled) return
        val st = _state.value
        var prompt: Segment? = null
        for (seg in st.segments) {
            val action = s.sbAction(seg.category)
            if (seg.isHighlight) {
                if (action != SegmentAction.Off && pos < 15_000 && seg.uuid !in skippedThisView && seg.startMs > pos + 5_000) prompt = seg
                continue
            }
            if (pos < seg.startMs || pos >= seg.endMs - 300) continue
            if (seg.uuid in skippedThisView) continue
            when (action) {
                SegmentAction.Skip -> {
                    skippedThisView += seg.uuid
                    val dur = player.duration
                    val target = if (dur != C.TIME_UNSET && seg.endMs >= dur - 500) dur else seg.endMs
                    player.seekTo(target)
                    if (s.sbShowToast) _events.tryEmit(PlayerEvent.Skipped(seg, pos))
                    scope.launch { sponsorBlock.reportSkip(s.sbServer, seg.uuid) }
                    return
                }
                SegmentAction.Ask -> prompt = seg
                else -> Unit
            }
        }
        if (prompt != st.skipPrompt) _state.update { it.copy(skipPrompt = prompt) }
    }

    // ---------------------------------------------------------------- ticker

    private fun startTicker() {
        if (tickJob?.isActive == true) return
        tickJob = scope.launch {
            while (isActive) {
                updateProgress()
                val st = _state.value
                if (player.isPlaying) {
                    val pos = player.currentPosition
                    val abTarget = nextAbRepeatSeekMs(pos, st.repeatA, st.repeatB)
                    if (abTarget != null) {
                        player.seekTo(abTarget)
                    } else {
                        checkSegments(pos)
                    }
                    reporter?.progress(seconds(player.currentPosition), playing = true)
                    if (System.currentTimeMillis() - lastSavedAt > 5_000) savePosition()
                }
                if (st.sleepAt in 1..System.currentTimeMillis()) {
                    player.pause()
                    _state.update { it.copy(sleepAt = 0) }
                    _events.tryEmit(PlayerEvent.Message("Sleep timer: playback paused"))
                }
                if (!player.isPlaying && st.sleepAt == 0L) break
                delay(200)
            }
        }
    }

    fun updateProgress() {
        val pos = player.currentPosition.coerceAtLeast(0)
        val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: ((_state.value.details?.durationSec ?: 0) * 1000)
        val live = _state.value.current?.isLive == true || _state.value.details?.isLive == true || player.isCurrentMediaItemLive
        val behindLive = isBehindLiveEdge(live, player.currentLiveOffset, pos, dur)
        _progress.value = Progress(pos, dur, player.bufferedPosition, behindLive)
    }

    private fun seconds(ms: Long) = ms.coerceAtLeast(0) / 1000.0

    /** The last report to the account's history for the video being left. */
    private fun finishReport() {
        if (_state.value.current != null) reporter?.finish(seconds(player.currentPosition))
    }

    private fun savePosition(finished: Boolean = false) {
        val d = _state.value.details ?: return
        if (d.isLive) return
        val pos = if (finished) 0L else player.currentPosition
        if (pos <= 0 && !finished) return
        lastSavedAt = System.currentTimeMillis()
        scope.launch { library.savePosition(d.id, pos) }
    }
}
