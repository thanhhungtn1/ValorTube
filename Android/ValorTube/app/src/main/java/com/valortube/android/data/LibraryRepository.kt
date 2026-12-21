package com.valortube.android.data

import com.valortube.android.data.db.AppDatabase
import com.valortube.android.data.db.BlockedChannel
import com.valortube.android.data.db.HistoryEntry
import com.valortube.android.data.db.PlaylistEntity
import com.valortube.android.data.db.SavedPlaylist
import com.valortube.android.data.db.SearchQuery
import com.valortube.android.data.db.Subscription
import com.valortube.android.data.model.ChannelItem
import com.valortube.android.data.model.PlaylistDetails
import com.valortube.android.data.model.VideoItem
import com.valortube.android.data.prefs.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Local, account-free library: history, subscriptions, playlists, search history, blocks. */
class LibraryRepository(private val db: AppDatabase, private val settings: SettingsRepository) {

    // History
    val history: Flow<List<HistoryEntry>> = db.history().all()
    val progress: Flow<Map<String, Float>> = db.history().progress().map { rows ->
        rows.filter { it.durationSec > 0 && it.positionMs > 0 }
            .associate { it.videoId to (it.positionMs / 1000f / it.durationSec).coerceIn(0f, 1f) }
    }

    suspend fun recordWatch(v: VideoItem) {
        if (!settings.current.saveWatchHistory) return
        val old = db.history().get(v.id)
        val isShort = v.isShort || old?.isShort == true
        val thumb = if (isShort && (v.thumbnail.endsWith("/hqdefault.jpg") || v.thumbnail.endsWith("/mqdefault.jpg"))) {
            "https://i.ytimg.com/vi/${v.id}/oar2.jpg"
        } else {
            v.thumbnail
        }
        db.history().upsert(
            HistoryEntry(
                videoId = v.id, title = v.title, channelName = v.channelName, channelUrl = v.channelUrl,
                thumbnail = thumb, durationSec = v.durationSec, watchedAt = System.currentTimeMillis(),
                positionMs = old?.positionMs ?: 0, watchCount = (old?.watchCount ?: 0) + 1, isShort = isShort,
            )
        )
    }

    suspend fun savePosition(videoId: String, positionMs: Long) {
        if (!settings.current.saveWatchHistory) return
        db.history().setPosition(videoId, positionMs)
    }

    suspend fun resumePosition(videoId: String): Long = db.history().get(videoId)?.positionMs ?: 0
    suspend fun removeFromHistory(id: String) = db.history().delete(id)
    suspend fun clearHistory() = db.history().clear()
    suspend fun recentHistory(n: Int) = db.history().recent(n)

    /**
     * Merges the account's YouTube watch history (most recent first) into the local one. Videos
     * already here keep their own time and progress; new ones are placed just after the nearest
     * newer video both lists share, so the order matches YouTube's.
     */
    suspend fun importHistory(videos: List<VideoItem>): Int {
        if (!settings.current.saveWatchHistory || videos.isEmpty()) return 0
        var anchor = System.currentTimeMillis()
        var added = 0
        for (v in videos) {
            val old = db.history().get(v.id)
            if (old != null) {
                if (v.isShort && !old.isShort) db.history().upsert(old.copy(isShort = true))
                anchor = minOf(anchor, old.watchedAt)
                continue
            }
            anchor -= 1000
            db.history().upsert(
                HistoryEntry(
                    videoId = v.id, title = v.title, channelName = v.channelName, channelUrl = v.channelUrl,
                    thumbnail = v.thumbnail, durationSec = v.durationSec, watchedAt = anchor,
                    positionMs = 0, watchCount = 1, isShort = v.isShort,
                )
            )
            added++
        }
        return added
    }

    /**
     * Merges the account's Watch later (most recent first) into the local
     * playlist: videos saved on YouTube but not here are added, and the shared
     * ones take YouTube's order. Videos saved on this device while offline are
     * kept, after the account's. Returns how many were new.
     */
    suspend fun importWatchLater(videos: List<VideoItem>): Int {
        if (videos.isEmpty()) return 0
        val pid = AppDatabase.WATCH_LATER
        val local = db.playlists().videosList(pid).map { it.videoId }
        val known = local.toHashSet()
        var added = 0
        for (v in videos) {
            if (known.add(v.id)) {
                db.playlists().add(pid, v)
                added++
            }
        }
        // Newest first, as YouTube shows it, with this device's extras last.
        val remote = videos.map { it.id }.filter { it in known }.distinct()
        val order = remote + local.filter { it !in remote }
        if (order.isNotEmpty()) db.playlists().reorder(pid, order)
        return added
    }

    // Subscriptions
    val subscriptions: Flow<List<Subscription>> = db.subscriptions().all()
    fun isSubscribed(url: String): Flow<Boolean> = db.subscriptions().isSubscribed(url)

    suspend fun subscribe(url: String, name: String, avatar: String?) {
        db.subscriptions().upsert(Subscription(channelUrl = url, channelId = url.substringAfterLast('/'), name = name, avatar = avatar))
    }

    suspend fun subscribe(c: ChannelItem) = subscribe(c.url, c.name, c.avatar)

    suspend fun unsubscribe(url: String) {
        db.subscriptions().delete(url)
        db.feed().pruneUnsubscribed()
    }

    /** Adds channels that aren't subscribed yet; returns how many were new. */
    suspend fun importSubscriptions(list: List<Subscription>): Int =
        db.subscriptions().insertAll(list).count { it != -1L }

    // Playlists
    val playlists = db.playlists().summaries()
    val savedPlaylists = db.playlists().saved()
    fun playlist(id: Long) = db.playlists().playlist(id)
    fun playlistVideos(id: Long) = db.playlists().videos(id)
    fun inPlaylist(pid: Long, videoId: String) = db.playlists().contains(pid, videoId)
    suspend fun playlistsContaining(videoId: String) = db.playlists().playlistsContaining(videoId).toSet()
    suspend fun createPlaylist(name: String): Long = db.playlists().insert(PlaylistEntity(name = name.trim()))
    suspend fun renamePlaylist(id: Long, name: String) = db.playlists().rename(id, name.trim())
    suspend fun deletePlaylist(id: Long) { db.playlists().clearVideos(id); db.playlists().delete(id) }
    suspend fun addToPlaylist(pid: Long, v: VideoItem) = db.playlists().add(pid, v)
    suspend fun removeFromPlaylist(pid: Long, videoId: String) = db.playlists().removeVideo(pid, videoId)
    suspend fun reorderPlaylist(pid: Long, ids: List<String>) = db.playlists().reorder(pid, ids)

    suspend fun toggleWatchLater(v: VideoItem): Boolean {
        val has = AppDatabase.WATCH_LATER in playlistsContaining(v.id)
        if (has) removeFromPlaylist(AppDatabase.WATCH_LATER, v.id) else addToPlaylist(AppDatabase.WATCH_LATER, v)
        return !has
    }

    suspend fun setLiked(v: VideoItem, liked: Boolean) {
        if (liked) addToPlaylist(AppDatabase.LIKED, v) else removeFromPlaylist(AppDatabase.LIKED, v.id)
    }

    fun isSaved(url: String) = db.playlists().isSaved(url)
    suspend fun savePlaylist(p: PlaylistDetails) =
        db.playlists().save(SavedPlaylist(p.url, p.name, p.thumbnail, p.uploader, p.count))
    suspend fun unsavePlaylist(url: String) = db.playlists().unsave(url)

    // Search history
    val searches = db.misc().searches()
    suspend fun addSearch(q: String) {
        if (settings.current.saveSearchHistory && q.isNotBlank()) db.misc().addSearch(SearchQuery(q.trim()))
    }

    /** Adds the account's recent searches (most recent first) below the searches made here. */
    suspend fun importSearches(queries: List<String>): Int {
        if (!settings.current.saveSearchHistory || queries.isEmpty()) return 0
        val existing = db.misc().recentSearches(500).map { it.query.trim().lowercase() }.toHashSet()
        val base = System.currentTimeMillis() - 7L * 86_400_000
        var added = 0
        queries.forEachIndexed { idx, raw ->
            val q = raw.trim()
            if (q.isNotEmpty() && existing.add(q.lowercase())) {
                db.misc().addSearch(SearchQuery(query = q, at = base - idx * 60_000L))
                added++
            }
        }
        return added
    }
    suspend fun deleteSearch(q: String) = db.misc().deleteSearch(q)
    suspend fun clearSearches() = db.misc().clearSearches()
    suspend fun recentSearches(n: Int) = db.misc().recentSearches(n)

    // Blocked channels
    val blocked = db.misc().blocked()
    suspend fun block(url: String, name: String) = db.misc().block(BlockedChannel(url, name))
    suspend fun unblock(url: String) = db.misc().unblock(url)
}
