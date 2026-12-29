package com.heartlinmachado.sightline.core

import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin

/** What a drawn piece of the car is, so the app can colour it. */
enum class LookPart { BODY, INTERIOR, DASHBOARD, DOOR_TRIM, WHEEL_RIM, HEADLINER, TYRE, LIGHT, FRAME, MIRROR_GLASS }

/**
 * A box in the car's frame: [centre], half sizes along its own axes [ax], [ay], [az] (unit, at
 * right angles, right-handed).
 */
data class LookBox(
    val part: LookPart,
    val centre: Vec3,
    val half: Vec3,
    val ax: Vec3 = Vec3(1.0, 0.0, 0.0),
    val ay: Vec3 = Vec3(0.0, 1.0, 0.0),
    val az: Vec3 = Vec3(0.0, 0.0, 1.0),
)

/**
 * How far above the driver's usual eye the bonnet is shaped for, metres. A higher eye sees more
 * steeply over the dashboard edge, so the bonnet must sit lower; this covers sitting up or leaning.
 */
private const val HIGH_EYE_RISE = 0.05
private const val MARGIN = 0.02

/**
 * The drawn car around the pillars (which are drawn from [CabGeometry.taggedBlockers]), and the
 * wing mirrors drawn inside the outline the maths uses ([mirrorBoxes]).
 * Every piece here hides only what the visibility maths already hides: inside the cab everything
 * stays below the window line, the roof sits on the maths roof, and the bonnet slopes down under
 * the line from the driver's eye over the dashboard edge. `CarLookTest` checks this with rays.
 */
fun CabGeometry.lookBoxes(): List<LookBox> {
    val w = halfWidth
    val b = beltline
    val f = frontOfCabin
    val r = rearOfCabin
    val t = roofHeight
    val hl = length / 2
    val floor = 0.25
    val seat = 0.55
    val dashDepth = 0.40
    val roofFront = leftPillarTop.z
    val boxes = mutableListOf<LookBox>()
    fun aligned(part: LookPart, x0: Double, x1: Double, y0: Double, y1: Double, z0: Double, z1: Double) {
        boxes += LookBox(part, Vec3((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2), Vec3((x1 - x0) / 2, (y1 - y0) / 2, (z1 - z0) / 2))
    }
    // Outside: door skins, the rear of the car, the roof.
    aligned(LookPart.BODY, -w, -w + 0.03, floor, b, r, f)
    aligned(LookPart.BODY, w - 0.03, w, floor, b, r, f)
    aligned(LookPart.BODY, -w, w, floor, b - 0.03, -hl, r)
    // The roof lining, framed in the pillars' dark colour along the top of the windscreen and the
    // side windows, so the pillars read as joined to the roof. All of it sits on the maths roof.
    val rail = 0.06
    val header = 0.08
    aligned(LookPart.HEADLINER, -w + rail, w - rail, t, t + 0.02, r, roofFront - header)
    aligned(LookPart.FRAME, -w, w, t, t + 0.02, roofFront - header, roofFront)
    aligned(LookPart.FRAME, -w, -w + rail, t, t + 0.02, r, roofFront - header)
    aligned(LookPart.FRAME, w - rail, w, t, t + 0.02, r, roofFront - header)
    aligned(LookPart.BODY, -w, w, t + 0.02, t + 0.06, r, roofFront)
    // Inside, all below the window line: seats and floor, dashboard, door cards.
    aligned(LookPart.INTERIOR, -w + 0.03, w - 0.03, floor, seat, r, f - dashDepth)
    aligned(LookPart.DASHBOARD, -w + 0.03, w - 0.03, seat, b - 0.005, f - dashDepth, f)
    aligned(LookPart.DOOR_TRIM, -w + 0.03, -w + 0.09, seat, b - 0.005, r, f - dashDepth)
    aligned(LookPart.DOOR_TRIM, w - 0.09, w - 0.03, seat, b - 0.005, r, f - dashDepth)
    // The same dark frame along the bottom of the windscreen and the tops of the doors, where the
    // pillars stand: a hair below the window line, so it hides nothing the maths doesn't.
    aligned(LookPart.FRAME, -w + 0.03, w - 0.03, b - 0.03, b - 0.004, f - 0.08, f)
    aligned(LookPart.FRAME, -w + 0.03, -w + 0.09, b - 0.03, b - 0.004, r, f - 0.08)
    aligned(LookPart.FRAME, w - 0.09, w - 0.03, b - 0.03, b - 0.004, r, f - 0.08)

    // Bonnet: under the line from a slightly high eye over the dashboard edge.
    val eyeY = driverEye.y + HIGH_EYE_RISE
    val slope = (eyeY - b) / (f - driverEye.z)
    fun bonnetTop(z: Double) = b - slope * (z - f) - MARGIN
    aligned(LookPart.BODY, -w, w, floor, bonnetTop(hl) - 0.04, f, hl)
    val pitch = atan(slope)
    val az = Vec3(0.0, -sin(pitch), cos(pitch))
    val ay = Vec3(0.0, cos(pitch), sin(pitch))
    val thick = 0.12
    val topMid = Vec3(0.0, bonnetTop((f + hl) / 2), (f + hl) / 2)
    boxes += LookBox(LookPart.BODY, topMid - ay * (thick / 2), Vec3(w, thick / 2, (hl - f) / 2 / cos(pitch)), ay = ay, az = az)
    // Headlights on the nose, under the bonnet line.
    for (x in listOf(-0.6, 0.6)) aligned(LookPart.LIGHT, x - 0.15, x + 0.15, bonnetTop(hl) - 0.16, bonnetTop(hl) - 0.06, hl, hl + 0.02)
    // Wheels, under the body.
    for (x in listOf(-w + 0.12, w - 0.12)) for (z in listOf(-1.45, 1.45)) aligned(LookPart.TYRE, x - 0.1, x + 0.1, 0.0, 0.64, z - 0.32, z + 0.32)

    // Steering wheel: a ring in front of the driver, tilted towards them, its top below the window line.
    val radius = 0.18
    val tilt = Math.toRadians(25.0)
    val n = Vec3(0.0, sin(tilt), -cos(tilt)) // faces the driver
    val u = Vec3(1.0, 0.0, 0.0)
    val v = Vec3(0.0, cos(tilt), sin(tilt))
    val topClear = b - 0.03
    val c = Vec3(driverEye.x, topClear - radius * cos(tilt), f - 0.55)
    val segs = 10
    val segLen = 2 * radius * sin(Math.PI / segs)
    for (i in 0 until segs) {
        val a = 2 * Math.PI * i / segs
        val p = c + (u * cos(a) + v * sin(a)) * (radius * cos(Math.PI / segs))
        val tangent = u * -sin(a) + v * cos(a)
        boxes += LookBox(LookPart.WHEEL_RIM, p, Vec3(0.015, 0.015, segLen / 2 + 0.01), ax = n cross tangent, ay = n, az = tangent)
    }
    boxes += LookBox(LookPart.WHEEL_RIM, c, Vec3(0.05, 0.03, 0.05), ax = u, ay = n, az = u cross n)
    boxes += mirrorBoxes()
    return boxes
}

/** How far in from the maths outline the dark edge and the glass stop, and how deep each is, metres. */
private const val MIRROR_EDGE_INSET = 0.008
private const val MIRROR_EDGE_DEPTH = 0.005
private const val MIRROR_GLASS_INSET = 0.018
private const val MIRROR_GLASS_DEPTH = 0.002

/**
 * Each wing mirror as a lighter glass face inside a thin dark edge. The edge is a shallow housing
 * just behind the maths panel and a little inside it; the glass sits on the panel's face toward the
 * driver, further inside. Seen from the driver both stay within the panel the maths uses, so they
 * hide nothing new (`CarLookTest`).
 */
fun CabGeometry.mirrorBoxes(): List<LookBox> = listOf(leftMirror, rightMirror).flatMap { q ->
    val centre = (q.p0 + q.p1 + q.p2 + q.p3) * 0.25
    val across = q.p1 - q.p0
    val upEdge = q.p3 - q.p0
    val ax = across * (1.0 / across.length)
    val ayRaw = upEdge - ax * (upEdge dot ax)
    val ay = ayRaw * (1.0 / ayRaw.length)
    // Back is away from the driver; keep the axes right-handed.
    var az = ax cross ay
    var x = ax
    if ((az dot (driverEye - centre)) > 0) { az = az * -1.0; x = ax * -1.0 }
    val halfW = across.length / 2
    val halfH = ayRaw.length / 2
    listOf(
        LookBox(LookPart.FRAME, centre + az * (MIRROR_EDGE_DEPTH / 2),
            Vec3(halfW - MIRROR_EDGE_INSET, halfH - MIRROR_EDGE_INSET, MIRROR_EDGE_DEPTH / 2), ax = x, ay = ay, az = az),
        LookBox(LookPart.MIRROR_GLASS, centre - az * (MIRROR_GLASS_DEPTH / 2),
            Vec3(halfW - MIRROR_GLASS_INSET, halfH - MIRROR_GLASS_INSET, MIRROR_GLASS_DEPTH / 2), ax = x, ay = ay, az = az),
    )
}
