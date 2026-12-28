package com.heartlinmachado.sightline.core

import kotlin.math.abs

enum class StreetObjectType(val label: String, val length: Double, val width: Double, val height: Double) {
    NONE("nothing", 0.0, 0.0, 0.0),
    // Sizes are ESTIMATES for a typical vehicle or garden boundary, shown as guesses in the app.
    PARKED_CAR("a parked car", 4.5, 1.8, 1.5),
    PARKED_VAN("a parked van", 5.5, 2.0, 2.4),
    HEDGE_OR_WALL("a hedge or wall", 4.0, 4.0, 1.6),
}

/** Which side of the driver, as they approach the junction. */
enum class Side { LEFT, RIGHT }

/**
 * A box on the ground that blocks views both ways: [centre] on the ground in the core frame,
 * [sizeX] by [sizeZ] metres (east-west by north-south), [height] tall.
 */
data class StreetObject(
    val type: StreetObjectType,
    val side: Side,
    val centre: Vec3,
    val sizeX: Double,
    val sizeZ: Double,
    val height: Double,
    /** How much further from the junction than the usual spot it was moved, metres. */
    val back: Double = 0.0,
) {
    private val hx get() = sizeX / 2
    private val hz get() = sizeZ / 2

    /** The four sides and the top, as flat panels. */
    fun quads(): List<Quad> {
        val x0 = centre.x - hx; val x1 = centre.x + hx
        val z0 = centre.z - hz; val z1 = centre.z + hz
        val h = height
        return listOf(
            Quad(Vec3(x0, 0.0, z0), Vec3(x1, 0.0, z0), Vec3(x1, h, z0), Vec3(x0, h, z0)),
            Quad(Vec3(x0, 0.0, z1), Vec3(x1, 0.0, z1), Vec3(x1, h, z1), Vec3(x0, h, z1)),
            Quad(Vec3(x0, 0.0, z0), Vec3(x0, 0.0, z1), Vec3(x0, h, z1), Vec3(x0, h, z0)),
            Quad(Vec3(x1, 0.0, z0), Vec3(x1, 0.0, z1), Vec3(x1, h, z1), Vec3(x1, h, z0)),
            Quad(Vec3(x0, h, z0), Vec3(x1, h, z0), Vec3(x1, h, z1), Vec3(x0, h, z1)),
        )
    }

    /** True if the ground point [p] is within [margin] of the footprint. */
    fun contains(p: Vec3, margin: Double = 0.0): Boolean =
        abs(p.x - centre.x) <= hx + margin && abs(p.z - centre.z) <= hz + margin

    /** True if the car at [pose] overlaps the footprint (separating-axis test on the two rectangles). */
    fun overlapsCar(pose: Pose, cab: CabGeometry, margin: Double = 0.3): Boolean {
        val l = cab.length / 2 + margin
        val w = cab.halfWidth + margin
        val corners = listOf(Vec3(-w, 0.0, -l), Vec3(w, 0.0, -l), Vec3(w, 0.0, l), Vec3(-w, 0.0, l)).map(pose::toWorld)
        val mine = listOf(
            Vec3(centre.x - hx, 0.0, centre.z - hz), Vec3(centre.x + hx, 0.0, centre.z - hz),
            Vec3(centre.x + hx, 0.0, centre.z + hz), Vec3(centre.x - hx, 0.0, centre.z + hz),
        )
        val axes = listOf(Vec3(1.0, 0.0, 0.0), Vec3(0.0, 0.0, 1.0), pose.forward, pose.right)
        for (a in axes) {
            val p1 = corners.map { it dot a }; val p2 = mine.map { it dot a }
            if (p1.max() < p2.min() || p2.max() < p1.min()) return false
        }
        return true
    }
}

/**
 * Where a street object goes. The rule, fixed before looking at any result: it stands in the
 * corner between the driver and the side the story gives, parked against a kerb (vehicles) or
 * on the corner plot (hedge or wall), and must stay clear of both people's paths for the whole
 * replay. Candidates are tried in order; null if none fits. [back] moves it further from the
 * junction (metres), for the editor.
 */
fun placeStreetObject(type: StreetObjectType, side: Side, replay: Replay, back: Double = 0.0): StreetObject? {
    if (type == StreetObjectType.NONE) return null
    val h = FourWayStop.HALF_ROAD
    val sx = if (side == Side.LEFT) -1.0 else 1.0
    val gap = 1.0 + back // from the junction edge to the near end
    val kerb = 0.2      // from the kerb to the vehicle's side
    val cands = mutableListOf<StreetObject>()
    if (type == StreetObjectType.HEDGE_OR_WALL) {
        val c = h + 0.5 + type.length / 2 + back
        cands += StreetObject(type, side, Vec3(sx * c, 0.0, -c), type.length, type.width, type.height)
    } else {
        val len = type.length; val wid = type.width
        val alongCross = h + gap + len / 2 // centre along a road arm
        val atKerb = h - wid / 2 - kerb    // centre across a road arm
        if (side == Side.LEFT) {
            // On the driver's road at the far kerb, before the junction; then on the left arm's near kerb.
            cands += StreetObject(type, side, Vec3(-atKerb, 0.0, -alongCross), wid, len, type.height)
            cands += StreetObject(type, side, Vec3(-alongCross, 0.0, -atKerb), len, wid, type.height)
        } else {
            // On the right arm at its near kerb; then its far kerb; then the driver's own kerb.
            cands += StreetObject(type, side, Vec3(alongCross, 0.0, -atKerb), len, wid, type.height)
            cands += StreetObject(type, side, Vec3(alongCross, 0.0, atKerb), len, wid, type.height)
            cands += StreetObject(type, side, Vec3(atKerb, 0.0, -alongCross), wid, len, type.height)
        }
    }
    val cab = replay.scenario.cab
    return cands.map { it.copy(back = back) }.firstOrNull { o ->
        replay.frames.none { f -> o.overlapsCar(f.car, cab) || o.contains(f.other.position, margin = 0.4) }
    }
}

/** This scenario with one street object of [type] on [side], placed by the rule above (or none if it can't fit). */
fun Scenario.withStreetObject(type: StreetObjectType, side: Side, back: Double = 0.0): Scenario {
    val bare = copy(streetObjects = emptyList())
    val r = buildReplay(bare) ?: return bare
    return bare.copy(streetObjects = listOfNotNull(placeStreetObject(type, side, r, back)))
}

/** Places the street objects again after the scene changed, keeping their type, side and distance back. */
fun Scenario.replaceStreetObjects(): Scenario {
    val o = streetObjects.firstOrNull() ?: return this
    return withStreetObject(o.type, o.side, o.back)
}
