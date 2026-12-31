package com.heartlinmachado.sightline.content

import android.util.Log
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.SemanticLabelType
import com.pico.spatial.sense.base.TrackingState
import com.pico.spatial.sense.plane.PlaneAnchor
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.sense.plane.PlaneTrackingManager
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot

/** Where the tabletop model sits, and how it got there. */
data class TableSpot(
    val position: Vector3,
    val yaw: Double,
    val scale: Float,
    val source: Source,
    /** True when it sits on a real surface, so drags slide it along that surface. */
    val onSurface: Boolean = false,
) {
    enum class Source { DEFAULT, TABLE, SURFACE, MOVED }

    fun movedTo(p: Vector3) = copy(position = p, source = Source.MOVED)

    companion object {
        /** The table model is 40 m of junction across (twice core's STREET_NEAR). */
        const val MODEL_SIZE_M = (2 * com.heartlinmachado.sightline.core.STREET_NEAR).toFloat()
        const val MAX_SCALE = 0.025f
        const val MIN_SCALE = 0.01f
        val DEFAULT = TableSpot(Vector3(-0.15f, 1.1f, -1.5f), 0.0, MAX_SCALE, Source.DEFAULT)
    }
}

private const val TAG = "SightlineTable"
const val REACH_M = 2.5f

/**
 * Looks for a real table in the room scan and returns a spot on it, or null.
 * Planes come from the system's room scan (the app can't create them) and need the
 * SPATIAL_DATA permission. [toLocal] converts a world position into the stage anchor's frame.
 */
suspend fun findTableSpot(
    toLocal: (Vector3) -> Vector3,
    head: () -> Vector3?,
    attempts: Int = 20,
    reach: Float = REACH_M,
): TableSpot? {
    try {
        PlaneTrackingManager.start()
    } catch (e: Throwable) {
        Log.w(TAG, "plane tracking would not start: ${e.message}")
        return null
    }
    var logged = false
    var triesWithPlanes = 0
    repeat(attempts) { i ->
        val planes = try {
            PlaneTrackingManager.loadAllAnchors().toList()
        } catch (e: Throwable) {
            Log.w(TAG, "loadAllAnchors failed: ${e.message}")
            emptyList()
        }
        if (!logged) Log.i(TAG, "attempt $i: state=${PlaneTrackingManager.state} planes=${planes.size} head=${head()}")
        if (!logged && planes.isNotEmpty()) Log.i(TAG, "${planes.size} planes: " + planes.groupingBy { it.semantics }.eachCount())
        if (planes.isNotEmpty()) logged = true
        pickSpot(planes, toLocal, head(), reach)?.let { return it }
        // Once the scan has arrived, a couple more looks is enough.
        if (planes.isNotEmpty() && ++triesWithPlanes >= 3) { Log.i(TAG, "no surface within ${reach} m"); return null }
        if (PlaneTrackingManager.state == TrackingState.INVALID) return null
        delay(600)
    }
    return null
}

fun stopTableSearch() {
    try { PlaneTrackingManager.stop() } catch (_: Throwable) {}
}

private fun pickSpot(planes: List<PlaneAnchor>, toLocal: (Vector3) -> Vector3, head: Vector3?, reach: Float): TableSpot? {
    data class Cand(val local: Vector3, val w: Float, val d: Float, val isTable: Boolean, val dist: Float)
    // Heights are measured from the scanned floor; the stage origin isn't always on it.
    val floorY = planes.filter { it.semantics == SemanticLabelType.FLOOR }
        .map { toLocal(it.transform.position).y }.minOrNull() ?: 0f
    val cands = planes.mapNotNull { p ->
        // The emulator's scan marks some tabletops as facing down, so accept either.
        val horizontal = p.planeOrientation == PlaneOrientation.HORIZONTAL_UPWARD ||
            p.planeOrientation == PlaneOrientation.HORIZONTAL_DOWNWARD
        val isTable = p.semantics == SemanticLabelType.TABLE
        val surfaceLabel = isTable || p.semantics == SemanticLabelType.CABINET || p.semantics == SemanticLabelType.UNKNOWN
        if (!horizontal || !surfaceLabel) return@mapNotNull null
        val local = toLocal(p.transform.position)
        val size = p.boundingBoxSize
        if (local.y - floorY !in 0.4f..1.1f || minOf(size.x, size.y) < 0.3f) return@mapNotNull null
        val dist = head?.let { hypot(local.x - it.x, local.z - it.z) } ?: 0f
        if (dist > reach) return@mapNotNull null
        Cand(local, size.x, size.y, isTable, dist)
    }
    val best = cands.minByOrNull { (if (it.isTable) 0f else 10f) + it.dist } ?: return null
    val scale = (minOf(best.w, best.d) * 0.9f / TableSpot.MODEL_SIZE_M)
        .coerceIn(TableSpot.MIN_SCALE, TableSpot.MAX_SCALE)
    val src = if (best.isTable) TableSpot.Source.TABLE else TableSpot.Source.SURFACE
    // Turn the model so the driver's approach (the south arm) points at the viewer.
    val yaw = head?.let { kotlin.math.atan2((it.x - best.local.x).toDouble(), (it.z - best.local.z).toDouble()) } ?: 0.0
    Log.i(TAG, "picked $src at ${best.local} ${best.w}x${best.d} dist=${best.dist}")
    return TableSpot(Vector3(best.local.x, best.local.y + 0.005f, best.local.z), yaw, scale, src, onSurface = true)
}

/** Turns the model by [dYaw] radians about the vertical, wrapped into (-pi, pi]. It stays where it is. */
fun TableSpot.turnedBy(dYaw: Double): TableSpot {
    var y = (yaw + dYaw) % (2 * PI)
    if (y <= -PI) y += 2 * PI else if (y > PI) y -= 2 * PI
    return copy(yaw = y)
}

/** A finished twist counts as the user placing the model. */
fun TableSpot.turnSettled(): TableSpot = copy(source = TableSpot.Source.MOVED)

/** True when a drag has moved far enough to count as a move rather than a tap. */
fun movedEnough(a: Vector3, b: Vector3) = abs(a.x - b.x) + abs(a.y - b.y) + abs(a.z - b.z) > 0.01f
