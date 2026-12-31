package com.heartlinmachado.sightline.content

import org.junit.Assert.assertEquals
import org.junit.Test

class DistanceGainTest {
    @Test fun fullVolumeAtFourMetresAndCloser() {
        for (d in listOf(0f, 0.5f, 2f, 3.99f, 4f)) assertEquals("d=$d", 1f, distanceGain(d), 0f)
    }

    @Test fun oneOverDistanceBeyondFourMetres() {
        assertEquals(0.8f, distanceGain(5f), 1e-6f)
        assertEquals(0.5f, distanceGain(8f), 1e-6f)
        assertEquals(0.2f, distanceGain(20f), 1e-6f)
        assertEquals(0.1f, distanceGain(40f), 1e-6f)
    }

    @Test fun neverBelowTenPercent() {
        for (d in listOf(40.1f, 80f, 250f, 1e6f, Float.POSITIVE_INFINITY)) assertEquals("d=$d", 0.1f, distanceGain(d), 0f)
    }

    @Test fun badDistanceIsFullVolume() {
        assertEquals(1f, distanceGain(-1f), 0f)
    }
}
