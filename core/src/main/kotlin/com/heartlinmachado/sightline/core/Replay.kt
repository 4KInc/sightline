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
    /** Why the driver couldn't see them, or null when they could (driverSees above the threshold). */
    val hiddenBy: HiddenBy? = null,
    /** Where the car appears to the other road user, degrees left of where they are heading. */
    val otherBearingLeftDeg: Double = 0.0,
)

/** What kept someone out of the driver's sight in one frame. */
sealed interface HiddenBy {
    data object OutsideLookRange : HiddenBy
    data class Part(val kind: BlockerKind) : HiddenBy
    data class StreetObject(val type: StreetObjectType) : HiddenBy
}

data class Replay(
    val scenario: Scenario,
    val frames: List<Frame>,
    val conflict: Conflict,
    /** The replay ends this many seconds before the meeting moment. */
    val stopShortBy: Double = 0.4,
    /** Seconds the car set off later than in the story. */
    val carDelay: Double = 0.0,
) {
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

/** Where the car is along its path [toGo] seconds before the meeting moment. */
sealed interface CarMotion {
    fun sAt(toGo: Double): Double

    class Constant(private val meetS: Double, private val speed: Double) : CarMotion {
        override fun sAt(toGo: Double) = meetS - speed * toGo
    }

    /**
     * Waits at [startS], then pulls away at a steady [accel] so it reaches [meetS] exactly at
     * the meeting moment. Position and speed are continuous; it never rolls backwards.
     */
    class FromStop(private val startS: Double, private val meetS: Double, private val accel: Double) : CarMotion {
        /** Seconds from setting off to the meeting moment. */
        val moveSeconds = kotlin.math.sqrt(2 * (meetS - startS) / accel)
        override fun sAt(toGo: Double): Double {
            val moving = (moveSeconds - toGo).coerceAtLeast(0.0)
            return startS + 0.5 * accel * moving * moving
        }
    }
}

/** The car's motion for this scenario, timed so it reaches [conflict] at the meeting moment. */
fun carMotion(sc: Scenario, conflict: Conflict): CarMotion = when (sc.carStop) {
    CarStop.STOPPED -> CarMotion.FromStop(FourWayStop.stopLineS(sc.cab.length), conflict.carS, sc.setOffAccel)
    CarStop.ROLLED, CarStop.NO_STOP -> CarMotion.Constant(conflict.carS, kmh(sc.yourSpeedKmh))
}

/**
 * Rebuilds the [seconds] leading up to the moment both would have reached the same spot.
 * Stops [stopShortBy] seconds early: it is a near miss, not a crash.
 */
fun buildReplay(
    sc: Scenario,
    seconds: Double = 6.0,
    dt: Double = 0.05,
    stopShortBy: Double = 0.4,
    /** Seconds the car sets off later than in the story (for "what if you'd waited"). */
    carDelay: Double = 0.0,
): Replay? {
    val carPath = FourWayStop.carPath(sc.yourMovement)
    val otherPath = FourWayStop.otherPath(sc.otherApproach)
    val conflict = findConflict(carPath, otherPath) ?: return null
    val motion = carMotion(sc, conflict)
    val vo = kmh(sc.otherSpeedKmh)
    val blockersLocal = sc.cab.taggedBlockers()
    val street = streetBlockers(sc)
    val otherTargetsLocal = sc.other.bodyPoints()
    val carTargetsLocal = sc.cab.bodyPoints()
    val eyeLocal = sc.cab.driverEye + sc.driverLean

    val frames = mutableListOf<Frame>()
    var t = 0.0
    val end = seconds - stopShortBy
    while (t <= end + 1e-9) {
        val toGo = seconds - t
        // Waiting carDelay seconds longer shifts the car's whole timeline later.
        val car = carPath.poseAt(motion.sAt(toGo + carDelay))
        val other = otherPath.poseAt(conflict.otherS - vo * toGo)
        val eye = car.toWorld(eyeLocal)
        val look = driverLook(sc, car, other, eye, blockersLocal, street)
        val otherEye = other.toWorld(Vec3(0.0, sc.other.eyeHeight, 0.0))
        val carPts = carTargetsLocal.map(car::toWorld)
        // Only street objects can come between them and the car (the car can't hide itself).
        val otherSees = visibleFraction(otherEye, carPts, street.map { it.first })
        frames += Frame(
            t = t,
            car = car,
            other = other,
            driverEye = eye,
            driverSees = look.first,
            otherSees = otherSees,
            distance = (other.position - car.position).length,
            bearingLeftDeg = car.bearingLeftDeg(other.position),
            hiddenBy = look.second,
            otherBearingLeftDeg = other.bearingLeftDeg(car.position),
        )
        t += dt
    }
    return Replay(sc, frames, conflict, stopShortBy, carDelay)
}

/**
 * How much of the other road user the driver sees from [eye] (world frame), for live use
 * when the real head position in the headset stands in for the driver's eyes.
 */
fun driverSeesFrom(sc: Scenario, car: Pose, other: Pose, eye: Vec3): Double = driverLookFrom(sc, car, other, eye).first

/** Like [driverSeesFrom], plus what hid them when they're mostly hidden. */
fun driverLookFrom(sc: Scenario, car: Pose, other: Pose, eye: Vec3): Pair<Double, HiddenBy?> =
    driverLook(sc, car, other, eye, sc.cab.taggedBlockers(), streetBlockers(sc))

private fun streetBlockers(sc: Scenario): List<Pair<Quad, HiddenBy>> =
    sc.streetObjects.flatMap { o -> o.quads().map { it to HiddenBy.StreetObject(o.type) } }

/**
 * Share of the other road user the driver sees from [eye], and if that's under the hidden
 * threshold, what hid them: outside the look range, or the nearest blocker on most blocked rays.
 */
private fun driverLook(
    sc: Scenario, car: Pose, other: Pose, eye: Vec3,
    cabLocal: List<Blocker>, street: List<Pair<Quad, HiddenBy>>,
): Pair<Double, HiddenBy?> {
    if (kotlin.math.abs(car.bearingLeftDeg(other.position)) > sc.driverLookLimitDeg) return 0.0 to HiddenBy.OutsideLookRange
    val all = cabLocal.map { b -> b.quad.map(car::toWorld) to (HiddenBy.Part(b.kind) as HiddenBy) } + street
    val pts = sc.other.bodyPoints().map(other::toWorld)
    val hits = pts.map { firstHit(eye, it, all) }
    val seen = hits.count { it == null }.toDouble() / pts.size
    val cause = if (seen < Replay.HIDDEN_BELOW) hits.filterNotNull().groupingBy { it }.eachCount().maxByOrNull { it.value }?.key else null
    return seen to cause
}

/** Directions a seated driver can lean, in the car's frame (x = right, z = forward). */
enum class LeanDirection(val label: String, val local: Vec3) {
    FORWARD("forward", Vec3(0.0, 0.0, 1.0)),
    TOWARD_WINDOW("toward your window", Vec3(-1.0, 0.0, 0.0)),
    TOWARD_MIDDLE("toward the middle of the car", Vec3(1.0, 0.0, 0.0)),
    BACK("back", Vec3(0.0, 0.0, -1.0)),
}

/** The smallest lean, from the usual seat, that would have shown the other road user. */
data class LeanHint(val direction: LeanDirection, val cm: Int)

/**
 * The frame showing at time [t]. Frame times are sums of [Replay.dt], so a frame's own time can
 * land a hair under i * dt; the small allowance keeps that time on frame i, not the one before.
 */
fun Replay.indexAt(t: Double): Int = kotlin.math.floor(t / dt + 1e-6).toInt().coerceIn(0, frames.lastIndex)

/**
 * The moment to stop on and look around the pillar: the middle of the longest stretch the
 * other road user stayed hidden, or null if they never were.
 */
fun Replay.hiddenMomentIndex(threshold: Double = Replay.HIDDEN_BELOW): Int? {
    var bestStart = -1
    var bestLen = 0
    var start = -1
    for ((i, f) in frames.withIndex()) {
        if (f.driverSees < threshold) {
            if (start < 0) start = i
            if (i - start + 1 > bestLen) { bestLen = i - start + 1; bestStart = start }
        } else start = -1
    }
    return if (bestLen == 0) null else bestStart + bestLen / 2
}

/**
 * How far the driver would have had to lean from their usual seat, in whole centimetres,
 * to see at least [threshold] of the other road user at [frame]. Tries each direction a
 * centimetre at a time up to [maxCm]; null if no lean that small would have helped.
 */
fun leanToSee(
    sc: Scenario,
    frame: Frame,
    threshold: Double = Replay.HIDDEN_BELOW,
    maxCm: Int = 40,
): LeanHint? {
    if (frame.driverSees >= threshold) return LeanHint(LeanDirection.FORWARD, 0)
    val seat = frame.car.toLocal(frame.driverEye)
    for (cm in 1..maxCm) {
        for (dir in LeanDirection.entries) {
            val eye = frame.car.toWorld(seat + dir.local * (cm / 100.0))
            if (driverSeesFrom(sc, frame.car, frame.other, eye) >= threshold) return LeanHint(dir, cm)
        }
    }
    return null
}

/** One thing to change about the story and replay. */
enum class Change { AS_TOLD, LEAN, WAIT }

/** How a replay turned out, for comparing the story with one change. */
data class Outcome(
    val secondsHidden: Double,
    /**
     * Seconds before the meeting moment that they came into view and stayed in view,
     * or null if they were still hidden at the end.
     */
    val inViewFor: Double?,
    /** How far short of the crossing point the car still was when they reached it, metres. */
    val carShortByM: Double,
)

fun Replay.outcome(threshold: Double = Replay.HIDDEN_BELOW): Outcome {
    var firstOfLastRun: Frame? = null
    for (f in frames) {
        if (f.driverSees >= threshold) { if (firstOfLastRun == null) firstOfLastRun = f } else firstOfLastRun = null
    }
    val end = frames.last()
    val meetT = end.t + stopShortBy
    // Where the car really was at the meeting moment, from its own motion (not speed x delay).
    val shortBy = conflict.carS - carMotion(scenario, conflict).sAt(carDelay)
    return Outcome(
        secondsHidden = secondsHidden(threshold),
        inViewFor = firstOfLastRun?.let { meetT - it.t },
        carShortByM = shortBy,
    )
}

/**
 * The story replayed with one [change]: leaning by [lean] the whole way (the smallest lean
 * that showed them at the hidden moment), or setting off [waitSeconds] later.
 */
fun replayWith(sc: Scenario, change: Change, lean: LeanHint?, waitSeconds: Double = 1.0): Replay? = when (change) {
    Change.AS_TOLD -> buildReplay(sc)
    Change.LEAN -> lean?.takeIf { it.cm > 0 }?.let { buildReplay(sc.copy(driverLean = it.direction.local * (it.cm / 100.0))) }
    Change.WAIT -> buildReplay(sc, carDelay = waitSeconds)
}
