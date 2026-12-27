package com.heartlinmachado.sightline.relay

import org.junit.Test
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull

class LimitsTest {
    @Test fun perMinuteCapPerCallerThenRecovers() {
        var now = 1_000_000L
        val l = Limits(daily = 100, perMinute = 2) { now }
        assertNull(l.check("a")); assertNull(l.check("a"))
        assertNotNull(l.check("a"))
        assertNull(l.check("b"))
        now += 60_000L
        assertNull(l.check("a"))
    }

    @Test fun dailyCapAcrossCallersResetsNextDay() {
        var now = 0L
        val l = Limits(daily = 3, perMinute = 10) { now }
        assertNull(l.check("a")); assertNull(l.check("b")); assertNull(l.check("c"))
        assertNotNull(l.check("d"))
        now += 86_400_000L
        assertNull(l.check("d"))
    }
}
