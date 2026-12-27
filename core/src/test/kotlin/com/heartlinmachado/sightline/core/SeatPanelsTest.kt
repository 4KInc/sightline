package com.heartlinmachado.sightline.core

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** In the driver's seat the panels must never cover the other person, on any frame. */
class SeatPanelsTest {
    private val half = 12.5

    private fun check(approach: OtherApproach, kind: RoadUserKind = RoadUserKind.CYCLIST, move: Movement = Movement.STRAIGHT): SeatPanels {
        val r = buildReplay(Scenario(yourMovement = move, other = kind, otherApproach = approach, otherSpeedKmh = if (kind == RoadUserKind.PEDESTRIAN) 5.0 else 15.0))!!
        val p = seatPanels(r, panelHalfDeg = half)
        assertNotNull("no clear spot for $approach", p)
        for (f in r.frames) {
            val (b, h) = otherBearingFromEye(f)
            for (c in listOf(p!!.controlDeg, p.storyDeg)) {
                val gap = kotlin.math.abs(b - c) - half - h
                assertTrue("$approach t=${f.t}: panel at $c covers them at $b (gap $gap)", gap > 0)
            }
        }
        return p!!
    }

    @Test fun fromTheLeftThePanelsGoRight() {
        val p = check(OtherApproach.FROM_LEFT)
        assertTrue(p.controlDeg < 0 && p.storyDeg < 0)
    }

    @Test fun fromTheRightThePanelsGoLeft() {
        val p = check(OtherApproach.FROM_RIGHT)
        assertTrue(p.controlDeg > 0 && p.storyDeg > 0)
    }

    @Test fun oncomingIsClear() { check(OtherApproach.ONCOMING, move = Movement.LEFT) }

    @Test fun walkersToo() {
        check(OtherApproach.FROM_LEFT, RoadUserKind.PEDESTRIAN)
        check(OtherApproach.FROM_RIGHT, RoadUserKind.PEDESTRIAN)
    }

    @Test fun turningCarsToo() {
        for (m in Movement.entries) for (a in listOf(OtherApproach.FROM_LEFT, OtherApproach.FROM_RIGHT, OtherApproach.ONCOMING)) {
            val r = buildReplay(Scenario(yourMovement = m, otherApproach = a)) ?: continue
            check(a, move = m)
        }
    }
}
