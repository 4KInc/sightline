package com.heartlinmachado.sightline.core

/**
 * Cab geometry seen from the driver's seat, in the car's local frame
 * (x = right, y = up, z = forward; origin = centre of the car on the ground).
 *
 * These are ESTIMATES for a generic left-hand-drive family car, not measurements of
 * any real model. The app must say so, and lets the user nudge them.
 */
data class CabGeometry(
    val driverEye: Vec3 = Vec3(-0.37, 1.15, -0.10),
    /** Left A-pillar: bottom and top of its centre line, and its visible width. */
    val leftPillarBottom: Vec3 = Vec3(-0.72, 0.95, 0.95),
    val leftPillarTop: Vec3 = Vec3(-0.62, 1.40, 0.25),
    val pillarWidth: Double = 0.12,
    /** Height of the bottom edge of the side windows and windscreen. */
    val beltline: Double = 0.95,
    val halfWidth: Double = 0.88,
    val frontOfCabin: Double = 0.95,
    val rearOfCabin: Double = -1.10,
    val roofHeight: Double = 1.42,
    val length: Double = 4.6,
) {
    private fun mirrorX(v: Vec3) = Vec3(-v.x, v.y, v.z)

    /** A pillar as a flat strip facing roughly towards the driver. */
    private fun pillar(bottom: Vec3, top: Vec3): Quad {
        // Spread the strip sideways across the line of sight from the driver.
        val mid = (bottom + top) * 0.5
        val toEye = driverEye - mid
        val along = top - bottom
        var side = along cross toEye
        side = side * (pillarWidth / 2 / side.length)
        return Quad(bottom - side, bottom + side, top + side, top - side)
    }

    /** The left pillar as the flat strip the maths uses (the scene draws exactly this). */
    fun leftPillarQuad(): Quad = pillar(leftPillarBottom, leftPillarTop)
    fun rightPillarQuad(): Quad = pillar(mirrorX(leftPillarBottom), mirrorX(leftPillarTop))

    /** Left wing mirror housing, a flat panel; the right one is its mirror image. */
    val leftMirror: Quad = Quad(
        Vec3(-1.05, 0.98, 0.80), Vec3(-0.85, 0.98, 0.85),
        Vec3(-0.85, 1.14, 0.85), Vec3(-1.05, 1.14, 0.80),
    )
    val rightMirror: Quad get() = leftMirror.map(::mirrorX)

    /** Everything in the cab that can hide something from the driver, each tagged with what it is. */
    fun taggedBlockers(): List<Blocker> {
        val w = halfWidth
        val b = beltline
        val f = frontOfCabin
        val r = rearOfCabin
        val t = roofHeight
        return listOf(
            Blocker(leftPillarQuad(), BlockerKind.LEFT_PILLAR),
            Blocker(rightPillarQuad(), BlockerKind.RIGHT_PILLAR),
            // Door panels and dashboard: everything below the window line.
            Blocker(Quad(Vec3(-w, 0.0, r), Vec3(-w, 0.0, f), Vec3(-w, b, f), Vec3(-w, b, r)), BlockerKind.CAR_BODY),
            Blocker(Quad(Vec3(w, 0.0, r), Vec3(w, 0.0, f), Vec3(w, b, f), Vec3(w, b, r)), BlockerKind.CAR_BODY),
            Blocker(Quad(Vec3(-w, 0.0, f), Vec3(w, 0.0, f), Vec3(w, b, f), Vec3(-w, b, f)), BlockerKind.CAR_BODY),
            Blocker(Quad(Vec3(-w, t, r), Vec3(w, t, r), Vec3(w, t, leftPillarTop.z), Vec3(-w, t, leftPillarTop.z)), BlockerKind.CAR_BODY),
            Blocker(leftMirror, BlockerKind.LEFT_MIRROR),
            Blocker(rightMirror, BlockerKind.RIGHT_MIRROR),
        )
    }

    /** The same shapes without tags. */
    fun blockers(): List<Quad> = taggedBlockers().map { it.quad }

    /** Points on the car's outside that someone else could see (corners and roof). */
    fun bodyPoints(): List<Vec3> {
        val hl = length / 2
        val w = halfWidth
        return listOf(
            Vec3(-w, 0.5, hl), Vec3(w, 0.5, hl), Vec3(-w, 0.5, -hl), Vec3(w, 0.5, -hl),
            Vec3(-w, 1.0, 0.0), Vec3(w, 1.0, 0.0), Vec3(0.0, roofHeight, 0.0), Vec3(0.0, 0.8, hl),
        )
    }
}

/** What part of the car (or street) hid someone. */
enum class BlockerKind(val label: String) {
    LEFT_PILLAR("the left windscreen pillar"),
    RIGHT_PILLAR("the right windscreen pillar"),
    LEFT_MIRROR("the left wing mirror"),
    RIGHT_MIRROR("the right wing mirror"),
    CAR_BODY("the car's own body (door, dashboard or roof)"),
    STREET_OBJECT("something on the street"),
}

data class Blocker(val quad: Quad, val kind: BlockerKind)

enum class RoadUserKind(val eyeHeight: Double, val length: Double, val label: String) {
    CYCLIST(1.60, 1.75, "cyclist"),
    PEDESTRIAN(1.60, 0.50, "pedestrian");

    /** Sample points on the body, local frame (x right, y up, z forward). */
    fun bodyPoints(): List<Vec3> {
        val half = length / 2
        val heights = listOf(0.35, 0.85, 1.30, eyeHeight + 0.1)
        val alongs = if (this == CYCLIST) listOf(-half, 0.0, half) else listOf(0.0)
        return heights.flatMap { h -> alongs.map { a -> Vec3(0.0, h, a) } }
    }
}
