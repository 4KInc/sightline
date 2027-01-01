package com.heartlinmachado.sightline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Both directions for the drawn street objects: the drawing covers everything the maths says the
 * object hides, and hides next to nothing more.
 */
class StreetObjectLookTest {
    private val objects = listOf(
        StreetObject(StreetObjectType.PARKED_VAN, Side.LEFT, Vec3(-7.0, 0.0, -3.5), 5.5, 2.0, 2.4),
        StreetObject(StreetObjectType.PARKED_VAN, Side.RIGHT, Vec3(3.5, 0.0, 8.0), 2.0, 5.5, 2.4),
        StreetObject(StreetObjectType.PARKED_CAR, Side.LEFT, Vec3(-3.5, 0.0, -9.0), 1.8, 4.5, 1.5),
        StreetObject(StreetObjectType.PARKED_CAR, Side.RIGHT, Vec3(8.0, 0.0, 3.5), 4.5, 1.8, 1.5),
        StreetObject(StreetObjectType.HEDGE_OR_WALL, Side.LEFT, Vec3(-8.0, 0.0, -8.0), 4.0, 4.0, 1.6),
    )

    private fun corners(b: LookBox): List<Vec3> {
        val out = mutableListOf<Vec3>()
        for (sx in listOf(-1.0, 1.0)) for (sy in listOf(-1.0, 1.0)) for (sz in listOf(-1.0, 1.0)) {
            out += b.centre + b.ax * (sx * b.half.x) + b.ay * (sy * b.half.y) + b.az * (sz * b.half.z)
        }
        return out
    }

    /** Does the segment from [a] to [b] pass through [box] grown by [grow] on every side? */
    private fun hits(a: Vec3, b: Vec3, box: LookBox, grow: Double = 1e-6): Boolean {
        val axes = listOf(box.ax, box.ay, box.az)
        val halves = listOf(box.half.x, box.half.y, box.half.z).map { it + grow }
        var t0 = 0.0
        var t1 = 1.0
        val d = b - a
        val rel = a - box.centre
        for (i in 0..2) {
            val o = rel dot axes[i]
            val v = d dot axes[i]
            val h = halves[i]
            if (abs(v) < 1e-12) {
                if (abs(o) > h) return false
            } else {
                var lo = (-h - o) / v
                var hi = (h - o) / v
                if (lo > hi) { val s = lo; lo = hi; hi = s }
                t0 = maxOf(t0, lo)
                t1 = minOf(t1, hi)
                if (t0 > t1) return false
            }
        }
        return true
    }

    @Test fun theFirstPieceIsTheMathsBoxDrawnSolid() {
        for (o in objects) {
            val b = o.lookBoxes().first()
            assertEquals(o.centre.x, b.centre.x, 1e-12)
            assertEquals(o.centre.z, b.centre.z, 1e-12)
            assertEquals(o.height / 2, b.centre.y, 1e-12)
            assertEquals(Vec3(o.sizeX / 2, o.height / 2, o.sizeZ / 2), b.half)
        }
    }

    @Test fun everyPieceStaysWithinAFewMillimetresOfTheMathsBox() {
        for (o in objects) for (b in o.lookBoxes()) for (p in corners(b)) assertTrue("$o $b $p", o.withinLook(p))
    }

    @Test fun piecesHaveSizesAndRightHandedAxes() {
        for (o in objects) for (b in o.lookBoxes()) {
            assertTrue(b.toString(), b.half.x > 0 && b.half.y > 0 && b.half.z > 0)
            assertTrue(b.toString(), ((b.ax cross b.ay) - b.az).length < 1e-9)
        }
    }

    @Test fun vehiclesHaveTheirDetailAndTheHedgeIsOnePiece() {
        for (o in objects) {
            val parts = o.lookBoxes().map { it.part }
            if (o.type == StreetObjectType.HEDGE_OR_WALL) assertEquals(listOf(LookPart.HEDGE), parts)
            else {
                assertEquals(4, parts.count { it == LookPart.TYRE })
                for (p in listOf(LookPart.SCREEN, LookPart.LIGHT, LookPart.TAIL_LIGHT, LookPart.BUMPER)) assertTrue("$o $p", p in parts)
            }
        }
    }

    @Test fun whateverTheMathsSaysItHidesTheDrawingCoversToo() {
        // Eyes all round at a driver's and a cyclist's height, looking at points all through the box
        // and at the ground beyond it: any line the maths blocks must also pass through a drawn piece.
        var blocked = 0
        val bad = mutableListOf<String>()
        for (o in objects) {
            val pieces = o.lookBoxes()
            for (deg in 0 until 360 step 15) for (dist in listOf(6.0, 14.0)) for (eyeY in listOf(1.15, 1.5)) {
                val a = Math.toRadians(deg.toDouble())
                val eye = Vec3(o.centre.x + dist * cos(a), eyeY, o.centre.z + dist * sin(a))
                for (fx in -4..4) for (fy in 0..4) for (fz in -4..4) {
                    val inside = Vec3(o.centre.x + fx / 4.5 * o.sizeX / 2, fy / 4.5 * o.height + 0.01, o.centre.z + fz / 4.5 * o.sizeZ / 2)
                    val target = eye + (inside - eye) * 2.0
                    val end = if (target.y < 0) eye + (target - eye) * (eye.y / (eye.y - target.y)) else target
                    if (!segmentBlocked(eye, end, o.quads())) continue
                    blocked++
                    if (pieces.none { hits(eye, end, it) } && bad.size < 5) bad += "$o eye=$eye to $end"
                }
            }
        }
        assertTrue("only $blocked blocked lines", blocked > 10000)
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
}
