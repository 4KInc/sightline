package com.heartlinmachado.sightline.core

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The driver's-seat panel must never cover the road or a person, and must be readable. */
class DashPanelTest {
    private val cab = CabGeometry()
    private val panel = cab.dashPanel()
    private val eyes = listOf(
        Vec3(0.0, 0.0, 0.0), Vec3(0.0, 0.05, 0.0), Vec3(0.0, -0.05, 0.0),
        Vec3(0.0, 0.0, 0.05), Vec3(0.05, 0.0, 0.0), Vec3(-0.05, 0.0, 0.0), Vec3(0.08, 0.0, 0.0),
    ).map { cab.driverEye + it }
    /** Points over the panel, with its edges pushed out by 3 cm in case the real panel is a bit bigger. */
    private val points = (-4..4).flatMap { i -> (-4..4).map { j -> i / 4.0 * 1.25 to j / 4.0 * 1.25 } }.map { (u, v) -> panel.at(u, v) }

    @Test fun everythingBehindThePanelIsAlreadyHiddenByTheCar() {
        for (eye in eyes) for (p in points) {
            val d = p - eye
            // Follow the ray 60 m, or to the ground if it gets there first. Ground under the car is
            // the car's floor (the maths has no floor, as nothing it checks is under the car).
            val toGround = if (d.y < 0) eye.y / -d.y else Double.MAX_VALUE
            val far = eye + d * minOf(60.0 / d.length, toGround)
            val underCar = abs(far.x) <= cab.halfWidth && far.z in cab.rearOfCabin..cab.frontOfCabin && far.y < 1e-6
            assertTrue("eye $eye through $p reaches the street at $far", underCar || segmentBlocked(eye, far, cab.blockers()))
        }
    }

    @Test fun itSitsBelowTheWindowLineInView() {
        // From the usual eye, the panel's top edge is lower than the top of the dashboard straight ahead.
        val eye = cab.driverEye
        val dashDown = (eye.y - cab.beltline) / (cab.frontOfCabin - eye.z)
        for (u in listOf(-1.0, 0.0, 1.0)) {
            val top = panel.at(u, 1.0) - eye
            val topDown = -top.y / kotlin.math.sqrt(top.x * top.x + top.z * top.z)
            assertTrue("top at $u looks down $topDown, dashboard edge $dashDown", topDown > dashDown)
        }
    }

    @Test fun nothingDrawnInTheCarCoversIt() {
        val boxes = cab.lookBoxes()
        for (p in points) for (b in boxes) {
            assertTrue("${b.part} at ${b.centre} is between the eye and $p", !hits(cab.driverEye, p, b))
        }
    }

    @Test fun itIsInViewWithoutTurningTheHead() {
        val rel = panel.centre - cab.driverEye
        val right = Math.toDegrees(kotlin.math.atan2(rel.x, rel.z))
        val down = Math.toDegrees(kotlin.math.atan2(-rel.y, kotlin.math.sqrt(rel.x * rel.x + rel.z * rel.z)))
        assertTrue("$right degrees right", right in 0.0..20.0)
        assertTrue("$down degrees down", down in 10.0..35.0)
    }

    /** Does the segment from [a] to [b] pass through [box]? */
    private fun hits(a: Vec3, b: Vec3, box: LookBox): Boolean {
        val axes = listOf(box.ax, box.ay, box.az)
        val halves = listOf(box.half.x, box.half.y, box.half.z)
        var t0 = 0.0
        var t1 = 1.0
        val d = b - a
        val rel = a - box.centre
        for (i in 0..2) {
            val o = rel dot axes[i]
            val v = d dot axes[i]
            if (abs(v) < 1e-12) { if (abs(o) > halves[i]) return false } else {
                var lo = (-halves[i] - o) / v
                var hi = (halves[i] - o) / v
                if (lo > hi) { val s = lo; lo = hi; hi = s }
                t0 = maxOf(t0, lo); t1 = minOf(t1, hi)
                if (t0 > t1) return false
            }
        }
        return true
    }
}
