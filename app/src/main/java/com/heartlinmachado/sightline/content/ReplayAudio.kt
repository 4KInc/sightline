package com.heartlinmachado.sightline.content

import android.content.Context
import android.net.Uri
import android.util.Log
import com.heartlinmachado.sightline.R
import com.heartlinmachado.sightline.core.RoadUserKind
import com.heartlinmachado.sightline.core.SoundLevels
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.audio.AmbisonicsType
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.audio.AudioResourceConfig
import com.pico.spatial.core.ecs.audio.DistanceAttenuationMode
import com.pico.spatial.core.ecs.resource.AudioResource

private const val TAG = "SightlineAudio"

/** Sound pressure falls as 1/r: full volume within this many metres of the listener's eye, then [DISTANCE_REF_M] / d. */
const val DISTANCE_REF_M = 4.0f
/** Quietest the distance law takes a sound (1/r floor), so a far road user is faint but never lost. */
const val DISTANCE_MIN_GAIN = 0.1f
/** Loudest the distance law allows (at or inside [DISTANCE_REF_M]). */
const val DISTANCE_MAX_GAIN = 1.0f

/** The 1/r amplitude law for a source [d] metres from the listener's eye. */
fun distanceGain(d: Float): Float =
    if (d <= 0f) DISTANCE_MAX_GAIN else (DISTANCE_REF_M / d).coerceIn(DISTANCE_MIN_GAIN, DISTANCE_MAX_GAIN)

/**
 * The replay's looping sounds, placed on the car and the two road user figures so they come from
 * where those are in the scene: the cyclist's freewheel, the walker's footsteps and the car's engine.
 * How loud each one is comes from core's replaySoundLevels; this class only adds a gain per sound,
 * because the loops are all normalised to the same peak.
 */
class ReplayAudio(context: Context, scene: JunctionScene) {
    /** One looping sound on one entity, with at most one player at a time. */
    private class Source(val name: String, val entity: Entity, val resource: AudioResource?, val gain: Float) {
        var player: AudioPlayerController? = null
        /** From replaySoundLevels, before the per-source gain and the distance. */
        var level = 0f
        var distance = DISTANCE_MAX_GAIN
        var sentVolume = -1f
    }

    private val sources: Map<Key, Source>

    private enum class Key { CYCLIST, WALKER, CAR }

    init {
        fun load(name: String, raw: Int): AudioResource? = runCatching {
            AudioResource.load(
                name,
                Uri.parse("android.resource://${context.packageName}/$raw"),
                context,
                AudioResourceConfig(mixerGroupID = "", ambisonicsType = AmbisonicsType.NONE, randomStart = false, loopEnable = true),
            )
        }.onFailure { Log.w(TAG, "could not load $name", it) }.getOrNull()

        sources = mapOf(
            // The figures are the main thing to hear. The engine sits a little under them: an idling
            // car at this speed is quieter than its peak-normalised loop suggests.
            Key.CYCLIST to Source("freewheel", scene.otherFigure(RoadUserKind.CYCLIST), load("freewheel", R.raw.freewheel), 1.0f),
            Key.WALKER to Source("footsteps", scene.otherFigure(RoadUserKind.PEDESTRIAN), load("footsteps", R.raw.footsteps), 1.0f),
            Key.CAR to Source("engine", scene.carEntity, load("engine", R.raw.engine), 0.7f),
        )
        // FIXED: the SDK only pans; loudness with distance is applied here with distanceGain, because
        // the SDK's inverse-square falloff left a road user 20 m away nearly inaudible.
        for (s in sources.values) {
            s.entity.components.set(ObjectAudioComponent(distanceAttenuationMode = DistanceAttenuationMode.FIXED))
        }
    }

    /**
     * Play, re-level or stop each loop. [levels] come from replaySoundLevels; the other road user's
     * level goes to the figure for [kind] only, so the hidden form is always silent. A repeat call
     * re-uses the running player, so loops never stack.
     */
    fun apply(levels: SoundLevels, kind: RoadUserKind) {
        val other = levels.other
        set(Key.CYCLIST, if (kind == RoadUserKind.CYCLIST) other else 0f)
        set(Key.WALKER, if (kind == RoadUserKind.PEDESTRIAN) other else 0f)
        set(Key.CAR, levels.car)
    }

    /**
     * Distances in metres from the listener's eye to the other road user and to the car, every frame in
     * a seat view. Only re-levels the players; starting and stopping stay with [apply].
     */
    fun setDistances(otherM: Float, carM: Float) {
        sources.getValue(Key.CYCLIST).distance = distanceGain(otherM)
        sources.getValue(Key.WALKER).distance = distanceGain(otherM)
        sources.getValue(Key.CAR).distance = distanceGain(carM)
        for (s in sources.values) s.player?.let { p -> volumeOf(s).let { if (kotlin.math.abs(it - s.sentVolume) > 0.01f) send(s, p, it) } }
    }

    private fun volumeOf(s: Source) = (s.level * s.gain * s.distance).coerceIn(0f, 1f)

    private fun send(s: Source, p: AudioPlayerController, volume: Float) {
        p.setVolume(volume)
        s.sentVolume = volume
    }

    private fun set(key: Key, level: Float) {
        val s = sources.getValue(key)
        s.level = level
        if (level <= 0f) {
            s.player?.let {
                it.stop(); it.close()
                Log.i(TAG, "stop ${s.name}")
            }
            s.player = null
            return
        }
        val res = s.resource ?: return
        val volume = volumeOf(s)
        val p = s.player
        // A loop never ends by itself, so a kept player is still playing (isPlaying can lag a fresh start).
        if (p != null) {
            if (kotlin.math.abs(volume - s.sentVolume) > 0.01f) send(s, p, volume)
            return
        }
        s.player = runCatching { s.entity.playAudio(res) }
            .onFailure { Log.w(TAG, "could not play ${s.name}", it) }.getOrNull()
            ?.also { send(s, it, volume); Log.i(TAG, "start ${s.name} level=$level volume=$volume") }
    }

    /** Stop every loop and free the sounds. */
    fun release() {
        for (s in sources.values) {
            // This can run after the scene is torn down, so a failure here must not throw.
            s.player?.let { p -> runCatching { p.stop() }; runCatching { p.close() } }
            s.player = null
            runCatching { s.entity.stopAllAudio() }
            runCatching { s.resource?.close() }
        }
    }
}
