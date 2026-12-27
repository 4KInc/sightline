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
}
