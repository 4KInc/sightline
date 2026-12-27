package com.heartlinmachado.sightline.core

/** Leans smaller than this are head wobble, not a lean. */
const val MIN_LEAN_CM = 2

/**
 * Remembers how far the user had leaned at the frame the other person first came into view while
 * the replay was paused, so "They appeared after you leaned N cm" reports that lean, not a later one.
 */
class LeanReveal {
    var revealedCm: Int? = null
        private set

    /** [before] and [now] are the share of the other person visible on the previous and this frame. */
    fun update(playing: Boolean, leanCm: Int, before: Double, now: Double): Int? {
        if (revealedCm == null && !playing && leanCm >= MIN_LEAN_CM &&
            before < Replay.HIDDEN_BELOW && now >= Replay.HIDDEN_BELOW
        ) revealedCm = leanCm
        return revealedCm
    }

    fun reset() { revealedCm = null }
}

fun leanRevealText(cm: Int) = "They appeared after you leaned $cm cm."
