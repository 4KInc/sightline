package com.heartlinmachado.sightline.content

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.resource.MaterialTextureParameter
import com.pico.spatial.core.ecs.resource.MaterialTextureSampler
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.SamplerMagFilter
import com.pico.spatial.core.ecs.resource.SamplerMinFilter
import com.pico.spatial.core.ecs.resource.SamplerWrapMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.math.Vector4

/**
 * CC0 textures for the road, the pavements and kerbs, and the grass (Poly Haven, see docs/CREDITS.md).
 * The SDK's texture settings can't repeat a texture across a big surface, so ground pieces are built
 * as boxes whose texture coordinates are in metres of the scene: the texture then repeats at its real
 * size and lines up across neighbouring pieces.
 */
object GroundTextures {
    private const val TAG = "SightlineGround"

    /**
     * [tint] multiplies the texture: the grass picture has dry leaves in it and averages a tan
     * colour, and the pavement's is warm, so both are pulled back towards the colours the scene had.
     * Roughness stays a single value: with Poly Haven's roughness maps the emulator drew the road
     * like a mirror.
     */
    enum class Surface(val tileM: Float, val color: String, val normal: String?, val tint: Color4, val roughness: Float) {
        ASPHALT(3.0f, "tex/asphalt_color.jpg", "tex/asphalt_normal.jpg", Color4(1f, 1f, 1f, 1f), 0.92f),
        PAVEMENT(1.8f, "tex/pavement_color.jpg", "tex/pavement_normal.jpg", Color4(0.85f, 0.95f, 1f, 1f), 0.9f),
        GRASS(2.0f, "tex/grass_color.jpg", "tex/grass_normal.jpg", Color4(0.3f, 0.95f, 0.5f, 1f), 1f),
        /** The hedge: the grass picture at a smaller size reads as leaves. No surface-detail map: on the
         *  upright sides it turned the hedge almost black. */
        HEDGE(1.0f, "tex/grass_color.jpg", null, Color4(0.3f, 0.85f, 0.35f, 1f), 1f),
    }

    /**
     * A box of [size] centred at [centre] (scene frame) whose texture coordinates are scene metres
     * divided by [tileM]. Returned mesh is centred on the origin; place the entity at [centre].
     */
    fun tiledBox(size: Vector3, centre: Vector3, tileM: Float): MeshResource {
        val h = Vector3(size.x / 2, size.y / 2, size.z / 2)
        // Each face: its normal, and two axes along it whose cross product is the normal, so the
        // corners below run counter-clockwise seen from outside.
        val faces = listOf(
            Triple(Vector3(1f, 0f, 0f), Vector3(0f, 0f, -1f), Vector3(0f, 1f, 0f)),
            Triple(Vector3(-1f, 0f, 0f), Vector3(0f, 0f, 1f), Vector3(0f, 1f, 0f)),
            Triple(Vector3(0f, 1f, 0f), Vector3(1f, 0f, 0f), Vector3(0f, 0f, -1f)),
            Triple(Vector3(0f, -1f, 0f), Vector3(1f, 0f, 0f), Vector3(0f, 0f, 1f)),
            Triple(Vector3(0f, 0f, 1f), Vector3(1f, 0f, 0f), Vector3(0f, 1f, 0f)),
            Triple(Vector3(0f, 0f, -1f), Vector3(-1f, 0f, 0f), Vector3(0f, 1f, 0f)),
        )
        val pos = ArrayList<Vector3>(24)
        val nor = ArrayList<Vector3>(24)
        val tan = ArrayList<Vector4>(24)
        val uv = ArrayList<Vector2>(24)
        val idx = ArrayList<Int>(36)
        fun dot(a: Vector3, b: Vector3) = a.x * b.x + a.y * b.y + a.z * b.z
        for ((n, a, b) in faces) {
            val base = pos.size
            for ((sa, sb) in listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)) {
                // Corner = n*h + a*h*sa + b*h*sb, taking the half size along each axis.
                fun along(v: Vector3) = kotlin.math.abs(v.x) * h.x + kotlin.math.abs(v.y) * h.y + kotlin.math.abs(v.z) * h.z
                val p = Vector3(
                    n.x * along(n) + a.x * along(a) * sa + b.x * along(b) * sb,
                    n.y * along(n) + a.y * along(a) * sa + b.y * along(b) * sb,
                    n.z * along(n) + a.z * along(a) * sa + b.z * along(b) * sb,
                )
                val world = Vector3(p.x + centre.x, p.y + centre.y, p.z + centre.z)
                pos += p
                nor += n
                tan += Vector4(a.x, a.y, a.z, 1f)
                uv += Vector2(dot(world, a) / tileM, dot(world, b) / tileM)
            }
            idx += listOf(base, base + 1, base + 2, base, base + 2, base + 3)
        }
        val model = MeshModel(pos, idx, nor, tan, uv, uv, pos.map { Color4(1f, 1f, 1f, 1f) })
        // BoundingBox takes a centre and a half size.
        return MeshResource.createWithMeshModel(model, BoundingBox(Vector3(0f, 0f, 0f), h), "tiled")
    }

    /**
     * Loads the textures off the main thread, then puts them on [materials] (one list per surface)
     * on the main thread. If a texture fails to load, that surface keeps its plain lit colour.
     */
    fun load(materials: Map<Surface, List<PhysicallyBasedMaterial>>) {
        val main = Handler(Looper.getMainLooper())
        Thread({
            val loaded = Surface.entries.associateWith { s -> get(s.color) to s.normal?.let { get(it) } }
            main.post {
                for ((s, mats) in materials) {
                    val (color, normal) = loaded.getValue(s)
                    if (color == null) continue
                    for (m in mats) runCatching {
                        m.setBaseColor(s.tint)
                        m.setRoughness(s.roughness)
                        m.setBaseColorTextureParameter(param(color))
                        normal?.let { m.setNormalTextureParameter(param(it)); m.setNormalScale(1f) }
                    }.onFailure { Log.e(TAG, "FAILED texturing $s: $it") }
                }
                Log.i(TAG, "ground textures applied")
            }
        }, "sightline-ground").start()
    }

    private fun get(path: String): TextureResource? {
        val t0 = SystemClock.elapsedRealtime()
        return runCatching { TextureResource.load(path, LoadType.FROM_ASSETS) }
            .onSuccess { Log.i(TAG, "ok $path in ${SystemClock.elapsedRealtime() - t0} ms") }
            .onFailure { Log.e(TAG, "FAILED $path: $it") }
            .getOrNull()
    }

    private fun param(t: TextureResource) = MaterialTextureParameter(t, repeat(), 0)

    private fun repeat() = MaterialTextureSampler().apply {
        sWrapMode = SamplerWrapMode.REPEAT
        tWrapMode = SamplerWrapMode.REPEAT
        magFilter = SamplerMagFilter.LINEAR
        minFilter = SamplerMinFilter.LINEAR_MIPMAP_LINEAR
    }
}
