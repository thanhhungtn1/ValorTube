package com.valortube.android.data.core

import android.content.Context
import android.util.Log
import com.valortube.android.data.prefs.AppSettings
import com.valortube.android.data.prefs.SbCategory
import com.valortube.android.data.services.Segment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uniffi.rusttube_android_ffi.FfiStreamInfo
import java.util.Locale

/**
 * Bridge to the Rust core (`crates/rusttube-core`, built by
 * `android/build-rust.ps1` and called through UniFFI/JNA), following the
 * ytm-rs workflow: the core owns stream resolution and third-party
 * services; Kotlin keeps the UI, Media3 playback, Room and fallback paths.
 * Every call is best-effort — `null` means "use the existing Kotlin path".
 */
object RustCore {
    private const val TAG = "RustCore"

    @Volatile
    private var initialized = false

    fun init(context: Context, s: AppSettings, resolvedRegion: String) {
        if (initialized) {
            applySettings(s, resolvedRegion)
            return
        }
        runCatching {
            uniffi.rusttube_android_ffi.initCore(
                context.filesDir.absolutePath,
                context.cacheDir.absolutePath,
                proxyUrl(s),
                s.ipv4Only,
                languageOf(s),
                regionOf(s, resolvedRegion),
                s.forceOriginalAudio,
            )
            initialized = true
            Log.i(TAG, "rusttube-core initialized")
        }.onFailure { e -> Log.w(TAG, "core init failed, Kotlin paths only", e) }
    }

    /** Pushes changed settings into the core; cheap no-ops until initialized. */
    fun applySettings(s: AppSettings, resolvedRegion: String) {
        if (!initialized) return
        runCatching {
            uniffi.rusttube_android_ffi.setNetworkConfig(proxyUrl(s), s.ipv4Only)
            uniffi.rusttube_android_ffi.setLocale(languageOf(s), regionOf(s, resolvedRegion))
            uniffi.rusttube_android_ffi.setOriginalAudio(s.forceOriginalAudio)
        }
    }

    fun invalidateStream(videoId: String) {
        if (!initialized) return
        runCatching { uniffi.rusttube_android_ffi.invalidateStream(videoId) }
            .onFailure { e -> Log.w(TAG, "invalidateStream($videoId) failed", e) }
    }

    suspend fun resolveStreams(videoId: String, forceRefresh: Boolean = false): FfiStreamInfo? = withContext(Dispatchers.IO) {
        if (!initialized) return@withContext null
        runCatching {
            if (forceRefresh) uniffi.rusttube_android_ffi.invalidateStream(videoId)
            uniffi.rusttube_android_ffi.resolveStreams(videoId)
        }
            .onFailure { e -> Log.w(TAG, "resolveStreams($videoId) failed", e) }
            .getOrNull()
    }

    suspend fun sponsorSegments(server: String, videoId: String): List<Segment>? = withContext(Dispatchers.IO) {
        if (!initialized) return@withContext null
        runCatching {
            uniffi.rusttube_android_ffi.sponsorSegments(
                videoId,
                server,
                SbCategory.entries.map { it.key },
            ).mapNotNull { seg ->
                val cat = SbCategory.of(seg.category) ?: return@mapNotNull null
                Segment(
                    uuid = seg.uuid,
                    category = cat,
                    startMs = (seg.startSecs * 1000).toLong(),
                    endMs = (seg.endSecs * 1000).toLong(),
                    actionType = seg.action,
                )
            }.sortedBy { it.startMs }
        }.onFailure { e -> Log.w(TAG, "sponsorSegments($videoId) failed", e) }.getOrNull()
    }

    private fun proxyUrl(s: AppSettings): String {
        if (s.proxyType == "none" || s.proxyHost.isBlank() || s.proxyPort <= 0) return ""
        val scheme = if (s.proxyType == "socks") "socks5" else "http"
        return "$scheme://${s.proxyHost}:${s.proxyPort}"
    }

    private fun languageOf(s: AppSettings): String =
        s.contentLanguage.ifBlank { Locale.getDefault().language }.ifBlank { "en" }

    // [resolvedRegion] already folds in device location + locale fallback
    // (see DeviceRegion.resolveRegion); the core just takes the final code.
    private fun regionOf(s: AppSettings, resolvedRegion: String): String =
        s.region.ifBlank { resolvedRegion }.ifBlank { "US" }
}
