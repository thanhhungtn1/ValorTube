package com.valortube.android.data

import android.content.Context
import com.valortube.android.data.model.ContentItem
import com.valortube.android.data.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class CachedHomeFeed(
    val version: Int = CACHE_VERSION,
    val source: String,
    val at: Long,
    val items: List<VideoItem>,
) {
    companion object {
        /** Bumped when the cached item shape changes so stale entries are ignored. */
        const val CACHE_VERSION = 1
    }
}

/**
 * The Home "All" feed from the last session, shown at once on start while the
 * new one loads (like the desktop app's `home_cache`). Kept for three days and
 * only reused for the same feed source (local, account or subscriptions).
 */
class HomeFeedCache(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("home_feed_cache", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val maxAgeMs = 3L * 24 * 60 * 60 * 1000

    suspend fun load(source: String): List<VideoItem> = withContext(Dispatchers.IO) {
        val raw = prefs.getString(KEY, null) ?: return@withContext emptyList()
        val cached = runCatching { json.decodeFromString(CachedHomeFeed.serializer(), raw) }.getOrNull()
            ?: return@withContext emptyList()
        if (cached.version != CachedHomeFeed.CACHE_VERSION || cached.source != source ||
            System.currentTimeMillis() - cached.at > maxAgeMs
        ) {
            return@withContext emptyList()
        }
        cached.items
    }

    suspend fun save(items: List<ContentItem>, source: String) = withContext(Dispatchers.IO) {
        val videos = items.filterIsInstance<VideoItem>().take(60)
        if (videos.isEmpty()) return@withContext
        val payload = CachedHomeFeed(source = source, at = System.currentTimeMillis(), items = videos)
        prefs.edit().putString(KEY, json.encodeToString(CachedHomeFeed.serializer(), payload)).apply()
    }

    private companion object {
        const val KEY = "feed"
    }
}
