package com.heartlinmachado.sightline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VisibilityTest {
    private val cab = CabGeometry()
    private val parked = Pose(Vec3.ZERO, 0.0)

    /** A point straight through the middle of the left pillar, [range] metres away. */
    private fun behindPillar(range: Double, nudgeDeg: Double = 0.0): Vec3 {
        val mid = (cab.leftPillarBottom + cab.leftPillarTop) * 0.5
        var dir = mid - cab.driverEye
        if (nudgeDeg != 0.0) {
            val a = Math.toRadians(nudgeDeg)
            dir = Vec3(dir.x * kotlin.math.cos(a) + dir.z * kotlin.math.sin(a), dir.y,
                -dir.x * kotlin.math.sin(a) + dir.z * kotlin.math.cos(a))
        }
        return cab.driverEye + dir * (range / dir.length)
    }

    @Test fun thePillarHidesWhatIsDirectlyBehindIt() {
        val blockers = cab.blockers().map { q -> q.map(parked::toWorld) }
        assertTrue(segmentBlocked(cab.driverEye, behindPillar(30.0), blockers))
    }

    @Test fun aFewDegreesAsideIsVisible() {
        val blockers = cab.blockers().map { q -> q.map(parked::toWorld) }
        assertFalse(segmentBlocked(cab.driverEye, behindPillar(30.0, nudgeDeg = 12.0), blockers))
        assertFalse(segmentBlocked(cab.driverEye, behindPillar(30.0, nudgeDeg = -12.0), blockers))
    }

    @Test fun cyclistOnACollisionCourseStaysHiddenForSeconds() {
        val r = buildReplay(Scenario())!!
        assertTrue("hidden ${r.longestHiddenStretch()} s", r.longestHiddenStretch() >= 4.0)
    }

    @Test fun leaningForwardBringsThemIntoView() {
        // Leaning 15 cm forward cuts the time hidden behind the pillar from 5.15 s to 0.9 s.
        val asTold = buildReplay(Scenario())!!.secondsHidden()
        val r = buildReplay(Scenario(driverLean = Vec3(0.0, 0.0, 0.15)))!!
        assertEquals(5.15, asTold, 1e-6)
        assertEquals(0.9, r.secondsHidden(), 1e-6)
    }

    @Test fun aDifferentSpeedMovesThemOutFromBehindThePillar() {
        assertEquals(0.0, buildReplay(Scenario(yourSpeedKmh = 50.0))!!.secondsHidden(), 1e-9)
    }

    @Test fun theCyclistCouldSeeTheCarTheWholeTime() {
        val r = buildReplay(Scenario())!!
        assertTrue(r.frames.all { it.otherSees == 1.0 })
    }

    @Test fun somethingDirectlyBehindNeedsAMirror() {
        val sc = Scenario(
            yourMovement = Movement.RIGHT, yourSpeedKmh = 15.0,
            otherApproach = OtherApproach.SAME_DIRECTION, otherSpeedKmh = 20.0,
        )
        val first = buildReplay(sc)!!.frames.first()
        assertTrue(kotlin.math.abs(first.bearingLeftDeg) > 150)
        assertEquals(0.0, first.driverSees, 1e-9)
    }

    @Test fun liveEyeMatchesTheReplay() {
        val sc = Scenario()
        val r = buildReplay(sc)!!
        for (f in r.frames) {
            assertEquals(f.driverSees, driverSeesFrom(sc, f.car, f.other, f.driverEye), 1e-12)
        }
    }
}
