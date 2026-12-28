package com.heartlinmachado.sightline.core

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2

/** Where the two panels go in the driver's seat, in degrees left of straight ahead (negative is right). */
data class SeatPanels(val controlDeg: Double, val storyDeg: Double)

/** Half the length of a bike, plus a little: how far the other person reaches from their centre, metres. */
private const val OTHER_REACH_M = 1.0

/**
 * The other person's bearing from the driver's eye on this frame (degrees left of straight ahead),
 * and how many degrees either side of that they take up.
 */
fun otherBearingFromEye(f: Frame): Pair<Double, Double> {
    val e = f.car.toLocal(f.driverEye)
    val o = f.car.toLocal(f.other.position)
    val dx = o.x - e.x
    val dz = o.z - e.z
    val dist = kotlin.math.sqrt(dx * dx + dz * dz).coerceAtLeast(OTHER_REACH_M)
    return Math.toDegrees(atan2(-dx, dz)) to Math.toDegrees(atan(OTHER_REACH_M / dist))
}

/**
 * The bearings (degrees left of straight ahead) each windscreen pillar covers from the driver's
 * eye in [r], from its leftmost to its rightmost corner, so a panel can stay clear of them.
 */
fun pillarSpans(r: Replay): List<ClosedFloatingPointRange<Double>> {
    val f = r.frames.first()
    val eye = f.car.toLocal(f.driverEye)
    return listOf(r.scenario.cab.leftPillarQuad(), r.scenario.cab.rightPillarQuad()).map { q ->
        val bearings = listOf(q.p0, q.p1, q.p2, q.p3).map { c -> Math.toDegrees(atan2(-(c.x - eye.x), c.z - eye.z)) }
        bearings.min()..bearings.max()
    }
}

/**
 * Puts the control panel where the other person never is on any frame of [r] and clear of both
 * windscreen pillars, with [marginDeg] to spare, picking the spot closest to straight ahead; null
 * when there is none within [maxDeg]. The story panel goes beside it, further out: it is hidden in
 * the driver's seat, so only the control panel needs to be clear.
 */
fun seatPanels(
    r: Replay,
    panelHalfDeg: Double,
    gapDeg: Double = 4.0,
    marginDeg: Double = 4.0,
    minDeg: Double = 15.0,
    maxDeg: Double = 110.0,
): SeatPanels? {
    val spans = r.frames.map { otherBearingFromEye(it) }
    val pillars = pillarSpans(r)
    fun clearOfPillars(center: Double) = pillars.all { p ->
        center + panelHalfDeg + marginDeg < p.start || center - panelHalfDeg - marginDeg > p.endInclusive
    }
    fun clear(center: Double) = clearOfPillars(center) && spans.all { (b, h) -> abs(b - center) > panelHalfDeg + h + marginDeg }
    var a = minDeg
    while (a <= maxDeg) {
        for (side in listOf(-1.0, 1.0)) { // right first when both are clear
            val control = side * a
            val story = side * (a + 2 * panelHalfDeg + gapDeg)
            if (clear(control)) return SeatPanels(control, story)
        }
        a += 1.0
    }
    return null
}
