package com.heartlinmachado.sightline.core

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The drawn car must never hide something the visibility maths says the driver can see. */
class CarLookTest {
    private val cab = CabGeometry()
    private val blockers = cab.blockers()

    /** Does the segment from [a] to [b] pass through [box], shrunk by [shrink] on every side? */
    private fun hits(a: Vec3, b: Vec3, box: LookBox, shrink: Double = 0.003): Boolean {
        val axes = listOf(box.ax, box.ay, box.az)
        val halves = listOf(box.half.x, box.half.y, box.half.z).map { it - shrink }
        if (halves.any { it <= 0 }) return false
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

    @Test fun everyPieceHasASize() {
        for (box in cab.lookBoxes()) assertTrue(box.toString(), box.half.x > 0 && box.half.y > 0 && box.half.z > 0)
    }

    @Test fun roundingFitsInsideEveryPiece() {
        for (box in cab.lookBoxes()) {
            assertTrue(box.toString(), box.round >= 0.0)
            assertTrue(box.toString(), box.round <= minOf(box.half.x, box.half.y, box.half.z) + 1e-9)
        }
    }

    @Test fun theCarHasItsDetail() {
        val parts = cab.lookBoxes().map { it.part }.toSet()
        for (p in listOf(LookPart.SEAT, LookPart.SCREEN, LookPart.SEAM, LookPart.BUMPER, LookPart.PLATE, LookPart.TAIL_LIGHT, LookPart.GRILLE, LookPart.HUB)) {
            assertTrue("$p missing", p in parts)
        }
        assertTrue(cab.lookBoxes().count { it.part == LookPart.TYRE } == 4)
        assertTrue(cab.lookBoxes().count { it.part == LookPart.HUB } == 4)
    }

    @Test fun nothingInsideTheCabRisesAboveTheWindowLine() {
        // Seats, console, dashboard and its dials all stay below the window line, inside the cabin.
        for (box in cab.lookBoxes()) if (box.part in setOf(LookPart.SEAT, LookPart.SCREEN, LookPart.DASHBOARD, LookPart.DOOR_TRIM)) {
            assertTrue(box.toString(), box.centre.y + box.half.y <= cab.beltline)
        }
    }

    @Test fun axesAreRightHanded() {
        for (box in cab.lookBoxes()) {
            val c = box.ax cross box.ay
            assertTrue(box.toString(), (c - box.az).length < 1e-9)
        }
    }

    @Test fun noRayIsHiddenByTheDrawnCarButNotByTheMaths() {
        val boxes = cab.lookBoxes()
        val eyes = listOf(
            cab.driverEye,
            cab.driverEye + Vec3(0.0, -0.05, 0.0),
            cab.driverEye + Vec3(0.0, 0.05, 0.0),
            cab.driverEye + Vec3(0.0, 0.0, 0.05),
            cab.driverEye + Vec3(0.05, 0.0, 0.0),
            cab.driverEye + Vec3(-0.05, 0.0, 0.0),
        )
        var checked = 0
        val bad = mutableListOf<String>()
        for (eye in eyes) for (dist in listOf(2.6, 4.0, 7.0, 15.0, 40.0)) {
            var az = -95.0
            while (az <= 95.0) {
                var el = -40.0
                while (el <= 40.0) {
                    val a = Math.toRadians(az)
                    val e = Math.toRadians(el)
                    // Car frame: x right, z forward; azimuth is degrees left of straight ahead.
                    val dir = Vec3(-sin(a) * cos(e), sin(e), cos(a) * cos(e))
                    val target = eye + dir * dist
                    if (target.y >= 0.0) {
                        checked++
                        val drawn = boxes.firstOrNull { hits(eye, target, it) }
                        if (drawn != null && !segmentBlocked(eye, target, blockers)) {
                            if (bad.size < 5) bad += "eye=$eye az=$az el=$el d=$dist hidden by ${drawn.part} at ${drawn.centre}"
                            else if (bad.size == 5) bad += "..."
                        }
                    }
                    el += 2.0
                }
                az += 2.5
            }
        }
        assertTrue("checked $checked rays\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    /**
     * The mirrors are small, so the ray grid above could step past them. Check them directly: every
     * point on every face of the mirror pieces, seen from each eye, is on a line the maths already
     * blocks.
     */
    @Test fun mirrorPiecesStayInsideTheMathsOutline() {
        val eyes = listOf(Vec3(0.0, 0.0, 0.0), Vec3(0.0, -0.05, 0.0), Vec3(0.0, 0.05, 0.0), Vec3(0.0, 0.0, 0.05), Vec3(0.05, 0.0, 0.0), Vec3(-0.05, 0.0, 0.0))
            .map { cab.driverEye + it }
        val pieces = cab.mirrorBoxes()
        assertTrue("two pieces per mirror", pieces.size == 4)
        val bad = mutableListOf<String>()
        var checked = 0
        for (box in pieces) for (fx in -10..10) for (fy in -10..10) for (fz in listOf(-1.0, 1.0)) {
            // Points over the box's two big faces and, with fz swapped into x or y, its edges.
            for (p in listOf(
                Triple(fx / 10.0, fy / 10.0, fz), Triple(fz, fy / 10.0, fx / 10.0), Triple(fx / 10.0, fz, fy / 10.0),
            )) {
                val at = box.centre + box.ax * (p.first * box.half.x) + box.ay * (p.second * box.half.y) + box.az * (p.third * box.half.z)
                for (eye in eyes) {
                    checked++
                    val far = eye + (at - eye) * (60.0 / (at - eye).length)
                    if (!segmentBlocked(eye, far, blockers) && bad.size < 5) bad += "eye=$eye through ${box.part} at $at reaches the street"
                }
            }
        }
        assertTrue("checked $checked\n" + bad.joinToString("\n"), bad.isEmpty())
    }
}
