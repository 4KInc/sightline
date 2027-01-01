package com.heartlinmachado.sightline.core

import kotlin.math.abs

/** How far a detail piece (window, wheel, light) may stand proud of the maths box, metres. */
const val STREET_DETAIL_PROUD = 0.004

/**
 * The drawn street object, in the core frame. The first piece is the maths box itself, drawn solid,
 * so the drawing covers everything the maths says the object hides: no gap through a window, over a
 * bonnet or underneath. Every other piece is a thin detail on its faces, no more than
 * [STREET_DETAIL_PROUD] outside the box, so it hides next to nothing the maths doesn't.
 * `StreetObjectLookTest` checks both directions.
 */
fun StreetObject.lookBoxes(): List<LookBox> {
    val c = centre
    val h = height
    val out = mutableListOf<LookBox>()
    val bodyPart = if (type == StreetObjectType.HEDGE_OR_WALL) LookPart.HEDGE else LookPart.BODY
    out += LookBox(bodyPart, Vec3(c.x, h / 2, c.z), Vec3(sizeX / 2, h / 2, sizeZ / 2))
    if (type == StreetObjectType.HEDGE_OR_WALL || type == StreetObjectType.NONE) return out

    // A vehicle: its length runs along the longer side, and it faces the junction (parked before it).
    val alongX = sizeX >= sizeZ
    val len = if (alongX) sizeX else sizeZ
    val wid = if (alongX) sizeZ else sizeX
    val fwdSign = if (alongX) (if (c.x < 0) 1.0 else -1.0) else (if (c.z < 0) 1.0 else -1.0)
    val fwd = if (alongX) Vec3(fwdSign, 0.0, 0.0) else Vec3(0.0, 0.0, fwdSign)
    val side = if (alongX) Vec3(0.0, 0.0, 1.0) else Vec3(1.0, 0.0, 0.0)
    val p = STREET_DETAIL_PROUD - 0.001

    /** A thin panel on the face at [faceAxis] (+1 or -1 along [normal]), centred [u] along [along], [y] up. */
    fun panel(part: LookPart, normal: Vec3, faceHalf: Double, along: Vec3, u: Double, halfU: Double, y0: Double, y1: Double) {
        val centreP = Vec3(c.x, (y0 + y1) / 2, c.z) + normal * (faceHalf + p / 2) + along * u
        // Axes: x along the face, y up, z out of the face; keep them right-handed.
        var ax = along
        val ay = Vec3(0.0, 1.0, 0.0)
        var az = ax cross ay
        if ((az dot normal) < 0) { ax = ax * -1.0; az = az * -1.0 }
        out += LookBox(part, centreP, Vec3(halfU, (y1 - y0) / 2, p / 2), ax = ax, ay = ay, az = az)
    }

    val front = len / 2
    val isVan = type == StreetObjectType.PARKED_VAN
    val beltY = if (isVan) 1.25 else 0.92
    val wheelR = if (isVan) 0.36 else 0.32
    val axle = if (isVan) 1.0 else 0.85
    for (s in listOf(-1.0, 1.0)) {
        val n = side * s
        // A dark lower band all along both sides.
        panel(LookPart.BUMPER, n, wid / 2, fwd, 0.0, len / 2 - 0.01, 0.0, 0.32)
        // Windows: on a van only the cab's, on a car the whole glasshouse.
        if (isVan) panel(LookPart.SCREEN, n, wid / 2, fwd, front - 0.85, 0.55, beltY + 0.05, h - 0.35)
        else panel(LookPart.SCREEN, n, wid / 2, fwd, -0.1, len / 2 - 1.05, beltY + 0.04, h - 0.08)
        // Door shut lines.
        for (u in if (isVan) listOf(front - 1.45, front - 0.25, -0.6) else listOf(0.55, -0.55)) {
            panel(LookPart.SEAM, n, wid / 2, fwd, u, 0.006, 0.34, beltY - 0.02)
        }
        // Wheels: flat discs on the sides, turning about the width.
        for (u in listOf(front - axle, -front + axle)) {
            val wc = Vec3(c.x, wheelR, c.z) + n * (wid / 2 + p / 2) + fwd * u
            val ax = n
            val ay = Vec3(0.0, 1.0, 0.0)
            out += LookBox(LookPart.TYRE, wc, Vec3(p / 2, wheelR, wheelR), ax = ax, ay = ay, az = ax cross ay)
            out += LookBox(LookPart.HUB, wc + n * 0.0005, Vec3(p / 2, wheelR * 0.55, wheelR * 0.55), ax = ax, ay = ay, az = ax cross ay)
        }
    }
    // Front: windscreen, headlights, bumper. Back: tail lights, bumper, a shut line.
    panel(LookPart.SCREEN, fwd, len / 2, side, 0.0, wid / 2 - 0.14, beltY + 0.08, h - (if (isVan) 0.25 else 0.35))
    for (s in listOf(-1.0, 1.0)) {
        panel(LookPart.LIGHT, fwd, len / 2, side, s * (wid / 2 - 0.28), 0.16, beltY - 0.35, beltY - 0.22)
        panel(LookPart.TAIL_LIGHT, fwd * -1.0, len / 2, side, s * (wid / 2 - 0.2), 0.1, beltY - 0.3, beltY - 0.1)
    }
    panel(LookPart.BUMPER, fwd, len / 2, side, 0.0, wid / 2 - 0.02, 0.0, 0.4)
    panel(LookPart.BUMPER, fwd * -1.0, len / 2, side, 0.0, wid / 2 - 0.02, 0.0, 0.4)
    if (isVan) panel(LookPart.SEAM, fwd * -1.0, len / 2, side, 0.0, 0.006, 0.42, h - 0.1)
    return out
}

/** The box a street object's pieces must stay inside: the maths box grown by [STREET_DETAIL_PROUD]. */
fun StreetObject.withinLook(point: Vec3, slack: Double = 1e-9): Boolean =
    abs(point.x - centre.x) <= sizeX / 2 + STREET_DETAIL_PROUD + slack &&
        abs(point.z - centre.z) <= sizeZ / 2 + STREET_DETAIL_PROUD + slack &&
        point.y >= -slack && point.y <= height + STREET_DETAIL_PROUD + slack
