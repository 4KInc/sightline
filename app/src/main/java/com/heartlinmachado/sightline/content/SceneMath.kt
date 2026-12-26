package com.heartlinmachado.sightline.content

import com.heartlinmachado.sightline.core.Vec3
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The core uses x = east, y = up, z = north with compass headings (clockwise from north).
 * The renderer uses x = right, y = up, -z = forward with rotations anticlockwise about +y.
 * Mapping north to -z keeps east on the right, so a point maps as (x, y, -z) and a
 * compass heading h becomes a renderer yaw of -h.
 */

fun Vec3.toScene() = Vector3(x.toFloat(), y.toFloat(), (-z).toFloat())

fun Vector3.toCore() = Vec3(x.toDouble(), y.toDouble(), -z.toDouble())

/** Renderer rotation about +y (radians, anticlockwise seen from above). */
fun yawQuat(angle: Double): Quat = Quat(0f, sin(angle / 2).toFloat(), 0f, cos(angle / 2).toFloat())

/** Renderer yaw for a core compass heading. */
fun headingToYaw(heading: Double) = -heading

/** Rotate [v] about +y by [angle] (renderer convention). */
fun rotateY(v: Vector3, angle: Double): Vector3 {
    val c = cos(angle)
    val s = sin(angle)
    return Vector3(
        (v.x * c + v.z * s).toFloat(),
        v.y,
        (-v.x * s + v.z * c).toFloat(),
    )
}

/** Rotate [v] by unit quaternion [q]. */
fun rotate(q: Quat, v: Vector3): Vector3 {
    // v' = v + 2w(u x v) + 2(u x (u x v)), u = (x, y, z)
    val ux = q.x; val uy = q.y; val uz = q.z; val w = q.w
    val cx = uy * v.z - uz * v.y
    val cy = uz * v.x - ux * v.z
    val cz = ux * v.y - uy * v.x
    val ccx = uy * cz - uz * cy
    val ccy = uz * cx - ux * cz
    val ccz = ux * cy - uy * cx
    return Vector3(v.x + 2 * (w * cx + ccx), v.y + 2 * (w * cy + ccy), v.z + 2 * (w * cz + ccz))
}

/** Which way a rotation faces on the ground, as a renderer yaw. */
fun yawOf(q: Quat): Double {
    val f = rotate(q, Vector3(0f, 0f, -1f))
    return atan2(-f.x.toDouble(), -f.z.toDouble())
}

/** Shortest rotation taking +y onto [dir] (used to lay thin boxes along a line). */
fun quatFromUp(dir: Vector3): Quat {
    val len = sqrt(dir.x * dir.x + dir.y * dir.y + dir.z * dir.z)
    if (len < 1e-6f) return Quat.identity()
    val bx = dir.x / len; val by = dir.y / len; val bz = dir.z / len
    // a = (0, 1, 0); axis = a x b, w = 1 + a.b
    var x = bz; var y = 0f; var z = -bx; var w = 1f + by
    if (w < 1e-6f) { x = 1f; y = 0f; z = 0f; w = 0f } // pointing straight down
    val n = sqrt(x * x + y * y + z * z + w * w)
    return Quat(x / n, y / n, z / n, w / n)
}
