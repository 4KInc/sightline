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

    /**
     * [before] and [now]: whether the other person was recognisable ([DriverView.recognisable]:
     * enough of them, including head, shoulders or body) on the previous and this frame.
     */
    fun update(playing: Boolean, leanCm: Int, before: Boolean, now: Boolean): Int? {
        if (revealedCm == null && !playing && leanCm >= MIN_LEAN_CM && !before && now) revealedCm = leanCm
        return revealedCm
    }

    fun reset() { revealedCm = null }
}

fun leanRevealText(cm: Int) = "They appeared after you leaned $cm cm."
