package com.heartlinmachado.sightline.core

import kotlin.math.abs

enum class StreetPart { ROAD, LINE, KERB, PAVEMENT, GRASS, BUILDING, BUILDING_ALT, TRUNK, CANOPY, SKY }

/** An upright box in the junction frame (x east, z north). [far] pieces are shown only in the seats. */
data class StreetBox(
    val part: StreetPart,
    val x0: Double, val x1: Double,
    val y0: Double, val y1: Double,
    val z0: Double, val z1: Double,
    val far: Boolean,
)

/**
 * Half the size of the square the table view shows: 40 m across, so the junction, the car and
 * the people are big enough to read. Anyone further out is hidden at the table until they enter.
 */
const val STREET_NEAR = 20.0
/** How far the grass on each corner runs at the table. */
const val GRASS_NEAR = 15.0
/** How far the roads, pavements and grass run in the seats. */
const val STREET_FAR = 175.0
/** Nothing near the junction is taller than this, so it can never block a sight line (the lowest point the maths samples is 0.35 m up). */
const val STREET_LOW_MAX = 0.3
/** Anything taller stays where |x| + |z| is more than this, beyond where any replay's sight lines reach. */
const val STREET_TALL_CLEAR = 160.0

/**
 * The street around the junction: dashed centre lines, edge lines, kerbs, pavements and grass
 * near the junction (all low), and, in the seats only, the roads running on with buildings and
 * trees well beyond where any replay's sight lines reach. `StreetLookTest` checks both rules.
 */
fun streetLook(): List<StreetBox> {
    val h = FourWayStop.HALF_ROAD
    val out = mutableListOf<StreetBox>()
    val kerbW = 0.15
    val paveW = 2.5
    val edge = h + kerbW + paveW

    // A piece along one arm, given in "arm" coordinates: [s0, s1] along the arm from the centre,
    // [l0, l1] across it (positive = to the right looking outwards). Split at STREET_NEAR.
    fun arm(dir: Int, part: StreetPart, s0: Double, s1: Double, l0: Double, l1: Double, y1: Double, y0: Double = 0.0) {
        val pieces = when {
            s1 <= STREET_NEAR -> listOf(Triple(s0, s1, false))
            s0 >= STREET_NEAR -> listOf(Triple(s0, s1, true))
            else -> listOf(Triple(s0, STREET_NEAR, false), Triple(STREET_NEAR, s1, true))
        }
        for ((a, b, far) in pieces) {
            // dir 0 north, 1 east, 2 south, 3 west.
            val box = when (dir) {
                0 -> StreetBox(part, l0, l1, y0, y1, a, b, far)
                1 -> StreetBox(part, a, b, y0, y1, -l1, -l0, far)
                2 -> StreetBox(part, -l1, -l0, y0, y1, -b, -a, far)
                else -> StreetBox(part, -b, -a, y0, y1, l0, l1, far)
            }
            out += box
        }
    }

    for (dir in 0..3) {
        // The road keeps going in the seats.
        arm(dir, StreetPart.ROAD, STREET_NEAR, STREET_FAR, -h, h, 0.02)
        // Dashed centre line and solid edge lines, from just outside the junction box.
        var s = h + 1.0
        while (s + 3.0 <= STREET_FAR) { arm(dir, StreetPart.LINE, s, s + 3.0, -0.06, 0.06, 0.025); s += 9.0 }
        for (side in listOf(-1.0, 1.0)) {
            val c = side * (h - 0.3)
            arm(dir, StreetPart.LINE, h + 0.5, STREET_FAR, c - 0.05, c + 0.05, 0.025)
            // Kerb and pavement on each side; on the right they meet the next arm's at the corner.
            val kerb = if (side > 0) h to h + kerbW else -h - kerbW to -h
            val pave = if (side > 0) h + kerbW to edge else -edge to -h - kerbW
            arm(dir, StreetPart.KERB, h, STREET_FAR, kerb.first, kerb.second, 0.15)
            arm(dir, StreetPart.PAVEMENT, h + kerbW, STREET_FAR, pave.first, pave.second, 0.12)
        }
    }
    // Corners, grass and far-off buildings and trees, one quadrant at a time.
    for (sx in listOf(-1.0, 1.0)) for (sz in listOf(-1.0, 1.0)) {
        fun quad(part: StreetPart, a0: Double, a1: Double, b0: Double, b1: Double, y0: Double, y1: Double, far: Boolean) {
            val xs = listOf(sx * a0, sx * a1).sorted()
            val zs = listOf(sz * b0, sz * b1).sorted()
            out += StreetBox(part, xs[0], xs[1], y0, y1, zs[0], zs[1], far)
        }
        quad(StreetPart.KERB, h, h + kerbW, h, h + kerbW, 0.0, 0.15, false)
        quad(StreetPart.PAVEMENT, h + kerbW, edge, h + kerbW, edge, 0.0, 0.12, false)
        // At the table only the grass on the corners shows, so the model doesn't cover the room.
        quad(StreetPart.GRASS, edge, GRASS_NEAR, edge, GRASS_NEAR, 0.0, 0.05, false)
        quad(StreetPart.GRASS, edge, STREET_FAR, GRASS_NEAR, STREET_FAR, 0.0, 0.05, true)
        quad(StreetPart.GRASS, GRASS_NEAR, STREET_FAR, edge, GRASS_NEAR, 0.0, 0.05, true)
        // Buildings lining the far ends of both roads, set back behind the pavement.
        val heights = listOf(9.0, 15.0, 7.0, 12.0)
        var i = 0
        for (s0 in listOf(150.0, 163.0)) {
            val hgt = heights[(i + (if (sx > 0) 1 else 0) + (if (sz > 0) 2 else 0)) % heights.size]
            val part = if (i % 2 == 0) StreetPart.BUILDING else StreetPart.BUILDING_ALT
            quad(part, edge + 6.0, edge + 18.0, s0, s0 + 11.0, 0.0, hgt, true)
            quad(if (part == StreetPart.BUILDING) StreetPart.BUILDING_ALT else StreetPart.BUILDING, s0, s0 + 11.0, edge + 6.0, edge + 18.0, 0.0, hgt + 3.0, true)
            i++
        }
        // A few trees out in the grass.
        for (a in listOf(90.0, 112.0, 134.0)) for (b in listOf(90.0, 112.0, 134.0)) {
            if (a == b && a == 112.0) continue
            quad(StreetPart.TRUNK, a - 0.2, a + 0.2, b - 0.2, b + 0.2, 0.0, 3.2, true)
            quad(StreetPart.CANOPY, a - 2.2, a + 2.2, b - 2.2, b + 2.2, 2.6, 7.0, true)
        }
    }
    return out
}

/** The smallest |x| + |z| anywhere over the box's footprint. */
fun StreetBox.minManhattan(): Double {
    val mx = if (x0 <= 0 && x1 >= 0) 0.0 else minOf(abs(x0), abs(x1))
    val mz = if (z0 <= 0 && z1 >= 0) 0.0 else minOf(abs(z0), abs(z1))
    return mx + mz
}

/** How far out the sky walls stand in the seats. */
const val SKY_AT = 250.0

/**
 * In the seats only: grass from where the street ends out to [SKY_AT], and four sky-coloured walls
 * there, tall enough to fill every window. Without them the room behind the scene shows where the
 * road should carry on. All of it is outside the street and far beyond any sight line (`SkyLookTest`).
 */
fun skyLook(): List<StreetBox> {
    val r = SKY_AT
    val tall = kotlin.math.ceil(kotlin.math.tan(Math.toRadians(40.0)) * r * kotlin.math.sqrt(2.0) / 10) * 10
    return listOf(
        // Grass ring between the street's square and the walls.
        StreetBox(StreetPart.GRASS, -r, r, 0.0, 0.05, STREET_FAR, r, true),
        StreetBox(StreetPart.GRASS, -r, r, 0.0, 0.05, -r, -STREET_FAR, true),
        StreetBox(StreetPart.GRASS, STREET_FAR, r, 0.0, 0.05, -STREET_FAR, STREET_FAR, true),
        StreetBox(StreetPart.GRASS, -r, -STREET_FAR, 0.0, 0.05, -STREET_FAR, STREET_FAR, true),
        // Sky walls.
        StreetBox(StreetPart.SKY, -r - 1, r + 1, 0.0, tall, r, r + 1, true),
        StreetBox(StreetPart.SKY, -r - 1, r + 1, 0.0, tall, -r - 1, -r, true),
        StreetBox(StreetPart.SKY, r, r + 1, 0.0, tall, -r, r, true),
        StreetBox(StreetPart.SKY, -r - 1, -r, 0.0, tall, -r, r, true),
    )
}
