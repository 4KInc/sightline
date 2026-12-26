package com.heartlinmachado.sightline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class JunctionTest {
    @Test fun leftTurnEndsHeadingWestInTheWestboundLane() {
        val p = FourWayStop.carPath(Movement.LEFT)
        val end = p.poseAt(p.length)
        assertEquals(-PI / 2, end.yaw, 1e-6)
        assertEquals(FourWayStop.LANE / 2, end.position.z, 1e-6)
    }

    @Test fun rightTurnEndsHeadingEast() {
        val p = FourWayStop.carPath(Movement.RIGHT)
        assertEquals(PI / 2, p.poseAt(p.length).yaw, 1e-6)
    }

    @Test fun pathsHaveNoJumps() {
        for (m in Movement.values()) {
            val p = FourWayStop.carPath(m)
            var s = 0.0
            var prev = p.poseAt(0.0).position
            while (s < p.length) {
                s += 0.1
                val cur = p.poseAt(s).position
                assert((cur - prev).length < 0.11) { "$m jumps at s=$s" }
                prev = cur
            }
        }
    }

    @Test fun straightCarAndLeftCyclistMeetInsideTheJunction() {
        val c = findConflict(FourWayStop.carPath(Movement.STRAIGHT), FourWayStop.otherPath(OtherApproach.FROM_LEFT))
        assertNotNull(c)
        assertEquals(FourWayStop.LANE / 2, c!!.point.x, 1e-3)
        assertEquals(-(FourWayStop.HALF_ROAD - FourWayStop.KERB_GAP), c.point.z, 1e-3)
    }

    @Test fun parallelPathsNeverMeet() {
        assertNull(buildReplay(Scenario(otherApproach = OtherApproach.SAME_DIRECTION)))
    }

    @Test fun collisionCourseKeepsTheSameBearing() {
        // Classic "constant bearing": on a collision course the other road user
        // stays at the same angle in your windscreen, so they never seem to move.
        val r = buildReplay(Scenario())!!
        val bearings = r.frames.map { it.bearingLeftDeg }
        assertEquals(0.0, bearings.max() - bearings.min(), 0.05)
        assertEquals(Math.toDegrees(kotlin.math.atan(15.0 / 36.0)), bearings.first(), 0.05)
    }
}
