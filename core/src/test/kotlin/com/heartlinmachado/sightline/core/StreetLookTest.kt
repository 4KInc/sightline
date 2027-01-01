package com.heartlinmachado.sightline.core

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The drawn street must never block a sight line the maths doesn't know about. */
class StreetLookTest {
    private val pieces = streetLook()

    /** Furthest |x| + |z| any car or road user reaches in any replay, across every movement, approach, kind, stop and speed limit. */
    private val reach: Double by lazy {
        var best = 0.0
        for (m in Movement.entries) for (a in OtherApproach.entries) for (k in RoadUserKind.entries)
            for (cs in listOf(5.0, 36.0, 90.0)) for (os in listOf(2.0, 15.0, 45.0)) for (st in CarStop.entries) {
                val o = if (k == RoadUserKind.PEDESTRIAN) minOf(os, 15.0) else os
                val r = buildReplay(Scenario(yourMovement = m, otherApproach = a, other = k, yourSpeedKmh = cs, otherSpeedKmh = o, carStop = st)) ?: continue
                for (f in r.frames) for (p in listOf(f.car.position, f.other.position)) best = maxOf(best, abs(p.x) + abs(p.z))
            }
        best
    }

    @Test fun tallThingsAreBeyondEverySightLine() {
        assertTrue("reach $reach is past the clear line", reach + 5.0 < STREET_TALL_CLEAR)
        for (p in pieces) if (p.y1 > STREET_LOW_MAX) {
            assertTrue("$p is tall and too close (${p.minManhattan()})", p.minManhattan() > STREET_TALL_CLEAR)
        }
    }

    @Test fun nearPiecesFitTheTableModel() {
        for (p in pieces) if (!p.far) {
            assertTrue(p.toString(), maxOf(abs(p.x0), abs(p.x1), abs(p.z0), abs(p.z1)) <= STREET_NEAR + 1e-9)
            assertTrue("$p is near but tall", p.y1 <= STREET_LOW_MAX)
        }
    }

    @Test fun everyPieceHasASize() {
        for (p in pieces) assertTrue(p.toString(), p.x1 > p.x0 && p.y1 > p.y0 && p.z1 > p.z0)
    }

    @Test fun nothingSitsOnTheRoad() {
        val h = FourWayStop.HALF_ROAD
        for (p in pieces) if (p.part !in setOf(StreetPart.ROAD, StreetPart.LINE)) {
            val onNS = p.x0 < h && p.x1 > -h
            val onEW = p.z0 < h && p.z1 > -h
            assertTrue("$p is on the road", !onNS && !onEW)
        }
    }

    @Test fun buildingDetailSitsOnAWall() {
        val walls = pieces.filter { it.part == StreetPart.BUILDING || it.part == StreetPart.BUILDING_ALT }
        val detail = pieces.filter { it.part in setOf(StreetPart.ROOF, StreetPart.WINDOW, StreetPart.DOOR) }
        assertTrue("too little detail: ${detail.size}", detail.size > walls.size * 10)
        val e = BUILDING_DETAIL_PROUD + 1e-9
        for (p in detail) {
            val w = walls.firstOrNull { w ->
                p.x0 >= w.x0 - e && p.x1 <= w.x1 + e && p.z0 >= w.z0 - e && p.z1 <= w.z1 + e && p.y1 <= w.y1 + e
            }
            assertTrue("$p is not on any building", w != null)
            assertTrue("$p is not far", p.far)
        }
    }

    @Test fun treeCrownsStayOverTheirTrunk() {
        val trunks = pieces.filter { it.part == StreetPart.TRUNK }
        for (c in pieces.filter { it.part == StreetPart.CANOPY }) {
            assertTrue("$c has no trunk", trunks.any { t -> t.x0 >= c.x0 && t.x1 <= c.x1 && t.z0 >= c.z0 && t.z1 <= c.z1 })
        }
    }
}
