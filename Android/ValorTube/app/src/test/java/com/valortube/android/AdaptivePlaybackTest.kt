package com.valortube.android

import com.valortube.android.player.NetworkSnapshot
import com.valortube.android.player.computeInitialBitrateEstimates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptivePlaybackTest {
    @Test fun fastUnmeteredWifiStartsHighAndMatchesUnknown() {
        val est = computeInitialBitrateEstimates(
            NetworkSnapshot(
                isUnmetered = true,
                isEthernet = false,
                isWifi = true,
                isCellular = false,
                linkDownstreamKbps = 36_692,
            )
        )
        // 36.692 Mbps * 0.75 = 27.519 Mbps
        assertEquals(27_519_000L, est.wifiBps)
        assertEquals(est.wifiBps, est.unknownBps)
    }

    @Test fun slowWifiLinkDoesNotOverEstimate() {
        val est = computeInitialBitrateEstimates(
            NetworkSnapshot(
                isUnmetered = true,
                isEthernet = false,
                isWifi = true,
                isCellular = false,
                linkDownstreamKbps = 3_000,
            )
        )
        // 3.0 Mbps * 0.85 = 2.55 Mbps (must NOT jump to 12 Mbps floor)
        assertEquals(2_550_000L, est.wifiBps)
        assertEquals(est.wifiBps, est.unknownBps)
    }

    @Test fun unknownLinkWifiUsesSensibleHighDefault() {
        val est = computeInitialBitrateEstimates(
            NetworkSnapshot(
                isUnmetered = true,
                isEthernet = false,
                isWifi = true,
                isCellular = false,
                linkDownstreamKbps = 0,
            )
        )
        assertEquals(16_000_000L, est.wifiBps)
        assertEquals(16_000_000L, est.unknownBps)
    }

    @Test fun ethernetUsesHighEstimateAndMatchesUnknown() {
        val est = computeInitialBitrateEstimates(
            NetworkSnapshot(
                isUnmetered = true,
                isEthernet = true,
                isWifi = false,
                isCellular = false,
                linkDownstreamKbps = 100_000,
            )
        )
        assertEquals(50_000_000L, est.ethernetBps)
        assertEquals(est.ethernetBps, est.unknownBps)
    }

    @Test fun meteredWifiAndCellularUseMeteredEstimates() {
        val meteredWifi = computeInitialBitrateEstimates(
            NetworkSnapshot(
                isUnmetered = false,
                isEthernet = false,
                isWifi = true,
                isCellular = false,
                linkDownstreamKbps = 20_000,
            )
        )
        assertEquals(13_000_000L, meteredWifi.wifiBps)
        assertEquals(meteredWifi.wifiBps, meteredWifi.unknownBps)

        val cell = computeInitialBitrateEstimates(
            NetworkSnapshot(
                isUnmetered = false,
                isEthernet = false,
                isWifi = false,
                isCellular = true,
                linkDownstreamKbps = 25_000,
            )
        )
        assertEquals(16_250_000L, cell.fiveGBps)
        assertEquals(16_250_000L, cell.fourGBps)
        assertEquals(cell.fourGBps, cell.unknownBps)
        assertEquals(2_000_000L, cell.threeGBps)
        assertEquals(500_000L, cell.twoGBps)
    }

    @Test fun savedThroughputIsDampedAndClamped() {
        val est = computeInitialBitrateEstimates(
            network = NetworkSnapshot(
                isUnmetered = true,
                isEthernet = false,
                isWifi = true,
                isCellular = false,
                linkDownstreamKbps = 36_692,
            ),
            savedUnmeteredBps = 40_000_000L,
            savedMeteredBps = 10_000_000L,
        )
        assertEquals(34_000_000L, est.wifiBps)
        assertEquals(8_500_000L, est.fourGBps)

        val cappedLow = computeInitialBitrateEstimates(
            network = NetworkSnapshot(
                isUnmetered = true,
                isEthernet = false,
                isWifi = true,
                isCellular = false,
                linkDownstreamKbps = 3_000,
            ),
            savedUnmeteredBps = 40_000_000L,
        )
        assertTrue(cappedLow.wifiBps <= 3_000_000L)
    }
}
