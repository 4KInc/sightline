package com.heartlinmachado.sightline.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * World frame used by the core: x points east, z points north, y points up, metres.
 * The app converts to the renderer's frame at the edge (see `toRenderer` in the app).
 */
data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Double) = Vec3(x * k, y * k, z * k)
    infix fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length: Double get() = sqrt(this dot this)

    companion object {
        val ZERO = Vec3(0.0, 0.0, 0.0)
    }
}

/**
 * Where something stands on the ground and which way it faces.
 * [yaw] is the compass heading in radians: 0 faces north (+z), PI/2 faces east (+x).
 */
data class Pose(val position: Vec3, val yaw: Double) {
    val forward: Vec3 get() = Vec3(sin(yaw), 0.0, cos(yaw))
    val right: Vec3 get() = Vec3(cos(yaw), 0.0, -sin(yaw))

    /** Local point (x = right, y = up, z = forward) to world. */
    fun toWorld(local: Vec3): Vec3 =
        position + right * local.x + Vec3(0.0, local.y, 0.0) + forward * local.z

    /** World point to local (x = right, y = up, z = forward). */
    fun toLocal(world: Vec3): Vec3 {
        val d = world - position
        return Vec3(d dot right, d.y, d dot forward)
    }

    /** Degrees the point lies to the left of straight ahead (negative = to the right). */
    fun bearingLeftDeg(world: Vec3): Double {
        val l = toLocal(world)
        return Math.toDegrees(atan2(-l.x, l.z))
    }
}

data class Triangle(val a: Vec3, val b: Vec3, val c: Vec3)

/** A flat four-cornered blocker (pillar face, door panel, mirror). Corners go round the edge. */
data class Quad(val p0: Vec3, val p1: Vec3, val p2: Vec3, val p3: Vec3) {
    val triangles: List<Triangle> get() = listOf(Triangle(p0, p1, p2), Triangle(p0, p2, p3))
    fun map(f: (Vec3) -> Vec3) = Quad(f(p0), f(p1), f(p2), f(p3))
}

/**
 * True if the straight segment from [from] to [to] passes through [tri]
 * strictly between its ends (Moller-Trumbore).
 */
fun segmentHitsTriangle(from: Vec3, to: Vec3, tri: Triangle, eps: Double = 1e-9): Boolean =
    segmentHitT(from, to, tri, eps) != null

/** Where along the segment (0..1) it passes through [tri], or null if it doesn't. */
fun segmentHitT(from: Vec3, to: Vec3, tri: Triangle, eps: Double = 1e-9): Double? {
    val dir = to - from
    val e1 = tri.b - tri.a
    val e2 = tri.c - tri.a
    val p = dir cross e2
    val det = e1 dot p
    if (abs(det) < eps) return null
    val inv = 1.0 / det
    val s = from - tri.a
    val u = (s dot p) * inv
    if (u < 0.0 || u > 1.0) return null
    val q = s cross e1
    val v = (dir dot q) * inv
    if (v < 0.0 || u + v > 1.0) return null
    val t = (e2 dot q) * inv
    return if (t > 1e-6 && t < 1.0 - 1e-6) t else null
}

/** The nearest of [blockers] the segment passes through, with its tag, or null if nothing is in the way. */
fun <T> firstHit(from: Vec3, to: Vec3, blockers: List<Pair<Quad, T>>): T? {
    var best = Double.MAX_VALUE
    var tag: T? = null
    for ((q, k) in blockers) for (tri in q.triangles) {
        val t = segmentHitT(from, to, tri) ?: continue
        if (t < best) { best = t; tag = k }
    }
    return tag
}

fun segmentBlocked(from: Vec3, to: Vec3, blockers: List<Quad>): Boolean =
    blockers.any { q -> q.triangles.any { segmentHitsTriangle(from, to, it) } }

/** Share (0..1) of [targets] that can be seen from [eye] past [blockers]. */
fun visibleFraction(eye: Vec3, targets: List<Vec3>, blockers: List<Quad>): Double {
    if (targets.isEmpty()) return 0.0
    val seen = targets.count { !segmentBlocked(eye, it, blockers) }
    return seen.toDouble() / targets.size
}
