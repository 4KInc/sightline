package com.heartlinmachado.sightline.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** Sound levels depend on the seat, play state and mute only, never on what is visible. */
class ReplaySoundTest {
    @Test fun driverHearsOtherDampedAndNoEngine() {
        assertEquals(SoundLevels(0.5f, 0f), replaySoundLevels(Listener.DRIVER, playing = true, muted = false))
    }

    @Test fun otherSeatHearsCarOnly() {
        assertEquals(SoundLevels(0f, 1f), replaySoundLevels(Listener.OTHER, playing = true, muted = false))
    }

    @Test fun tableIsSilent() {
        assertEquals(SoundLevels(0f, 0f), replaySoundLevels(Listener.TABLE, playing = true, muted = false))
    }

    @Test fun pausedIsSilent() {
        for (l in listOf(Listener.DRIVER, Listener.OTHER)) {
            assertEquals(SoundLevels(0f, 0f), replaySoundLevels(l, playing = false, muted = false))
        }
    }

    @Test fun mutedIsSilent() {
        for (l in Listener.values()) {
            assertEquals(SoundLevels(0f, 0f), replaySoundLevels(l, playing = true, muted = true))
        }
    }
}
