package com.heartlinmachado.sightline.core

import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin

/** What a drawn piece of the car is, so the app can colour it. */
enum class LookPart {
    BODY, INTERIOR, DASHBOARD, DOOR_TRIM, WHEEL_RIM, HEADLINER, TYRE, LIGHT, FRAME, MIRROR_GLASS,
    SEAM, BUMPER, PLATE, TAIL_LIGHT, GRILLE, SEAT, SCREEN, HUB, HEDGE,
}

/**
 * A box in the car's frame: [centre], half sizes along its own axes [ax], [ay], [az] (unit, at
 * right angles, right-handed). [round] is how much the app rounds its edges, metres: a rounded box
 * lies inside the sharp one, so it can only hide less than the box `CarLookTest` checks.
 * [TYRE] and [HUB] pieces are drawn as wheels turning about [ax], inside the box.
 */
data class LookBox(
    val part: LookPart,
    val centre: Vec3,
    val half: Vec3,
    val ax: Vec3 = Vec3(1.0, 0.0, 0.0),
    val ay: Vec3 = Vec3(0.0, 1.0, 0.0),
    val az: Vec3 = Vec3(0.0, 0.0, 1.0),
    val round: Double = 0.0,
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
    fun aligned(part: LookPart, x0: Double, x1: Double, y0: Double, y1: Double, z0: Double, z1: Double, round: Double = 0.0) {
        boxes += LookBox(part, Vec3((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2), Vec3((x1 - x0) / 2, (y1 - y0) / 2, (z1 - z0) / 2), round = round)
    }
    /** The same piece on the left and, mirrored, on the right ([x0] < [x1] <= 0 on the left). */
    fun pair(part: LookPart, x0: Double, x1: Double, y0: Double, y1: Double, z0: Double, z1: Double, round: Double = 0.0) {
        aligned(part, x0, x1, y0, y1, z0, z1, round)
        aligned(part, -x1, -x0, y0, y1, z0, z1, round)
    }
    // Outside: door skins, the rear of the car, the roof.
    aligned(LookPart.BODY, -w, -w + 0.03, floor, b, r, f, round = 0.012)
    aligned(LookPart.BODY, w - 0.03, w, floor, b, r, f, round = 0.012)
    aligned(LookPart.BODY, -w, w, floor, b - 0.03, -hl, r, round = 0.07)
    // The roof lining, framed in the pillars' dark colour along the top of the windscreen and the
    // side windows, so the pillars read as joined to the roof. All of it sits on the maths roof.
    val rail = 0.06
    val header = 0.08
    aligned(LookPart.HEADLINER, -w + rail, w - rail, t, t + 0.02, r, roofFront - header)
    aligned(LookPart.FRAME, -w, w, t, t + 0.02, roofFront - header, roofFront)
    aligned(LookPart.FRAME, -w, -w + rail, t, t + 0.02, r, roofFront - header)
    aligned(LookPart.FRAME, w - rail, w, t, t + 0.02, r, roofFront - header)
    aligned(LookPart.BODY, -w, w, t + 0.02, t + 0.06, r, roofFront, round = 0.018)
    // Inside, all below the window line: seats and floor, dashboard, door cards.
    aligned(LookPart.INTERIOR, -w + 0.03, w - 0.03, floor, seat, r, f - dashDepth)
    aligned(LookPart.DASHBOARD, -w + 0.03, w - 0.03, seat, b - 0.005, f - dashDepth, f, round = 0.02)
    val dashFace = f - dashDepth
    // Seats: front cushions and backrests, a rear bench, all below the window line.
    val seatTop = b - 0.02
    pair(LookPart.SEAT, -0.70, -0.10, seat, seat + 0.08, -0.62, -0.06, round = 0.03)
    pair(LookPart.SEAT, -0.70, -0.10, seat, seatTop, -0.74, -0.62, round = 0.03)
    aligned(LookPart.SEAT, -w + 0.1, w - 0.1, seat, seat + 0.08, -1.00, -0.78, round = 0.03)
    aligned(LookPart.SEAT, -w + 0.1, w - 0.1, seat, seatTop, r, r + 0.10, round = 0.03)
    // Centre console with a gear lever, between the front seats.
    aligned(LookPart.DOOR_TRIM, -0.08, 0.08, seat, seat + 0.14, -0.55, dashFace, round = 0.02)
    aligned(LookPart.FRAME, -0.018, 0.018, seat + 0.14, seat + 0.25, 0.18, 0.22, round = 0.012)
    // Dashboard face: an instrument hood and dials behind the wheel, a centre screen, four air vents.
    aligned(LookPart.FRAME, -0.53, -0.21, b - 0.04, b - 0.006, dashFace - 0.05, dashFace + 0.02, round = 0.015)
    aligned(LookPart.SCREEN, -0.52, -0.22, b - 0.19, b - 0.075, dashFace - 0.006, dashFace)
    aligned(LookPart.SCREEN, -0.07, 0.13, b - 0.21, b - 0.09, dashFace - 0.006, dashFace, round = 0.003)
    for (x in listOf(-0.78, -0.13, 0.05, 0.66)) aligned(LookPart.SEAM, x, x + 0.12, b - 0.065, b - 0.035, dashFace - 0.004, dashFace)
    // Glovebox outline on the passenger side.
    aligned(LookPart.SEAM, 0.30, 0.74, b - 0.24, b - 0.235, dashFace - 0.003, dashFace)
    aligned(LookPart.SEAM, 0.30, 0.74, b - 0.125, b - 0.12, dashFace - 0.003, dashFace)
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
    aligned(LookPart.BODY, -w, w, floor, bonnetTop(hl) - 0.04, f, hl, round = 0.07)
    val pitch = atan(slope)
    val az = Vec3(0.0, -sin(pitch), cos(pitch))
    val ay = Vec3(0.0, cos(pitch), sin(pitch))
    val thick = 0.12
    val topMid = Vec3(0.0, bonnetTop((f + hl) / 2), (f + hl) / 2)
    val bonnetLen = (hl - f) / 2 / cos(pitch)
    boxes += LookBox(LookPart.BODY, topMid - ay * (thick / 2), Vec3(w, thick / 2, bonnetLen), ay = ay, az = az, round = 0.04)
    // Bonnet shut lines: thin and 2 mm proud of the bonnet, which sits 2 cm under the driver's sight line.
    for (x in listOf(-w + 0.07, w - 0.07)) {
        boxes += LookBox(LookPart.SEAM, topMid + Vec3(x, 0.0, 0.0) + ay * 0.001, Vec3(0.004, 0.002, bonnetLen - 0.02), ay = ay, az = az)
    }
    // Nose: headlights, a grille between them, a bumper and a number plate, all under the bonnet line.
    val nose = bonnetTop(hl)
    for (x in listOf(-0.6, 0.6)) aligned(LookPart.LIGHT, x - 0.15, x + 0.15, nose - 0.16, nose - 0.06, hl, hl + 0.02, round = 0.008)
    aligned(LookPart.GRILLE, -0.38, 0.38, nose - 0.17, nose - 0.07, hl, hl + 0.015, round = 0.006)
    aligned(LookPart.BUMPER, -w + 0.02, w - 0.02, floor - 0.03, floor + 0.17, hl - 0.06, hl + 0.03, round = 0.04)
    aligned(LookPart.PLATE, -0.26, 0.26, floor + 0.03, floor + 0.14, hl + 0.03, hl + 0.04)
    // Tail: lights, a boot shut line, a bumper and a number plate.
    pair(LookPart.TAIL_LIGHT, -0.80, -0.52, b - 0.26, b - 0.13, -hl - 0.015, -hl + 0.02, round = 0.015)
    aligned(LookPart.SEAM, -w + 0.08, w - 0.08, b - 0.29, b - 0.284, -hl - 0.0015, -hl + 0.01)
    aligned(LookPart.BUMPER, -w + 0.02, w - 0.02, floor - 0.03, floor + 0.17, -hl - 0.03, -hl + 0.06, round = 0.04)
    aligned(LookPart.PLATE, -0.26, 0.26, floor + 0.22, floor + 0.33, -hl - 0.01, -hl)
    // Doors: shut lines and handles on the outside of the door skins.
    for (z in listOf(f - 0.04, -0.08, r + 0.04)) pair(LookPart.SEAM, -w - 0.0015, -w + 0.01, floor + 0.05, b - 0.02, z - 0.003, z + 0.003)
    for (z in listOf(0.55, -0.45)) pair(LookPart.BUMPER, -w - 0.012, -w, b - 0.15, b - 0.12, z, z + 0.14, round = 0.006)
    // Wheels, under the body: a tyre with a silver hub, turning about the car's width.
    for (x in listOf(-w + 0.12, w - 0.12)) for (z in listOf(-1.45, 1.45)) {
        aligned(LookPart.TYRE, x - 0.1, x + 0.1, 0.0, 0.64, z - 0.32, z + 0.32)
        val out = if (x < 0) -1.0 else 1.0
        aligned(LookPart.HUB, x + out * 0.095 - 0.006, x + out * 0.095 + 0.006, 0.12, 0.52, z - 0.2, z + 0.2)
    }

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
