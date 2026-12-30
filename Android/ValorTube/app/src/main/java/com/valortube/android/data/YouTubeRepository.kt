package com.valortube.android.data

import com.valortube.android.data.core.RustCore
import com.valortube.android.data.innertube.YouTubeWeb
import com.valortube.android.data.model.CaptionTrack
import com.valortube.android.data.model.ChannelDetails
import com.valortube.android.data.model.ChannelItem
import com.valortube.android.data.model.ChannelTab
import com.valortube.android.data.model.Chapter
import com.valortube.android.data.model.Comment
import com.valortube.android.data.model.ContentItem
import com.valortube.android.data.model.MediaStream
import com.valortube.android.data.model.PagedResult
import com.valortube.android.data.model.PlaylistDetails
import com.valortube.android.data.model.PlaylistItem
import com.valortube.android.data.model.StoryboardSet
import com.valortube.android.data.model.VideoDetails
import com.valortube.android.data.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.feed.FeedInfo
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.DateWrapper
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeStreamLinkHandlerFactory
import uniffi.rusttube_android_ffi.FfiStoryboard
import uniffi.rusttube_android_ffi.FfiStreamFormat
import uniffi.rusttube_android_ffi.FfiStreamInfo
import java.util.concurrent.ConcurrentHashMap

/** Search filters offered in the search screen. */
enum class SearchFilter(val label: String, val contentFilter: String) {
    All("All", "all"),
    Videos("Videos", "videos"),
    Channels("Channels", "channels"),
    Playlists("Playlists", "playlists"),
    Music("Music", "music_songs"),
}

/**
 * Explore category channels (label to channel id), matching the desktop
 * app's EXPLORE list: YouTube removed the Trending page in 2025, so these
 * official category channels stand in for it.
 */
object Explore {
    val channels: List<Pair<String, String>> = listOf(
        "Music" to "UC-9-kyTW8ZkZNDHQJ6FgpwQ",
        "Gaming" to "UCOpNcN46UbXVtpKMrmU4Abg",
        "News" to "UCYfdidRxbB8Qhf0Nx7ioOYw",
        "Sports" to "UCEgdi0XIXXZ-qJOFPf4JSKw",
        "Live" to "UC4R8DWoMoI7CAwX8_LjQHig",
        "Fashion & Beauty" to "UCrpQ4p1Ql_hG8rKXIKM1MOQ",
        "Learning" to "UCtFRv9O2AHqOZjjynzrv-xg",
    )
}

/** The YouTube feeds that can fill Home's chips. */
enum class Kiosk(val label: String, val id: String) {
    Gaming("Gaming", "trending_gaming"),
    Podcasts("Podcasts", "trending_podcasts_episodes"),
    Live("Live", "live"),
    Music("Music", "trending_music"),
    Movies("Movies & trailers", "trending_movies_and_shows"),
}

/**
 * Everything the app reads from YouTube goes through here. NewPipeExtractor does the
 * parsing; this class maps its objects to the app's immutable models.
 */
class YouTubeRepository {
    private val yt get() = ServiceList.YouTube
    private val detailsCache = object : LinkedHashMap<String, Pair<Long, VideoDetails>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, VideoDetails>>?) = size > 40
    }
    private val channelAvatarCache = ConcurrentHashMap<String, String>()
    private val kioskCache = ConcurrentHashMap<Kiosk, Pair<Long, PagedResult<ContentItem>>>()
    private val exploreCache = ConcurrentHashMap<String, Pair<Long, com.valortube.android.data.innertube.ShelfPage>>()
    private val feedCacheTtlMs = 15 * 60_000L

    fun setLocale(language: String, country: String) {
        // With no explicit content language, follow the device like InnerTube does. Falling back to
        // Localization.DEFAULT (English) made NewPipe's titles differ from InnerTube's in the same feed.
        val device = java.util.Locale.getDefault()
        val deviceLocalization = Localization.fromLocale(device).takeIf { it.languageCode != "und" } ?: Localization.DEFAULT
        val loc = if (language.isBlank()) deviceLocalization
        else Localization.fromLocalizationCode(language).orElse(deviceLocalization)
        NewPipe.setupLocalization(loc, ContentCountry(country.ifBlank { device.country.ifBlank { "US" } }))
        kioskCache.clear()
        exploreCache.clear()
    }

    suspend fun search(query: String, filter: SearchFilter): PagedResult<ContentItem> = io {
        val handler = yt.searchQHFactory.fromQuery(query, listOf(filter.contentFilter), "")
        val info = SearchInfo.getInfo(yt, handler)
        PagedResult(info.relatedItems.mapNotNull(::mapItem), info.nextPage)
    }

    suspend fun searchMore(query: String, filter: SearchFilter, page: Page): PagedResult<ContentItem> = io {
        val handler = yt.searchQHFactory.fromQuery(query, listOf(filter.contentFilter), "")
        val more = SearchInfo.getMoreItems(yt, handler, page)
        PagedResult(more.items.mapNotNull(::mapItem), more.nextPage)
    }

    /** An Explore category channel's shelves (see [Explore]). */
    suspend fun exploreShelves(channelId: String): List<com.valortube.android.data.innertube.Shelf> =
        exploreShelvesPage(channelId).shelves

    /** A paginated Explore category channel's shelves and continuation token. */
    suspend fun exploreShelvesPage(channelId: String, continuation: String? = null): com.valortube.android.data.innertube.ShelfPage {
        if (continuation == null) {
            exploreCache[channelId]?.takeIf { System.currentTimeMillis() - it.first < feedCacheTtlMs }?.let { return it.second }
        }
        val page = io { com.valortube.android.data.innertube.YouTubeWeb.exploreShelvesPage(channelId, continuation) }
        if (continuation == null && page.shelves.isNotEmpty()) {
            exploreCache[channelId] = System.currentTimeMillis() to page
        }
        return page
    }

    suspend fun suggestions(query: String): List<String> = io {
        if (query.isBlank()) emptyList() else yt.suggestionExtractor.suggestionList(query)
    }

    suspend fun kiosk(kiosk: Kiosk): PagedResult<ContentItem> {
        kioskCache[kiosk]?.takeIf { System.currentTimeMillis() - it.first < feedCacheTtlMs }?.let { return it.second }
        val result = io {
            val url = yt.kioskList.getListLinkHandlerFactoryByType(kiosk.id).fromId(kiosk.id).url
            val info = KioskInfo.getInfo(yt, url)
            PagedResult(info.relatedItems.mapNotNull(::mapItem), info.nextPage)
        }
        if (result.items.isNotEmpty()) kioskCache[kiosk] = System.currentTimeMillis() to result
        return result
    }

    suspend fun kioskMore(kiosk: Kiosk, page: Page): PagedResult<ContentItem> = io {
        val url = yt.kioskList.getListLinkHandlerFactoryByType(kiosk.id).fromId(kiosk.id).url
        val more = KioskInfo.getMoreItems(yt, url, page)
        PagedResult(more.items.mapNotNull(::mapItem), more.nextPage)
    }

    fun cachedDetails(id: String): VideoDetails? = synchronized(detailsCache) {
        detailsCache[id]?.takeIf { System.currentTimeMillis() - it.first < 4 * 3600_000L }?.second
    }

    fun clearDetailsCache() = synchronized(detailsCache) { detailsCache.clear() }

    suspend fun video(id: String, forceRefresh: Boolean = false): VideoDetails {
        if (!forceRefresh) cachedDetails(id)?.let { return it }
        val details = try {
            io {
                val info = StreamInfo.getInfo(yt, "https://www.youtube.com/watch?v=$id")
                mapDetails(id, info)
            }
        } catch (e: Exception) {
            val hasAccountAuth = RustCore.syncAccount()
            if (!shouldFallbackToCore(e, hasAccountAuth)) throw e
            val core = RustCore.resolveStreams(id, forceRefresh = forceRefresh) ?: throw e
            val channelUrl = if (core.channelId.isNotBlank()) "https://www.youtube.com/channel/${core.channelId}" else ""
            val avatar = if (channelUrl.isNotBlank()) {
                knownAvatar(channelUrl) ?: runCatching { YouTubeWeb.channelAvatar(channelUrl) }.getOrNull()
            } else {
                null
            }
            val related = runCatching { YouTubeWeb.related(id) }.getOrDefault(emptyList())
            mapCoreDetails(id, core, avatar, related)
        }
        synchronized(detailsCache) { detailsCache[id] = System.currentTimeMillis() to details }
        details.channelAvatar?.let { if (details.channelUrl.isNotBlank()) channelAvatarCache[details.channelUrl] = it }
        return details
    }

    suspend fun comments(videoId: String): PagedResult<Comment> = io {
        val info = CommentsInfo.getInfo(yt, "https://www.youtube.com/watch?v=$videoId")
        if (info.isCommentsDisabled) throw CommentsDisabledException()
        PagedResult(info.relatedItems.map(::mapComment), info.nextPage)
    }

    suspend fun commentsMore(videoId: String, page: Page): PagedResult<Comment> = io {
        val more = CommentsInfo.getMoreItems(yt, "https://www.youtube.com/watch?v=$videoId", page)
        PagedResult(more.items.map(::mapComment), more.nextPage)
    }

    suspend fun channel(url: String): ChannelDetails = io {
        val info = ChannelInfo.getInfo(yt, url)
        val tabs = info.tabs.mapNotNull { h ->
            val name = when (h.contentFilters.firstOrNull()) {
                ChannelTabs.VIDEOS -> "Videos"
                ChannelTabs.SHORTS -> "Shorts"
                ChannelTabs.LIVESTREAMS -> "Live"
                ChannelTabs.PLAYLISTS -> "Playlists"
                ChannelTabs.PODCASTS -> "Podcasts"
                ChannelTabs.COURSES -> "Courses"
                ChannelTabs.ALBUMS -> "Albums"
                ChannelTabs.TRACKS -> "Tracks"
                else -> null
            }
            name?.let { ChannelTab(it, h) }
        }
        val avatar = best(info.avatars, 176)
        avatar?.let { channelAvatarCache[info.url] = it }
        ChannelDetails(
            url = info.url, id = info.id, name = info.name, avatar = avatar,
            banner = best(info.banners, 1280), subscribers = info.subscriberCount,
            description = info.description.orEmpty(), verified = info.isVerified,
            handle = null, tabs = tabs,
        )
    }

    suspend fun channelTab(handler: ListLinkHandler): PagedResult<ContentItem> = io {
        val info = ChannelTabInfo.getInfo(yt, handler)
        PagedResult(info.relatedItems.mapNotNull(::mapItem), info.nextPage)
    }

    suspend fun channelTabMore(handler: ListLinkHandler, page: Page): PagedResult<ContentItem> = io {
        val more = ChannelTabInfo.getMoreItems(yt, handler, page)
        PagedResult(more.items.mapNotNull(::mapItem), more.nextPage)
    }

    /** Latest uploads of a channel from its RSS feed: one light request per channel. */
    suspend fun channelFeed(channelUrl: String): List<VideoItem> = io {
        val info = FeedInfo.getInfo(yt, channelUrl)
        info.relatedItems.filterIsInstance<StreamInfoItem>().mapNotNull(::mapStream)
    }

    fun knownAvatar(channelUrl: String): String? = channelAvatarCache[channelUrl]

    private val avatarGate = kotlinx.coroutines.sync.Semaphore(4)
    private val avatarMisses = ConcurrentHashMap<String, Long>()
    private val avatarLoads = ConcurrentHashMap<String, kotlinx.coroutines.Deferred<String?>>()

    /**
     * The avatar of a channel whose videos arrived without one (popular lists, the TV feed,
     * collaborations): from the cache, else read once from the channel's page.
     */
    suspend fun channelAvatar(channelUrl: String): String? {
        if (channelUrl.isBlank()) return null
        channelAvatarCache[channelUrl]?.let { return it }
        if ((avatarMisses[channelUrl] ?: 0L) > System.currentTimeMillis() - 10 * 60_000L) return null
        val load = avatarLoads.getOrPut(channelUrl) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).async {
                avatarGate.withPermit {
                    runCatching { com.valortube.android.data.innertube.YouTubeWeb.channelAvatar(channelUrl) }.getOrNull()
                }.also { a ->
                    if (a != null) channelAvatarCache[channelUrl] = a else avatarMisses[channelUrl] = System.currentTimeMillis()
                    avatarLoads.remove(channelUrl)
                }
            }
        }
        return load.await()
    }

    suspend fun playlist(url: String): PlaylistDetails = io {
        val info = PlaylistInfo.getInfo(yt, url)
        PlaylistDetails(
            url = info.url, id = info.id, name = info.name,
            uploader = info.uploaderName.orEmpty(), uploaderUrl = info.uploaderUrl,
            uploaderAvatar = best(info.uploaderAvatars, 88),
            thumbnail = best(info.thumbnails, 720) ?: info.relatedItems.firstOrNull()?.let { best(it.thumbnails, 720) },
            count = info.streamCount, description = info.description?.content.orEmpty(),
            items = info.relatedItems.mapNotNull(::mapStream), nextPage = info.nextPage,
        )
    }

    suspend fun playlistMore(url: String, page: Page): PagedResult<VideoItem> = io {
        val more = PlaylistInfo.getMoreItems(yt, url, page)
        PagedResult(more.items.mapNotNull(::mapStream), more.nextPage)
    }

    suspend fun resolveLink(text: String): ResolvedLink? = io {
        val t = text.trim()
        if (!t.startsWith("http") && !t.contains("youtu")) return@io null
        val url = if (t.startsWith("http")) t else "https://$t"
        runCatching {
            when (yt.getLinkTypeByUrl(url)) {
                org.schabi.newpipe.extractor.StreamingService.LinkType.STREAM ->
                    ResolvedLink.Video(YoutubeStreamLinkHandlerFactory.getInstance().getId(url), timestampOf(url))
                org.schabi.newpipe.extractor.StreamingService.LinkType.CHANNEL -> ResolvedLink.Channel(url)
                org.schabi.newpipe.extractor.StreamingService.LinkType.PLAYLIST -> ResolvedLink.Playlist(url)
                else -> null
            }
        }.getOrNull()
    }

    private fun timestampOf(url: String): Long {
        val t = Regex("[?&#]t=([0-9hms]+)").find(url)?.groupValues?.get(1) ?: return 0
        t.toLongOrNull()?.let { return it }
        var total = 0L
        Regex("(\\d+)([hms])").findAll(t).forEach {
            val v = it.groupValues[1].toLong()
            total += when (it.groupValues[2]) { "h" -> v * 3600; "m" -> v * 60; else -> v }
        }
        return total
    }

    // ---------------------------------------------------------------- mapping

    private fun mapDetails(id: String, info: StreamInfo): VideoDetails {
        val live = info.streamType == StreamType.LIVE_STREAM || info.streamType == StreamType.AUDIO_LIVE_STREAM
        val desc: Description = info.description ?: Description.EMPTY_DESCRIPTION
        return VideoDetails(
            id = id,
            title = info.name,
            description = desc.content,
            descriptionIsHtml = desc.type == Description.Type.HTML,
            channelName = info.uploaderName.orEmpty(),
            channelUrl = info.uploaderUrl.orEmpty(),
            channelAvatar = best(info.uploaderAvatars, 176),
            channelSubscribers = info.uploaderSubscriberCount,
            channelVerified = info.isUploaderVerified,
            viewCount = info.viewCount,
            likeCount = info.likeCount,
            uploadedText = info.textualUploadDate,
            uploadedAt = epoch(info.uploadDate),
            durationSec = info.duration,
            thumbnail = best(info.thumbnails, 1280) ?: VideoItem.thumbnailFor(id),
            isLive = live,
            isShort = info.isShortFormContent,
            hlsUrl = info.hlsUrl?.takeIf { it.isNotBlank() },
            dashUrl = info.dashMpdUrl?.takeIf { it.isNotBlank() },
            videoStreams = info.videoOnlyStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }.mapNotNull(::mapVideoStream),
            audioStreams = info.audioStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }.mapNotNull(::mapAudioStream),
            muxedStreams = info.videoStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }.mapNotNull(::mapVideoStream),
            chapters = info.streamSegments.map { Chapter(it.title, it.startTimeSeconds.toLong(), it.previewUrl) },
            captions = info.subtitles.mapNotNull { s ->
                // The extractor links every track as TTML; the same address serves WebVTT.
                val url = s.content?.replace("fmt=ttml", "fmt=vtt") ?: return@mapNotNull null
                if ("fmt=vtt" !in url) return@mapNotNull null
                CaptionTrack(url, s.languageTag ?: "und", s.displayLanguageName ?: s.languageTag ?: "Unknown", s.isAutoGenerated, "text/vtt")
            }.distinctBy { it.language + it.autoGenerated },
            storyboards = info.previewFrames.map {
                StoryboardSet(it.urls, it.frameWidth, it.frameHeight, it.totalCount, it.durationPerFrame, it.framesPerPageX, it.framesPerPageY)
            },
            related = info.relatedItems.mapNotNull(::mapItem),
            tags = info.tags.orEmpty(),
            category = info.category?.takeIf { it.isNotBlank() },
            license = info.licence?.takeIf { it.isNotBlank() },
            ageLimit = info.ageLimit,
        )
    }

    private fun mapVideoStream(s: VideoStream): MediaStream? {
        val url = s.content ?: return null
        val itag = s.itagItem
        return MediaStream(
            url = url,
            itag = s.itag,
            mimeType = s.format?.mimeType ?: "video/mp4",
            codec = s.codec ?: "",
            bitrate = itag?.bitrate ?: s.bitrate,
            width = s.width,
            height = s.height,
            fps = s.fps,
            qualityLabel = s.getResolution() ?: "${s.height}p",
            contentLength = itag?.contentLength ?: -1,
            initStart = s.initStart, initEnd = s.initEnd, indexStart = s.indexStart, indexEnd = s.indexEnd,
        )
    }

    private fun mapAudioStream(s: AudioStream): MediaStream? {
        val url = s.content ?: return null
        val itag = s.itagItem
        return MediaStream(
            url = url,
            itag = s.itag,
            mimeType = s.format?.mimeType ?: "audio/mp4",
            codec = s.codec ?: "",
            bitrate = itag?.bitrate ?: (s.averageBitrate * 1000),
            contentLength = itag?.contentLength ?: -1,
            initStart = s.initStart, initEnd = s.initEnd, indexStart = s.indexStart, indexEnd = s.indexEnd,
            audioSampleRate = itag?.sampleRate ?: 48000,
            audioChannels = itag?.audioChannels?.takeIf { it > 0 } ?: 2,
            audioTrackId = s.audioTrackId,
            audioTrackName = s.audioTrackName,
            isOriginalAudio = s.audioTrackType == null || s.audioTrackType == org.schabi.newpipe.extractor.stream.AudioTrackType.ORIGINAL,
            isDescriptiveAudio = s.audioTrackType == org.schabi.newpipe.extractor.stream.AudioTrackType.DESCRIPTIVE,
            language = s.audioLocale?.toLanguageTag(),
        )
    }

    private fun mapComment(c: CommentsInfoItem) = Comment(
        id = c.commentId ?: c.url.orEmpty(),
        author = c.uploaderName.orEmpty(),
        authorUrl = c.uploaderUrl.orEmpty(),
        authorAvatar = best(c.uploaderAvatars, 88),
        text = c.commentText.content,
        isHtml = c.commentText.type == Description.Type.HTML,
        publishedText = c.textualUploadDate.orEmpty(),
        likeCount = c.likeCount,
        likeText = c.textualLikeCount,
        replyCount = c.replyCount.coerceAtLeast(0),
        replies = c.replies,
        pinned = c.isPinned,
        hearted = c.isHeartedByUploader,
        isChannelOwner = c.isChannelOwner,
        verified = c.isUploaderVerified,
        edited = c.isEdited,
    )

    fun mapItem(item: InfoItem): ContentItem? = when (item) {
        is StreamInfoItem -> mapStream(item)
        is ChannelInfoItem -> ChannelItem(
            url = item.url,
            id = item.url.substringAfterLast('/'),
            name = item.name,
            avatar = best(item.thumbnails, 176),
            subscribers = item.subscriberCount,
            videoCount = item.streamCount,
            description = item.description,
            verified = item.isVerified,
        )
        is PlaylistInfoItem -> PlaylistItem(
            url = item.url,
            id = item.url.substringAfter("list=", item.url).substringBefore('&'),
            name = item.name,
            thumbnail = best(item.thumbnails, 720),
            uploader = item.uploaderName.orEmpty(),
            count = item.streamCount,
            isMix = item.url.contains("list=RD"),
        )
        else -> null
    }

    fun mapStream(item: StreamInfoItem): VideoItem? {
        val id = runCatching { YoutubeStreamLinkHandlerFactory.getInstance().getId(item.url) }.getOrNull()
            ?: runCatching { extractVideoIdFallback(item.url) }.getOrNull() ?: return null
        val live = item.streamType == StreamType.LIVE_STREAM || item.streamType == StreamType.AUDIO_LIVE_STREAM
        val uploadedAt = epoch(item.uploadDate)
        return VideoItem(
            id = id,
            title = item.name,
            channelName = item.uploaderName.orEmpty(),
            channelUrl = item.uploaderUrl.orEmpty(),
            channelAvatar = best(item.uploaderAvatars, 88) ?: item.uploaderUrl?.let { channelAvatarCache[it] },
            thumbnail = best(item.thumbnails, 720) ?: VideoItem.thumbnailFor(id),
            durationSec = item.duration.coerceAtLeast(0),
            viewCount = item.viewCount,
            uploadedText = item.textualUploadDate,
            uploadedAt = uploadedAt,
            isLive = live,
            isUpcoming = uploadedAt != null && uploadedAt > System.currentTimeMillis() + 60_000,
            isShort = item.isShortFormContent || item.url.contains("/shorts/"),
            verified = item.isUploaderVerified,
        )
    }

    /** Extracts a YouTube video ID from a URL when [YoutubeStreamLinkHandlerFactory.getId] rejects it
     * (e.g. watch URLs that also carry a `list` parameter, which the factory treats as playlist URLs). */
    private fun extractVideoIdFallback(url: String?): String? {
        if (url.isNullOrBlank()) return null
        // https://www.youtube.com/watch?v=VIDEO_ID[&list=...]
        Regex("[?&]v=([a-zA-Z0-9_-]{11})(?:&|#|$)").find(url)?.groupValues?.get(1)?.let { return it }
        // https://youtu.be/VIDEO_ID
        Regex("youtu\\.be/([a-zA-Z0-9_-]{11})(?:/?[?#]|$)").find(url)?.groupValues?.get(1)?.let { return it }
        // https://www.youtube.com/embed/VIDEO_ID
        Regex("embed/([a-zA-Z0-9_-]{11})").find(url)?.groupValues?.get(1)?.let { return it }
        return null
    }

    private fun epoch(d: DateWrapper?): Long? = runCatching { d?.instant?.toEpochMilli() }.getOrNull()

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    companion object {
        /** Picks the smallest image at least [target] px wide, or the largest one. */
        fun best(images: List<Image>?, target: Int): String? {
            if (images.isNullOrEmpty()) return null
            val known = images.filter { it.width > 0 }
            val pick = known.filter { it.width >= target }.minByOrNull { it.width }
                ?: known.maxByOrNull { it.width }
                ?: images.last()
            return pick.url.let { if (it.startsWith("//")) "https:$it" else it }
        }
    }
}

class CommentsDisabledException : Exception("Comments are turned off")

sealed interface ResolvedLink {
    data class Video(val id: String, val startSec: Long) : ResolvedLink
    data class Channel(val url: String) : ResolvedLink
    data class Playlist(val url: String) : ResolvedLink
}

/**
 * Whether the Rust core should be tried after NewPipe failed. Age-restricted
 * videos are only worth trying when a sign-in (TV token or browser cookies)
 * can authenticate the request; private videos never are.
 */
internal fun shouldFallbackToCore(e: Throwable, hasAccountAuth: Boolean = false): Boolean = when (e) {
    is kotlinx.coroutines.CancellationException,
    is PrivateContentException -> false
    is AgeRestrictedContentException -> hasAccountAuth
    else -> true
}

internal fun expandCoreStoryboard(sb: FfiStoryboard): StoryboardSet? {
    val cols = sb.cols.toInt()
    val rows = sb.rows.toInt()
    val width = sb.width.toInt()
    val height = sb.height.toInt()
    val count = sb.count.toInt()
    if (cols <= 0 || rows <= 0 || width <= 0 || height <= 0 || count <= 0 || sb.urlTemplate.isBlank()) return null
    val perPage = (cols * rows).coerceAtLeast(1)
    val pages = ((count + perPage - 1) / perPage).coerceAtLeast(1)
    val urls = (0 until pages).map { sb.urlTemplate.replace("\$M", it.toString()) }
    return StoryboardSet(
        urls = urls,
        frameWidth = width,
        frameHeight = height,
        totalCount = count,
        durationPerFrameMs = sb.intervalMs.toInt(),
        framesPerPageX = cols,
        framesPerPageY = rows,
    )
}

internal fun toMediaStream(f: FfiStreamFormat): MediaStream = MediaStream(
    url = f.url,
    itag = f.itag.toInt(),
    mimeType = f.mimeType,
    codec = f.codecs,
    bitrate = f.bitrate.toInt(),
    width = f.width.toInt(),
    height = f.height.toInt(),
    fps = f.fps.toInt(),
    qualityLabel = f.qualityLabel,
    contentLength = f.contentLength?.toLong() ?: -1L,
    initStart = f.initStart?.toInt() ?: -1,
    initEnd = f.initEnd?.toInt() ?: -1,
    indexStart = f.indexStart?.toInt() ?: -1,
    indexEnd = f.indexEnd?.toInt() ?: -1,
    audioSampleRate = if (f.isAudio) 48000 else 0,
    audioTrackId = f.audioLanguage,
    isOriginalAudio = f.audioDefault,
    language = f.audioLanguage,
)

internal fun mapCoreDetails(
    id: String,
    core: FfiStreamInfo,
    channelAvatar: String? = null,
    related: List<ContentItem> = emptyList(),
): VideoDetails {
    val channelUrl = if (core.channelId.isNotBlank()) "https://www.youtube.com/channel/${core.channelId}" else ""
    val hlsUrl = core.hlsUrl?.takeIf { it.isNotBlank() }
    val videoStreams = if (core.hlsOnly) emptyList() else core.formats.filter { !it.isAudio && !it.isMuxed }.map(::toMediaStream)
    val audioStreams = if (core.hlsOnly) emptyList() else core.formats.filter { it.isAudio }.map(::toMediaStream)
    val muxedStreams = if (core.hlsOnly) emptyList() else core.formats.filter { it.isMuxed }.map(::toMediaStream)
    return VideoDetails(
        id = id,
        title = core.title.ifBlank { core.author }.ifBlank { id },
        description = core.description,
        descriptionIsHtml = false,
        channelName = core.author,
        channelUrl = channelUrl,
        channelAvatar = channelAvatar,
        channelSubscribers = -1L,
        channelVerified = false,
        viewCount = core.viewCount?.toLong() ?: -1L,
        likeCount = -1L,
        uploadedText = null,
        uploadedAt = null,
        durationSec = core.lengthSecs.toLong(),
        thumbnail = VideoItem.thumbnailFor(id),
        isLive = core.isLive,
        isShort = false,
        hlsUrl = hlsUrl,
        dashUrl = null,
        videoStreams = videoStreams,
        audioStreams = audioStreams,
        muxedStreams = muxedStreams,
        chapters = emptyList(),
        captions = core.captions.map {
            CaptionTrack(
                url = it.url,
                language = it.lang.ifBlank { "und" },
                label = it.name.ifBlank { it.lang.ifBlank { "Unknown" } },
                autoGenerated = it.auto,
                mimeType = "text/vtt",
            )
        }.distinctBy { it.language + it.autoGenerated },
        storyboards = listOfNotNull(core.storyboard?.let(::expandCoreStoryboard)),
        related = related,
        tags = emptyList(),
        category = null,
        license = null,
        ageLimit = 0,
    )
}
