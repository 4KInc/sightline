package com.heartlinmachado.sightline.core

/** One moment of the replay. */
data class Frame(
    val t: Double,
    val car: Pose,
    val other: Pose,
    val driverEye: Vec3,
    /** Share of the other road user the driver could see (0 = fully hidden). */
    val driverSees: Double,
    /** Share of the car the other road user could see. */
    val otherSees: Double,
    val distance: Double,
    /** Where the other road user appears to the driver, degrees left of straight ahead. */
    val bearingLeftDeg: Double,
)

data class Replay(val scenario: Scenario, val frames: List<Frame>, val conflict: Conflict) {
    val dt: Double get() = if (frames.size > 1) frames[1].t - frames[0].t else 0.0

    /** Total seconds the other road user was mostly hidden from the driver. */
    fun secondsHidden(threshold: Double = HIDDEN_BELOW): Double =
        frames.count { it.driverSees < threshold } * dt

    /** Longest unbroken stretch, in seconds, that they stayed mostly hidden. */
    fun longestHiddenStretch(threshold: Double = HIDDEN_BELOW): Double {
        var best = 0
        var run = 0
        for (f in frames) {
            run = if (f.driverSees < threshold) run + 1 else 0
            if (run > best) best = run
        }
        return best * dt
    }

    companion object {
        /** Under a quarter of their body visible counts as "hidden". */
        const val HIDDEN_BELOW = 0.25
    }
}

private fun kmh(v: Double) = v / 3.6

/**
 * Rebuilds the [seconds] leading up to the moment both would have reached the same spot.
 * Stops [stopShortBy] seconds early: it is a near miss, not a crash.
 */
fun buildReplay(
    sc: Scenario,
    seconds: Double = 6.0,
    dt: Double = 0.05,
    stopShortBy: Double = 0.4,
): Replay? {
    val carPath = FourWayStop.carPath(sc.yourMovement)
    val otherPath = FourWayStop.otherPath(sc.otherApproach)
    val conflict = findConflict(carPath, otherPath) ?: return null
    val vc = kmh(sc.yourSpeedKmh)
    val vo = kmh(sc.otherSpeedKmh)
    val blockersLocal = sc.cab.blockers()
    val otherTargetsLocal = sc.other.bodyPoints()
    val carTargetsLocal = sc.cab.bodyPoints()
    val eyeLocal = sc.cab.driverEye + sc.driverLean

    val frames = mutableListOf<Frame>()
    var t = 0.0
    val end = seconds - stopShortBy
    while (t <= end + 1e-9) {
        val toGo = seconds - t
        val car = carPath.poseAt(conflict.carS - vc * toGo)
        val other = otherPath.poseAt(conflict.otherS - vo * toGo)
        val eye = car.toWorld(eyeLocal)
        val blockers = blockersLocal.map { q -> q.map(car::toWorld) }
        val otherPts = otherTargetsLocal.map(other::toWorld)
        val inLookRange = kotlin.math.abs(car.bearingLeftDeg(other.position)) <= sc.driverLookLimitDeg
        val driverSees = if (inLookRange) visibleFraction(eye, otherPts, blockers) else 0.0
        val otherEye = other.toWorld(Vec3(0.0, sc.other.eyeHeight, 0.0))
        val carPts = carTargetsLocal.map(car::toWorld)
        // Nothing stands between them in this simple junction, so the other can see the car.
        val otherSees = visibleFraction(otherEye, carPts, emptyList())
        frames += Frame(
            t = t,
            car = car,
            other = other,
            driverEye = eye,
            driverSees = driverSees,
            otherSees = otherSees,
            distance = (other.position - car.position).length,
            bearingLeftDeg = car.bearingLeftDeg(other.position),
        )
        t += dt
    }
    return Replay(sc, frames, conflict)
}

/**
 * How much of the other road user the driver sees from [eye] (world frame), for live use
 * when the real head position in the headset stands in for the driver's eyes.
 */
fun driverSeesFrom(sc: Scenario, car: Pose, other: Pose, eye: Vec3): Double {
    if (kotlin.math.abs(car.bearingLeftDeg(other.position)) > sc.driverLookLimitDeg) return 0.0
    val blockers = sc.cab.blockers().map { q -> q.map(car::toWorld) }
    return visibleFraction(eye, sc.other.bodyPoints().map(other::toWorld), blockers)
}
