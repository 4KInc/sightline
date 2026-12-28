package com.heartlinmachado.sightline.core

import kotlin.math.abs

/** What the driver ("you") did at the junction. "You" always approach from the south. */
enum class Movement { STRAIGHT, LEFT, RIGHT }

/** Whether the driver stopped at the junction before going. */
enum class CarStop { STOPPED, ROLLED, NO_STOP }

/** Where the other road user came from, relative to the driver. */
enum class OtherApproach { FROM_LEFT, FROM_RIGHT, ONCOMING, SAME_DIRECTION }

/**
 * One near miss at a four-way stop: one car (you) and one other road user going straight.
 * This is the fixed form the AI fills in from a story; everything else is worked out in code.
 */
data class Scenario(
    val yourMovement: Movement = Movement.STRAIGHT,
    val yourSpeedKmh: Double = 36.0,
    val other: RoadUserKind = RoadUserKind.CYCLIST,
    val otherApproach: OtherApproach = OtherApproach.FROM_LEFT,
    val otherSpeedKmh: Double = 15.0,
    /** How far the driver leans, in the car's frame (x right, y up, z forward). */
    val driverLean: Vec3 = Vec3.ZERO,
    /**
     * How far round the driver can look without mirrors (eyes plus a head turn), degrees
     * either side of straight ahead. Anything further back needs a mirror or shoulder check.
     */
    val driverLookLimitDeg: Double = 110.0,
    val cab: CabGeometry = CabGeometry(),
    /** STOPPED: the car waits at the stop line and pulls away. Otherwise it keeps [yourSpeedKmh]. */
    val carStop: CarStop = CarStop.NO_STOP,
    /** How hard a stopped car pulls away, m/s². An estimate (see [DEFAULT_SETOFF_ACCEL]). */
    val setOffAccel: Double = DEFAULT_SETOFF_ACCEL,
    /** Parked vehicles, hedges or walls. They block both people's views. */
    val streetObjects: List<StreetObject> = emptyList(),
)

/**
 * How hard a car pulls away from a stop, m/s². An ESTIMATE: ordinary pull-aways from a stop
 * line are usually quoted at roughly 1 to 2.5 m/s²; this is the middle of that range.
 */
const val DEFAULT_SETOFF_ACCEL = 1.5

/** One lane each way, 3.5 m wide; the junction box spans -3.5..3.5 on both axes. */
object FourWayStop {
    const val LANE = 3.5
    const val HALF_ROAD = LANE
    /** Cyclists and pedestrians keep 0.75 m in from the kerb. */
    const val KERB_GAP = 0.75
    private const val FAR = 80.0
    /** The stop line is painted this far from the junction centre... */
    const val STOP_LINE_CENTRE = HALF_ROAD + 0.2
    /** ...and is this deep, so its back edge, where a stopped car's front bumper waits, is here. */
    const val STOP_LINE_DEPTH = 0.35
    const val STOP_LINE_BACK = STOP_LINE_CENTRE + STOP_LINE_DEPTH / 2

    /** Only the driver's own approach is known to have a stop line: when the story says they stopped or rolled through one. */
    fun driverHasStopLine(stop: CarStop): Boolean = stop != CarStop.NO_STOP

    /** Distance along any car path where the car's centre sits with its front bumper at the stop line. */
    fun stopLineS(carLength: Double): Double = FAR - STOP_LINE_BACK - carLength / 2

    fun carPath(m: Movement): Path {
        val x = LANE / 2
        val approach = StraightPath(Vec3(x, 0.0, -FAR), Vec3(x, 0.0, -HALF_ROAD))
        val turn: List<Path> = when (m) {
            Movement.STRAIGHT -> listOf(StraightPath(Vec3(x, 0.0, -HALF_ROAD), Vec3(x, 0.0, FAR)))
            Movement.LEFT -> {
                val r = HALF_ROAD + x
                listOf(
                    ArcPath(Vec3(-HALF_ROAD, 0.0, -HALF_ROAD), r, 0.0, HALF_PI),
                    StraightPath(Vec3(-HALF_ROAD, 0.0, x), Vec3(-FAR, 0.0, x)),
                )
            }
            Movement.RIGHT -> {
                val r = HALF_ROAD - x
                listOf(
                    ArcPath(Vec3(HALF_ROAD, 0.0, -HALF_ROAD), r, Math.PI, -HALF_PI),
                    StraightPath(Vec3(HALF_ROAD, 0.0, -x), Vec3(FAR, 0.0, -x)),
                )
            }
        }
        return ChainPath(listOf(approach) + turn)
    }

    /** The other road user's straight line, kept near the kerb on their own right. */
    fun otherPath(a: OtherApproach): Path {
        val k = HALF_ROAD - KERB_GAP
        return when (a) {
            OtherApproach.FROM_LEFT -> StraightPath(Vec3(-FAR, 0.0, -k), Vec3(FAR, 0.0, -k))
            OtherApproach.FROM_RIGHT -> StraightPath(Vec3(FAR, 0.0, k), Vec3(-FAR, 0.0, k))
            OtherApproach.ONCOMING -> StraightPath(Vec3(-k, 0.0, FAR), Vec3(-k, 0.0, -FAR))
            OtherApproach.SAME_DIRECTION -> StraightPath(Vec3(k, 0.0, -FAR), Vec3(k, 0.0, FAR))
        }
    }
}

/** Distance along each path where the two meet, or null if their paths never cross. */
data class Conflict(val carS: Double, val otherS: Double, val point: Vec3)

fun findConflict(car: Path, other: Path, step: Double = 0.05): Conflict? {
    // Walk the car path and find where it crosses the other's line.
    val a = other.poseAt(0.0).position
    val b = other.poseAt(other.length).position
    val dir = (b - a) * (1.0 / (b - a).length)
    fun side(p: Vec3): Double = (p - a).let { it.x * dir.z - it.z * dir.x }
    var s = 0.0
    var prev = side(car.poseAt(0.0).position)
    while (s < car.length) {
        val next = s + step
        val cur = side(car.poseAt(next).position)
        if (prev == 0.0 || prev * cur < 0) {
            val t = abs(prev) / (abs(prev) + abs(cur))
            val carS = s + step * t
            val point = car.poseAt(carS).position
            val otherS = (point - a) dot dir
            return Conflict(carS, otherS, point)
        }
        prev = cur
        s = next
    }
    return null
}
