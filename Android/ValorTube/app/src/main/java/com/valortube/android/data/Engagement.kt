package com.valortube.android.data

import com.valortube.android.AppContainer
import com.valortube.android.data.model.VideoItem
import com.valortube.android.data.prefs.K
import com.valortube.android.ui.describe
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

enum class Rating { None, Liked, Disliked }

/**
 * Likes, dislikes and subscriptions: kept in the local library, and sent to YouTube as well when
 * an account is signed in. Returns a message when YouTube refused the change.
 */
class Engagement(private val c: AppContainer) {
    fun rating(videoId: String): Flow<Rating> =
        combine(c.library.inPlaylist(com.valortube.android.data.db.AppDatabase.LIKED, videoId), c.settings.settings.map { videoId in it.dislikedVideos }.distinctUntilChanged()) { l, d ->
            when { l -> Rating.Liked; d -> Rating.Disliked; else -> Rating.None }
        }

    suspend fun rate(video: VideoItem, to: Rating): String? {
        c.library.setLiked(video, to == Rating.Liked)
        val disliked = c.settings.current.dislikedVideos
        val next = if (to == Rating.Disliked) disliked + video.id else disliked - video.id
        if (next != disliked) c.settings.set(K.dislikedVideos, next)
        if (!c.account.signedIn) return null
        val kind = when (to) { Rating.Liked -> "like"; Rating.Disliked -> "dislike"; Rating.None -> "removelike" }
        return try { c.account.rate(video.id, kind); null } catch (e: Exception) { "Saved here, but YouTube didn't update: ${describe(e)}" }
    }

    suspend fun subscribe(channelUrl: String, name: String, avatar: String?, on: Boolean): String? {
        if (on) c.library.subscribe(channelUrl, name, avatar) else c.library.unsubscribe(channelUrl)
        val id = channelUrl.substringAfter("/channel/", "").substringBefore('/').substringBefore('?')
        if (!c.account.signedIn || !id.startsWith("UC")) return null
        return try { c.account.setSubscribed(id, on); null } catch (e: Exception) { "Saved here, but YouTube didn't update: ${describe(e)}" }
    }

    /**
     * Saves [video] to, or removes it from, Watch later. The local library
     * changes at once; a signed-in account's YouTube Watch later is updated
     * too, so the playlist stays the same on every device. Returns the message
     * to show.
     */
    suspend fun toggleWatchLater(video: VideoItem): String {
        val added = c.library.toggleWatchLater(video)
        val done = if (added) "Saved to Watch later" else "Removed from Watch later"
        if (!c.account.signedIn) return done
        return try {
            c.account.setWatchLater(video.id, added)
            done
        } catch (e: Exception) {
            "$done on this device, but YouTube didn't update: ${describe(e)}"
        }
    }

    /**
     * Hides [video] locally and sends YouTube its session-scoped NOT_INTERESTED
     * feedback token when signed in. Returns true when YouTube accepted the signal.
     */
    suspend fun markNotInterested(video: VideoItem): Boolean {
        val id = video.id
        c.settings.edit { it[K.notInterested] = (it[K.notInterested] ?: emptySet()) + id }
        val token = video.feedbackToken
        if (!c.account.signedIn || token.isNullOrBlank()) return false
        return runCatching { c.account.sendFeedback(token) }.isSuccess
    }
}
