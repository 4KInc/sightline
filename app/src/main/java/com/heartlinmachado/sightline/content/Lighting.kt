package com.heartlinmachado.sightline.content

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.DynamicShadowComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EnvironmentLightingSettingsComponent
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
 * Light for the scene: one sun, image-based light from the CC0 sky, lit materials and shadows.
 * The sun sits where it is in the sky image (south-east, 47.9 degrees up), fixed to the junction, so
 * it is behind and to the right of the driver and never in the windscreen or beside the pillar.
 * Values were found on the emulator with the lighting probe (see docs/AI_BUILD_LOG.md).
 */
object Lighting {
    private const val TAG = "SightlineLight"

    /** Compass bearing and elevation of the sun in the sky image, degrees. */
    const val SUN_AZIMUTH_DEG = 135.0
    const val SUN_ELEVATION_DEG = 47.9
    private const val SUN_INTENSITY = 2500f
    private const val SKY_LIGHT_EXPONENT = 6f
    /** The image light arrives turned; this puts its sun at the same bearing as the visible sky's. */
    private const val SKY_LIGHT_YAW_DEG = -91.0

    /** A lit (physically based) material. */
    fun lit(r: Float, g: Float, b: Float, roughness: Float = 0.8f, metallic: Float = 0f): PhysicallyBasedMaterial =
        PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(r, g, b, 1f))
            setRoughness(roughness)
            setMetallic(metallic)
        }

    /**
     * Every model gets an explicit shadow setting: the SDK casts by default, which would let the
     * people and the marks throw shadows (a giveaway when someone is hidden) and the sky shade
     * everything.
     */
    fun shadow(e: Entity, cast: Boolean, receive: Boolean) {
        e.components.set(DynamicShadowComponent(cast, receive, false))
    }

    /** The sun, as a child of [parent] so it turns with the junction. */
    fun addSun(parent: Entity): Entity {
        val a = Math.toRadians(SUN_AZIMUTH_DEG)
        val e = Math.toRadians(SUN_ELEVATION_DEG)
        // Scene frame: x east, y up, -z north. Light travels from the sun towards the ground.
        val toSun = Vector3((sin(a) * cos(e)).toFloat(), sin(e).toFloat(), (-cos(a) * cos(e)).toFloat())
        return Entity().also {
            it.components.set(DirectionalLightComponent(Color4(1f, 0.96f, 0.9f, 1f), SUN_INTENSITY, true))
            it.components[TransformComponent::class.java]?.setQuaternion(forwardTo(Vector3(-toSun.x, -toSun.y, -toSun.z)))
            parent.addChild(it)
        }
    }

    /**
     * Loads the sky picture and the sky light off the main thread (loading them on it during start-up
     * froze the app long enough for Android's "not responding" check), then calls [ready] on the main
     * thread with the dome and the light source. Either may be null if loading failed; the scene then
     * keeps the system's default light and has no sky picture, and it says so in the log.
     */
    fun loadSky(ready: (dome: Entity?, light: Entity?) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        Thread({
            val skyTex = timed("sky picture") { TextureResource.load("sky/sky_4k.jpg", LoadType.FROM_ASSETS) }
            val lightTex = timed("sky light") {
                TextureResource.load("sky/sky_light_1k.hdr", LoadType.FROM_ASSETS, ImageBasedLightingGenerationOption())
            }
            main.post {
                val dome = skyTex?.let { tex ->
                    timed("sky dome") {
                        val m = UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                            setBaseColor(Color4(1f, 1f, 1f, 1f))
                            setBaseColorTexture(tex)
                            // Seen from inside.
                            setCullingMode(MaterialCullingMode.FRONT)
                        }
                        ModelEntity(MeshResource.createSphere(radius = com.heartlinmachado.sightline.core.SKY_DOME_RADIUS.toFloat()), m)
                            .also { shadow(it, cast = false, receive = false) }
                    }
                }
                val light = lightTex?.let { tex ->
                    timed("sky light source") {
                        Entity().also {
                            it.components.set(
                                ImageBasedLightComponent(
                                    ImageBasedLightSource.Single(tex), SKY_LIGHT_EXPONENT, yawQuat(Math.toRadians(SKY_LIGHT_YAW_DEG)),
                                ),
                            )
                        }
                    }
                }
                ready(dome, light)
            }
        }, "sightline-sky").start()
    }

    /** Light [e] from the sky light [source] instead of the system's default light. */
    fun useSkyLight(e: Entity, source: Entity) {
        e.components.set(ImageBasedLightReceiverComponent(source))
        e.components.set(EnvironmentLightingSettingsComponent(0f))
    }

    private fun <T> timed(name: String, f: () -> T): T? {
        val t0 = SystemClock.elapsedRealtime()
        return runCatching(f)
            .onSuccess { Log.i(TAG, "ok $name in ${SystemClock.elapsedRealtime() - t0} ms") }
            .onFailure { Log.e(TAG, "FAILED $name: $it") }
            .getOrNull()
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
