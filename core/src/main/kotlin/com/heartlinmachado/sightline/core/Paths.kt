package com.heartlinmachado.sightline.core

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** A route on the ground, measured by distance travelled along it. */
interface Path {
    val length: Double
    fun poseAt(s: Double): Pose
}

class StraightPath(private val start: Vec3, private val end: Vec3) : Path {
    private val d = end - start
    override val length = d.length
    private val yaw = atan2(d.x, d.z)
    override fun poseAt(s: Double): Pose = Pose(start + d * (s / length), yaw)
}

/**
 * Quarter-style arc around [centre]. [startAngle] is measured like a compass on the
 * x/z plane using (x = cos, z = sin); [sweep] is positive anticlockwise seen from above.
 */
class ArcPath(
    private val centre: Vec3,
    private val radius: Double,
    private val startAngle: Double,
    private val sweep: Double,
) : Path {
    override val length = radius * kotlin.math.abs(sweep)
    override fun poseAt(s: Double): Pose {
        val a = startAngle + sweep * (s / length)
        val p = centre + Vec3(radius * cos(a), 0.0, radius * sin(a))
        // Direction of travel is the derivative of position with respect to the angle.
        val sign = if (sweep >= 0) 1.0 else -1.0
        val dx = -sin(a) * sign
        val dz = cos(a) * sign
        return Pose(p, atan2(dx, dz))
    }
}

/** Several paths joined end to end. Before the start and past the end it carries straight on. */
class ChainPath(private val parts: List<Path>) : Path {
    override val length = parts.sumOf { it.length }
    override fun poseAt(s: Double): Pose {
        if (s <= 0) {
            val p = parts.first().poseAt(0.0)
            return Pose(p.position + p.forward * s, p.yaw)
        }
        var rest = s
        for (part in parts) {
            if (rest <= part.length) return part.poseAt(rest)
            rest -= part.length
        }
        val p = parts.last().poseAt(parts.last().length)
        return Pose(p.position + p.forward * rest, p.yaw)
    }
}

internal const val HALF_PI = PI / 2
