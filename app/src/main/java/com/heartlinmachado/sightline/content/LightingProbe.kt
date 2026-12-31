package com.heartlinmachado.sightline.content

import android.util.Log
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.DynamicShadowComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EnvironmentLightingSettingsComponent
import com.pico.spatial.core.ecs.StageEnvironmentLightingComponent
import com.pico.spatial.core.ecs.ImageBasedLightComponent
import com.pico.spatial.core.ecs.ImageBasedLightReceiverComponent
import com.pico.spatial.core.ecs.ImageBasedLightSource
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.ImageBasedLightingGenerationOption
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Debug-only check that the SDK's lighting, sky and shadow APIs work, before any of them is used in
 * the scene. It adds its own entities 4 s after launch and changes nothing the scene draws:
 *   adb shell settings put global sightline_lightprobe sky+bg+env:0+ibl:7+iblrot:-91+sun:3000
 * Options: sky (real sky dome) or compass (test pattern), bg (load the sky off the main thread),
 * env:S (scale of the system's default lighting on the test pieces), ibl:E (image light exponent),
 * iblrot:D (turn the image light), sun:I (sun intensity), gs (ground shadows instead of dynamic).
 * Test pieces sit 8 m ahead of the car, 2.5 m to the right. Logs with tag SightlineLight.
 */
object LightingProbe {
    private const val TAG = "SightlineLight"

    /** Where the sun is put for the test: compass bearing and elevation, degrees. */
    const val SUN_AZIMUTH_DEG = 135.0
    const val SUN_ELEVATION_DEG = 47.9

    fun attach(context: android.content.Context, scene: JunctionScene, spec: String) {
        val opts = spec.split('+').associate { it.substringBefore(':') to it.substringAfter(':', "") }
        val parts = opts.keys
        fun num(k: String, d: Float) = opts[k]?.toFloatOrNull() ?: d
        fun <T> step(name: String, f: () -> T): T? { val t0 = android.os.SystemClock.elapsedRealtime(); return runCatching(f)
            .onSuccess { Log.i(TAG, "ok $name in ${android.os.SystemClock.elapsedRealtime() - t0} ms") }
            .onFailure { Log.e(TAG, "FAILED $name: $it") }
            .getOrNull() }

        // Sky dome: a sphere seen from inside, unlit, inside the 250 m sky walls so it covers them.
        val skyPath = if ("compass" in parts) "probe/compass.png" else "sky/sky_4k.jpg"
        fun addDome(tex: TextureResource) {
            val m = UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(1f, 1f, 1f, 1f))
                setBaseColorTexture(tex)
                setCullingMode(MaterialCullingMode.FRONT)
            }
            scene.root.addChild(ModelEntity(MeshResource.createSphere(radius = 240f), m).also {
                // The dome must not cast a shadow, or it shades the whole scene from the sun.
                it.components.set(DynamicShadowComponent(false, false, false))
            })
        }
        if ("sky" in parts || "compass" in parts) {
            if ("bg" in parts) {
                // Load the texture off the main thread, then add the dome on it.
                val main = android.os.Handler(android.os.Looper.getMainLooper())
                Thread {
                    val tex = step("sky texture on a background thread") { TextureResource.load(skyPath, LoadType.FROM_ASSETS) }
                    if (tex != null) main.post { step("sky dome added") { addDome(tex) } }
                }.start()
            } else step("sky dome $skyPath") { addDome(TextureResource.load(skyPath, LoadType.FROM_ASSETS)) }
        }

        // Image-based light from the 1K sky.
        val ibl = if ("ibl" !in parts && "stage" !in parts) null else step("image-based light") {
            val tex = TextureResource.load("sky/sky_light_1k.hdr", LoadType.FROM_ASSETS, ImageBasedLightingGenerationOption())
            Entity().also {
                it.components.set(ImageBasedLightComponent(ImageBasedLightSource.Single(tex), num("ibl", 0f), yawQuat(Math.toRadians(num("iblrot", 0f).toDouble()))))
                if ("stage" in parts) it.components.set(StageEnvironmentLightingComponent(ImageBasedLightSource.Single(tex), num("stage", 0f)))
                scene.root.addChild(it)
            }
        }

        // Sun: light travels from the sun toward the ground.
        val a = Math.toRadians(SUN_AZIMUTH_DEG)
        val e = Math.toRadians(SUN_ELEVATION_DEG)
        val toSun = Vector3((sin(a) * cos(e)).toFloat(), sin(e).toFloat(), (-cos(a) * cos(e)).toFloat())
        if ("sun" in parts) step("sun") {
            Entity().also {
                it.components.set(DirectionalLightComponent(Color4(1f, 0.96f, 0.9f, 1f), num("sun", 1f), true))
                it.components[TransformComponent::class.java]?.setQuaternion(forwardTo(Vector3(-toSun.x, -toSun.y, -toSun.z)))
                scene.root.addChild(it)
            }
        }

        // Test pieces: a grey plate that receives shadows, a white sphere and a box that cast them.
        step("test pieces") {
            val group = Entity().apply { components[TransformComponent::class.java]?.setPosition(Vector3(2.5f, 0.25f, -8f)) }
            fun pbr(r: Float, g: Float, b: Float, rough: Float) = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(r, g, b, 1f)); setRoughness(rough); setMetallic(0f)
            }
            fun piece(mesh: MeshResource, m: PhysicallyBasedMaterial, at: Vector3, cast: Boolean) =
                ModelEntity(mesh, m).also {
                    it.components[TransformComponent::class.java]?.setPosition(at)
                    if ("gs" in parts) it.components.set(com.pico.spatial.core.ecs.GroundShadowComponent(cast, true))
                    else it.components.set(DynamicShadowComponent(cast, true, false))
                    ibl?.let { src -> it.components.set(ImageBasedLightReceiverComponent(src)) }
                    if ("env" in parts) it.components.set(EnvironmentLightingSettingsComponent(num("env", 1f)))
                    group.addChild(it)
                }
            piece(MeshResource.createBox(size = Vector3(5f, 0.02f, 5f)), pbr(0.5f, 0.5f, 0.5f, 0.9f), Vector3(0f, 0.03f, 0f), cast = false)
            piece(MeshResource.createSphere(radius = 0.5f), pbr(0.9f, 0.9f, 0.9f, 0.15f), Vector3(-0.6f, 0.55f, 0f), cast = true)
            piece(MeshResource.createBox(size = Vector3(0.6f, 0.6f, 0.6f)), pbr(0.8f, 0.3f, 0.2f, 0.5f), Vector3(0.7f, 0.34f, 0.3f), cast = true)
            scene.carEntity.addChild(group)
        }
        Log.i(TAG, "probe spec=$spec sun azimuth=$SUN_AZIMUTH_DEG elevation=$SUN_ELEVATION_DEG toSun=$toSun")
    }

    /** The rotation that turns -z (an entity's forward) to the unit vector [d]. */
    private fun forwardTo(d: Vector3): Quat {
        val f = Vector3(0f, 0f, -1f)
        val dot = (f.x * d.x + f.y * d.y + f.z * d.z).coerceIn(-1f, 1f)
        var ax = Vector3(f.y * d.z - f.z * d.y, f.z * d.x - f.x * d.z, f.x * d.y - f.y * d.x)
        val len = sqrt(ax.x * ax.x + ax.y * ax.y + ax.z * ax.z)
        if (len < 1e-6f) return if (dot > 0) Quat.identity() else Quat(0f, 1f, 0f, 0f)
        ax = Vector3(ax.x / len, ax.y / len, ax.z / len)
        val h = acos(dot) / 2
        return Quat(ax.x * sin(h), ax.y * sin(h), ax.z * sin(h), cos(h))
    }
}
