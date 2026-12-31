package com.heartlinmachado.sightline.core

/** Where the viewer is: above the table, or in one of the two seats. */
enum class Listener { TABLE, DRIVER, OTHER }

/** Volumes from 0 to 1 for the other road user's sound and the car's sound, before any per-source gain. */
data class SoundLevels(val other: Float, val car: Float)

/** The driver sits inside the car, so the other road user is heard at half volume. */
const val CABIN_DAMPING = 0.5f

/**
 * How loud each sound is. This depends only on where you are and whether the replay is playing
 * (and mute), never on what is visible: sound travels around a pillar, so a hidden person is
 * not muffled and a visible one is not clearer. The table view is silent; the driver hears the other
 * road user through the cabin (no engine); the other road user's seat hears the car.
 */
fun replaySoundLevels(listener: Listener, playing: Boolean, muted: Boolean): SoundLevels {
    if (!playing || muted) return SoundLevels(0f, 0f)
    return when (listener) {
        Listener.TABLE -> SoundLevels(0f, 0f)
        Listener.DRIVER -> SoundLevels(CABIN_DAMPING, 0f)
        Listener.OTHER -> SoundLevels(0f, 1f)
    }
}
