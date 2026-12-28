package com.heartlinmachado.sightline.core

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Where the control panel sits in the driver's seat, in the car's frame (x right, y up, z forward):
 * low over the dashboard, in front of the steering wheel and a little right of straight ahead,
 * tilted to face the driver's eye. The same for every story. Everything on it is below the line of sight over the dashboard,
 * so it can only cover what the car already hides (`DashPanelTest`).
 */
data class DashPanel(val centre: Vec3, val width: Double, val height: Double, val tiltRad: Double) {
    /** Unit vectors along the panel's width (to the right) and up its face. */
    val across: Vec3 get() = Vec3(1.0, 0.0, 0.0)
    val up: Vec3 get() = Vec3(0.0, cos(tiltRad), sin(tiltRad))

    /** A point on the panel: [u] and [v] from -1 to 1 across and up. */
    fun at(u: Double, v: Double): Vec3 = centre + across * (u * width / 2) + up * (v * height / 2)
}

/** How wide the panel is over the dashboard, metres (it's scaled down from the table size). */
const val DASH_PANEL_WIDTH_M = 0.17
/** Its nominal height; the real panel can be a little taller, which the tests allow for. */
const val DASH_PANEL_HEIGHT_M = 0.18

fun CabGeometry.dashPanel(): DashPanel {
    // Relative to the eye: a little right of straight ahead, 0.42 m ahead (nearer than the steering
    // wheel, so the wheel can't cover it), its top edge 0.15 m down: under the line of sight over
    // the dashboard even from an eye 5 cm lower.
    val ahead = 0.42
    val topDown = 0.15
    // Tilt the face toward the eye: the top leans away by the angle the eye looks down at it.
    val tilt = atan2(topDown + DASH_PANEL_HEIGHT_M / 2, ahead)
    val rel = Vec3(0.10, -topDown - DASH_PANEL_HEIGHT_M / 2 * cos(tilt), ahead - DASH_PANEL_HEIGHT_M / 2 * sin(tilt))
    return DashPanel(driverEye + rel, DASH_PANEL_WIDTH_M, DASH_PANEL_HEIGHT_M, tilt)
}
