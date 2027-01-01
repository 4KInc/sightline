package com.heartlinmachado.sightline.content

import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Vector3

/**
 * Shapes built once and shared. Each native shape takes the SDK about 14 ms to build on the main
 * thread, and the scene repeats many of them (every tree crown is the same scaled sphere; each
 * figure is built four times, as the person and as the red outline, for both kinds). Keyed by exact
 * size (to a tenth of a millimetre), so a shared shape is identical to a freshly built one.
 */
internal object Meshes {
    private val cache = HashMap<String, MeshResource>()
    private fun k(vararg v: Float) = v.joinToString(",") { Math.round(it * 10_000.0).toString() }
    private fun get(key: String, make: () -> MeshResource) = cache.getOrPut(key, make)

    fun box(size: Vector3, round: Float = 0f): MeshResource = get("b" + k(size.x, size.y, size.z, round)) {
        if (round > 0f) MeshResource.createBox(size, round) else MeshResource.createBox(size = size)
    }
    fun sphere(radius: Float): MeshResource = get("s" + k(radius)) { MeshResource.createSphere(radius = radius) }
    fun cylinder(radius: Float, height: Float): MeshResource =
        get("c" + k(radius, height)) { MeshResource.createCylinder(radius = radius, height = height) }
    fun capsule(height: Float, radius: Float): MeshResource =
        get("p" + k(height, radius)) { MeshResource.createCapsule(height = height, radius = radius) }

}
