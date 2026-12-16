package com.valortube.android.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.BandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter

private const val TAG = "AdaptivePlayback"
private const val PREFS_NAME = "streamtube_bandwidth"
private const val KEY_UNMETERED_BPS = "unmetered_bps"
private const val KEY_METERED_BPS = "metered_bps"
private const val PERSIST_THROTTLE_MS = 15_000L
private const val MIN_SAMPLE_BYTES = 128L * 1024L

internal data class NetworkSnapshot(
    val isUnmetered: Boolean,
    val isEthernet: Boolean,
    val isWifi: Boolean,
    val isCellular: Boolean,
    val linkDownstreamKbps: Int,
)

internal data class InitialBitrateEstimates(
    val ethernetBps: Long,
    val wifiBps: Long,
    val fiveGBps: Long,
    val fourGBps: Long,
    val threeGBps: Long,
    val twoGBps: Long,
    val unknownBps: Long,
)

/** Returns true when the active network is metered (cellular, metered Wi-Fi, hotspot). */
fun isNetworkMetered(context: Context): Boolean {
    val cm = runCatching { context.getSystemService(ConnectivityManager::class.java) }.getOrNull() ?: return false
    val active = runCatching { cm.activeNetwork }.getOrNull() ?: return false
    val caps = runCatching { cm.getNetworkCapabilities(active) }.getOrNull()
    if (caps != null) {
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return false
        return !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
    return runCatching { cm.isActiveNetworkMetered }.getOrDefault(false)
}

internal fun readNetworkSnapshot(context: Context): NetworkSnapshot {
    val cm = runCatching { context.getSystemService(ConnectivityManager::class.java) }.getOrNull()
    val active = runCatching { cm?.activeNetwork }.getOrNull()
    val caps = runCatching { if (active != null) cm?.getNetworkCapabilities(active) else null }.getOrNull()
    if (caps == null) {
        return NetworkSnapshot(
            isUnmetered = true,
            isEthernet = false,
            isWifi = true,
            isCellular = false,
            linkDownstreamKbps = 0,
        )
    }
    val isEthernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    val isCellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    val isUnmetered = isEthernet || caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    val downstreamKbps = caps.linkDownstreamBandwidthKbps.coerceAtLeast(0)
    return NetworkSnapshot(
        isUnmetered = isUnmetered,
        isEthernet = isEthernet,
        isWifi = isWifi,
        isCellular = isCellular,
        linkDownstreamKbps = downstreamKbps,
    )
}

internal fun computeInitialBitrateEstimates(
    network: NetworkSnapshot,
    savedUnmeteredBps: Long = 0L,
    savedMeteredBps: Long = 0L,
): InitialBitrateEstimates {
    fun fromLink(linkKbps: Int, scale: Double, floorBps: Long, ceilBps: Long, defaultBps: Long): Long {
        if (linkKbps <= 0) return defaultBps
        val linkBps = linkKbps.toLong() * 1_000L
        if (linkBps < floorBps) {
            return (linkBps * 0.85).toLong().coerceAtLeast(1_000_000L)
        }
        return (linkBps * scale).toLong().coerceIn(floorBps, ceilBps)
    }

    var savedUnmetered = if (savedUnmeteredBps > 0L) {
        (savedUnmeteredBps * 0.85).toLong().coerceIn(2_000_000L, 50_000_000L)
    } else {
        0L
    }
    if (savedUnmetered > 0L && network.isUnmetered && network.linkDownstreamKbps in 1..4_000) {
        savedUnmetered = minOf(savedUnmetered, network.linkDownstreamKbps.toLong() * 1_000L)
    }
    val savedMetered = if (savedMeteredBps > 0L) {
        (savedMeteredBps * 0.85).toLong().coerceIn(1_500_000L, 35_000_000L)
    } else {
        0L
    }

    val ethernetBps = if (savedUnmetered > 0L) {
        savedUnmetered
    } else {
        fromLink(
            linkKbps = if (network.isEthernet) network.linkDownstreamKbps else 0,
            scale = 0.75,
            floorBps = 12_000_000L,
            ceilBps = 50_000_000L,
            defaultBps = 25_000_000L,
        )
    }

    val wifiBps = if (network.isUnmetered) {
        if (savedUnmetered > 0L) {
            savedUnmetered
        } else {
            fromLink(
                linkKbps = if (network.isWifi) network.linkDownstreamKbps else 0,
                scale = 0.75,
                floorBps = 12_000_000L,
                ceilBps = 40_000_000L,
                defaultBps = 16_000_000L,
            )
        }
    } else {
        if (savedMetered > 0L) {
            savedMetered
        } else {
            fromLink(
                linkKbps = if (network.isWifi) network.linkDownstreamKbps else 0,
                scale = 0.65,
                floorBps = 6_000_000L,
                ceilBps = 20_000_000L,
                defaultBps = 10_000_000L,
            )
        }
    }

    val fiveGBps = if (savedMetered > 0L) {
        savedMetered
    } else {
        fromLink(
            linkKbps = if (network.isCellular) network.linkDownstreamKbps else 0,
            scale = 0.65,
            floorBps = 8_000_000L,
            ceilBps = 30_000_000L,
            defaultBps = 15_000_000L,
        )
    }

    val fourGBps = if (savedMetered > 0L) {
        savedMetered
    } else {
        fromLink(
            linkKbps = if (network.isCellular) network.linkDownstreamKbps else 0,
            scale = 0.65,
            floorBps = 5_000_000L,
            ceilBps = 18_000_000L,
            defaultBps = 8_000_000L,
        )
    }

    val threeGBps = 2_000_000L
    val twoGBps = 500_000L
    val unknownBps = when {
        network.isEthernet -> ethernetBps
        network.isWifi -> wifiBps
        network.isCellular -> fourGBps
        else -> wifiBps
    }

    return InitialBitrateEstimates(
        ethernetBps = ethernetBps,
        wifiBps = wifiBps,
        fiveGBps = fiveGBps,
        fourGBps = fourGBps,
        threeGBps = threeGBps,
        twoGBps = twoGBps,
        unknownBps = unknownBps,
    )
}

/**
 * Shared BandwidthMeter across main playback and Shorts so measured throughput
 * warms up immediately across videos and sessions instead of cold-starting at
 * Media3's conservative 1-4 Mbps defaults.
 */
fun createSharedBandwidthMeter(context: Context): DefaultBandwidthMeter {
    val appCtx = context.applicationContext ?: context
    val prefs = runCatching { appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }.getOrNull()
    val savedUnmetered = prefs?.getLong(KEY_UNMETERED_BPS, 0L) ?: 0L
    val savedMetered = prefs?.getLong(KEY_METERED_BPS, 0L) ?: 0L
    val snapshot = readNetworkSnapshot(appCtx)
    val est = computeInitialBitrateEstimates(snapshot, savedUnmetered, savedMetered)

    Log.i(
        TAG,
        "init bandwidth: wifi=${est.wifiBps / 1_000_000}Mbps eth=${est.ethernetBps / 1_000_000}Mbps " +
            "unknown=${est.unknownBps / 1_000_000}Mbps linkKbps=${snapshot.linkDownstreamKbps} " +
            "unmetered=${snapshot.isUnmetered} saved=($savedUnmetered,$savedMetered)",
    )

    val meter = DefaultBandwidthMeter.Builder(appCtx)
        .setInitialBitrateEstimate(C.NETWORK_TYPE_ETHERNET, est.ethernetBps)
        .setInitialBitrateEstimate(C.NETWORK_TYPE_WIFI, est.wifiBps)
        .setInitialBitrateEstimate(C.NETWORK_TYPE_5G_NSA, est.fiveGBps)
        .setInitialBitrateEstimate(C.NETWORK_TYPE_5G_SA, est.fiveGBps)
        .setInitialBitrateEstimate(C.NETWORK_TYPE_4G, est.fourGBps)
        .setInitialBitrateEstimate(C.NETWORK_TYPE_3G, est.threeGBps)
        .setInitialBitrateEstimate(C.NETWORK_TYPE_2G, est.twoGBps)
        .setInitialBitrateEstimate(C.NETWORK_TYPE_UNKNOWN, est.unknownBps)
        .setInitialBitrateEstimate(C.NETWORK_TYPE_OTHER, est.unknownBps)
        .setSlidingWindowMaxWeight(1200)
        .setResetOnNetworkTypeChange(true)
        .build()

    if (prefs != null) {
        runCatching {
            val handler = Handler(Looper.getMainLooper())
            var lastSavedAt = 0L
            meter.addEventListener(
                handler,
                BandwidthMeter.EventListener { _, bytesTransferred, bitrateEstimate ->
                    if (bytesTransferred < MIN_SAMPLE_BYTES) return@EventListener
                    if (bitrateEstimate !in 200_000L..200_000_000L) return@EventListener
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastSavedAt < PERSIST_THROTTLE_MS) return@EventListener
                    lastSavedAt = now
                    val key = if (isNetworkMetered(appCtx)) KEY_METERED_BPS else KEY_UNMETERED_BPS
                    prefs.edit().putLong(key, bitrateEstimate).apply()
                },
            )
        }
    }
    return meter
}

/**
 * AdaptiveTrackSelection configured for responsive upshifts (2s vs Media3's 10s
 * default), faster replacement of low-res buffered chunks (8s vs 25s), and
 * discarding up to 1080p when switching up on strong connections.
 */
fun createAdaptiveTrackSelector(context: Context, profile: VideoHardwareProfile): DefaultTrackSelector {
    val factory = AdaptiveTrackSelection.Factory(
        2_000,   // minDurationForQualityIncreaseMs
        15_000,  // maxDurationForQualityDecreaseMs
        8_000,   // minDurationToRetainAfterDiscardMs
        1919,    // maxWidthToDiscard
        1079,    // maxHeightToDiscard
        0.80f,   // bandwidthFraction
    )
    return DefaultTrackSelector(context, factory).apply {
        setParameters(
            buildUponParameters()
                .apply { applyAutoQualityConstraints(this, profile) }
                .build()
        )
    }
}

fun applyAutoQualityConstraints(
    builder: DefaultTrackSelector.Parameters.Builder,
    profile: VideoHardwareProfile,
) {
    builder
        .setViewportSize(profile.autoMaxLongSide, profile.autoMaxHeight, true)
        .setMaxVideoSize(profile.autoMaxLongSide, profile.autoMaxLongSide)
        .setMaxVideoFrameRate(profile.autoMaxFps)
        .setForceHighestSupportedBitrate(false)
        .setExceedRendererCapabilitiesIfNecessary(false)
}

fun applyExplicitQualityPreConstraints(
    builder: DefaultTrackSelector.Parameters.Builder,
    targetHeight: Int,
) {
    val maxLong = longSideForShortSide(targetHeight)
    builder
        .setViewportSize(maxLong, targetHeight, true)
        .setMaxVideoSize(maxLong, maxLong)
        .setMaxVideoFrameRate(Int.MAX_VALUE)
        .setForceHighestSupportedBitrate(true)
}

fun clearAllVideoQualityConstraints(builder: DefaultTrackSelector.Parameters.Builder) {
    builder
        .clearViewportSizeConstraints()
        .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
        .setMaxVideoFrameRate(Int.MAX_VALUE)
        .setForceHighestSupportedBitrate(false)
}

fun preferredVideoMimeTypesFor(preferredCodec: String): Array<String> = when (preferredCodec) {
    "av1" -> arrayOf(MimeTypes.VIDEO_AV1, MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_H264)
    "vp9" -> arrayOf(MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_H264)
    "h264" -> arrayOf(MimeTypes.VIDEO_H264)
    else -> emptyArray()
}
