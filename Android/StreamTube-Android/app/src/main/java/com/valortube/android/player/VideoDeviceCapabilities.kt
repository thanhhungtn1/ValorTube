package com.valortube.android.player

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecList
import android.os.Build
import android.view.Display

/**
 * Hardware profile for automatic quality, adapted from ytm-rs's
 * VideoDeviceCapabilities: low-RAM / pre-Android-10 devices without
 * capable hardware decoders cap auto quality at 720p30; modern phones,
 * tablets, car boxes, and 4K TVs scale up to the physical display and
 * hardware decoder ceiling (up to 2160p60). Explicit user quality choices
 * are never capped.
 */
data class VideoHardwareProfile(
    val isLegacyOrLowRam: Boolean,
    val autoMaxHeight: Int,
    val autoMaxFps: Int,
) {
    val autoMaxLongSide: Int get() = longSideForShortSide(autoMaxHeight)
}

internal fun longSideForShortSide(shortSide: Int): Int = when (shortSide) {
    2160 -> 3840
    1440 -> 2560
    1080 -> 1920
    720 -> 1280
    480 -> 854
    360 -> 640
    240 -> 426
    144 -> 256
    else -> (shortSide.coerceAtLeast(144) * 16 + 8) / 9
}

internal fun computeVideoHardwareProfile(
    sdkInt: Int,
    isLowRamDevice: Boolean,
    cpuCores: Int,
    maxDisplayShortSidePx: Int,
    maxHardwareDecodeHeight: Int? = null,
): VideoHardwareProfile {
    val legacy = isLowRamDevice || (sdkInt < 29 && cpuCores <= 4 && (maxHardwareDecodeHeight ?: 720) <= 720)
    if (legacy) {
        return VideoHardwareProfile(
            isLegacyOrLowRam = true,
            autoMaxHeight = 720,
            autoMaxFps = 30,
        )
    }
    val displayTier = when {
        maxDisplayShortSidePx <= 0 -> 1080
        maxDisplayShortSidePx <= 720 -> 720
        maxDisplayShortSidePx < 1440 -> 1080
        maxDisplayShortSidePx < 2160 -> 1440
        else -> 2160
    }
    val maxHeight = if (maxHardwareDecodeHeight != null && maxHardwareDecodeHeight > 0) {
        minOf(displayTier, maxHardwareDecodeHeight).coerceAtLeast(720)
    } else {
        displayTier
    }
    return VideoHardwareProfile(
        isLegacyOrLowRam = false,
        autoMaxHeight = maxHeight,
        autoMaxFps = 60,
    )
}

internal fun detectMaxHardwareDecodeHeight(): Int? = runCatching {
    val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
    var best = 0
    for (info in codecs) {
        if (info.isEncoder) continue
        val isHardware = if (Build.VERSION.SDK_INT >= 29) {
            info.isHardwareAccelerated && !info.isSoftwareOnly
        } else {
            val name = info.name
            !name.startsWith("OMX.google.", ignoreCase = true) &&
                !name.startsWith("c2.android.", ignoreCase = true)
        }
        if (!isHardware) continue
        for (mime in info.supportedTypes) {
            val tiers = when {
                mime.equals("video/x-vnd.on2.vp9", ignoreCase = true) ||
                    mime.equals("video/av01", ignoreCase = true) ||
                    mime.equals("video/hevc", ignoreCase = true) ->
                    listOf(2160 to 3840, 1440 to 2560, 1080 to 1920, 720 to 1280)
                mime.equals("video/avc", ignoreCase = true) ->
                    listOf(1080 to 1920, 720 to 1280)
                else -> emptyList()
            }
            if (tiers.isEmpty()) continue
            val vc = runCatching { info.getCapabilitiesForType(mime).videoCapabilities }.getOrNull() ?: continue
            for ((h, w) in tiers) {
                if (h <= best) break
                if (vc.isSizeSupported(w, h)) {
                    best = h
                    break
                }
            }
        }
    }
    best.takeIf { it > 0 }
}.getOrNull()

private fun detectPhysicalShortSidePx(context: Context): Int {
    val mode = runCatching {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        dm?.getDisplay(Display.DEFAULT_DISPLAY)?.mode
    }.getOrNull()
    if (mode != null && mode.physicalWidth > 0 && mode.physicalHeight > 0) {
        return minOf(mode.physicalWidth, mode.physicalHeight)
    }
    val metrics = context.resources.displayMetrics
    return minOf(metrics.widthPixels, metrics.heightPixels)
}

fun detectVideoHardwareProfile(context: Context): VideoHardwareProfile {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val isLowRam = am?.isLowRamDevice ?: false
    val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    val shortSide = detectPhysicalShortSidePx(context)
    val hwDecodeHeight = detectMaxHardwareDecodeHeight()
    return computeVideoHardwareProfile(
        sdkInt = Build.VERSION.SDK_INT,
        isLowRamDevice = isLowRam,
        cpuCores = cores,
        maxDisplayShortSidePx = shortSide,
        maxHardwareDecodeHeight = hwDecodeHeight,
    )
}
