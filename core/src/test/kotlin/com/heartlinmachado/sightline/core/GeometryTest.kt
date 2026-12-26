package com.heartlinmachado.sightline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class GeometryTest {
    private val wall = Quad(
        Vec3(-1.0, 0.0, 5.0), Vec3(1.0, 0.0, 5.0), Vec3(1.0, 2.0, 5.0), Vec3(-1.0, 2.0, 5.0),
    )

    @Test fun segmentThroughWallIsBlocked() {
        assertTrue(segmentBlocked(Vec3(0.0, 1.0, 0.0), Vec3(0.0, 1.0, 10.0), listOf(wall)))
    }

    @Test fun segmentPastTheEdgeIsClear() {
        assertFalse(segmentBlocked(Vec3(0.0, 1.0, 0.0), Vec3(3.0, 1.0, 10.0), listOf(wall)))
    }

    @Test fun segmentThatStopsBeforeTheWallIsClear() {
        assertFalse(segmentBlocked(Vec3(0.0, 1.0, 0.0), Vec3(0.0, 1.0, 4.0), listOf(wall)))
    }

    @Test fun visibleFractionCountsEachPoint() {
        val eye = Vec3(0.0, 1.0, 0.0)
        val pts = listOf(Vec3(0.0, 1.0, 10.0), Vec3(5.0, 1.0, 10.0))
        assertEquals(0.5, visibleFraction(eye, pts, listOf(wall)), 1e-9)
    }

    @Test fun poseRoundTripsAndKnowsLeftFromRight() {
        val facingEast = Pose(Vec3(2.0, 0.0, 3.0), PI / 2)
        val local = Vec3(0.5, 1.2, 4.0)
        val back = facingEast.toLocal(facingEast.toWorld(local))
        assertEquals(local.x, back.x, 1e-9)
        assertEquals(local.y, back.y, 1e-9)
        assertEquals(local.z, back.z, 1e-9)
        // Facing east, north is on your left.
        assertEquals(90.0, facingEast.bearingLeftDeg(Vec3(2.0, 0.0, 10.0)), 1e-9)
    }
}
