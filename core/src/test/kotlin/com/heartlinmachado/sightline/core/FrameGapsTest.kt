package com.heartlinmachado.sightline.core

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameGapsTest {
    @Test fun medianAndP95ByNearestRank() {
        val g = FrameGaps()
        for (ms in (1..100).shuffled()) g.addNanos(ms * 1_000_000L)
        assertEquals(100, g.count)
        assertEquals(50.0, g.percentileMs(50.0), 1e-9)
        assertEquals(95.0, g.percentileMs(95.0), 1e-9)
    }

    @Test fun keepsOnlyTheNewest() {
        val g = FrameGaps(capacity = 10)
        for (ms in 1..20) g.addNanos(ms * 1_000_000L)
        assertEquals(10, g.count)
        assertEquals(11.0, g.percentileMs(0.0), 1e-9)
    }
}
