package com.valortube.android

import com.valortube.android.player.computeVideoHardwareProfile
import com.valortube.android.player.longSideForShortSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoProfileTest {
    @Test fun fourKTvWithQuadCoreGets2160p60() {
        val p = computeVideoHardwareProfile(
            sdkInt = 34,
            isLowRamDevice = false,
            cpuCores = 4,
            maxDisplayShortSidePx = 2160,
            maxHardwareDecodeHeight = 2160,
        )
        assertFalse(p.isLegacyOrLowRam)
        assertEquals(2160, p.autoMaxHeight)
        assertEquals(3840, p.autoMaxLongSide)
        assertEquals(60, p.autoMaxFps)
    }

    @Test fun fourKDisplayCapsAtHardwareDecodeHeight() {
        val p = computeVideoHardwareProfile(
            sdkInt = 34,
            isLowRamDevice = false,
            cpuCores = 4,
            maxDisplayShortSidePx = 2160,
            maxHardwareDecodeHeight = 1080,
        )
        assertFalse(p.isLegacyOrLowRam)
        assertEquals(1080, p.autoMaxHeight)
        assertEquals(1920, p.autoMaxLongSide)
        assertEquals(60, p.autoMaxFps)
    }

    @Test fun tablet1600pGets1440p60() {
        val p = computeVideoHardwareProfile(
            sdkInt = 35,
            isLowRamDevice = false,
            cpuCores = 4,
            maxDisplayShortSidePx = 1600,
            maxHardwareDecodeHeight = 2160,
        )
        assertFalse(p.isLegacyOrLowRam)
        assertEquals(1440, p.autoMaxHeight)
        assertEquals(2560, p.autoMaxLongSide)
        assertEquals(60, p.autoMaxFps)
    }

    @Test fun modern1080pPhoneGets1080p60() {
        val p = computeVideoHardwareProfile(
            sdkInt = 34,
            isLowRamDevice = false,
            cpuCores = 8,
            maxDisplayShortSidePx = 1080,
            maxHardwareDecodeHeight = 2160,
        )
        assertFalse(p.isLegacyOrLowRam)
        assertEquals(1080, p.autoMaxHeight)
        assertEquals(60, p.autoMaxFps)
    }

    @Test fun smallDisplayCapsAt720p60() {
        val p = computeVideoHardwareProfile(
            sdkInt = 34,
            isLowRamDevice = false,
            cpuCores = 8,
            maxDisplayShortSidePx = 720,
            maxHardwareDecodeHeight = 2160,
        )
        assertFalse(p.isLegacyOrLowRam)
        assertEquals(720, p.autoMaxHeight)
        assertEquals(1280, p.autoMaxLongSide)
        assertEquals(60, p.autoMaxFps)
    }

    @Test fun lowRamCapsAt720p30() {
        val p = computeVideoHardwareProfile(
            sdkInt = 34,
            isLowRamDevice = true,
            cpuCores = 8,
            maxDisplayShortSidePx = 2160,
            maxHardwareDecodeHeight = 2160,
        )
        assertTrue(p.isLegacyOrLowRam)
        assertEquals(720, p.autoMaxHeight)
        assertEquals(30, p.autoMaxFps)
    }

    @Test fun oldSdkQuadCoreWithout1080pDecoderIsLegacy() {
        val p = computeVideoHardwareProfile(
            sdkInt = 28,
            isLowRamDevice = false,
            cpuCores = 4,
            maxDisplayShortSidePx = 1080,
            maxHardwareDecodeHeight = 720,
        )
        assertTrue(p.isLegacyOrLowRam)
        assertEquals(720, p.autoMaxHeight)
        assertEquals(30, p.autoMaxFps)
    }

    @Test fun oldSdkWith1080pHwDecoderIsNotLegacy() {
        val p = computeVideoHardwareProfile(
            sdkInt = 28,
            isLowRamDevice = false,
            cpuCores = 4,
            maxDisplayShortSidePx = 1080,
            maxHardwareDecodeHeight = 1080,
        )
        assertFalse(p.isLegacyOrLowRam)
        assertEquals(1080, p.autoMaxHeight)
        assertEquals(60, p.autoMaxFps)
    }

    @Test fun longSideMappingCoversStandardResolutions() {
        assertEquals(256, longSideForShortSide(144))
        assertEquals(426, longSideForShortSide(240))
        assertEquals(640, longSideForShortSide(360))
        assertEquals(854, longSideForShortSide(480))
        assertEquals(1280, longSideForShortSide(720))
        assertEquals(1920, longSideForShortSide(1080))
        assertEquals(2560, longSideForShortSide(1440))
        assertEquals(3840, longSideForShortSide(2160))
    }
}
