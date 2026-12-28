package com.heartlinmachado.sightline.core

/**
 * When the story didn't say whether the car stopped, the form guesses it didn't. This replays the
 * same scene with the car stopping first and returns that verdict, but only if the answer differs
 * (another kind, or another part or street object). Null when the stop wasn't guessed, the car
 * already stops, or stopping changes nothing. One replay: fine off or on the UI thread.
 */
fun stopCheck(sc: Scenario, stopGuessed: Boolean): Verdict? {
    if (!stopGuessed || sc.carStop == CarStop.STOPPED) return null
    val told = buildReplay(sc)?.verdict() ?: return null
    val stopped = buildReplay(sc.copy(carStop = CarStop.STOPPED))?.verdict() ?: return null
    val same = told.kind == stopped.kind && told.part == stopped.part && told.objectType == stopped.objectType
    return if (same) null else stopped
}

/** The line shown beside the headline when [stopCheck] found a different answer. */
fun stopLine(stopped: Verdict): String {
    val what = when (stopped.kind) {
        VerdictKind.HIDDEN_BY_CAR -> "${stopped.part?.label ?: "the car"} would have hidden them for %.1f s".format(stopped.longestHidden)
        VerdictKind.HIDDEN_BY_STREET -> "${stopped.objectType?.label ?: "something on the street"} would have hidden them for %.1f s".format(stopped.longestHidden)
        VerdictKind.BEHIND_YOU -> "they would have been behind you, outside what you can see by turning your head"
        VerdictKind.IN_VIEW -> "nothing would have blocked your view"
    }
    return "Whether you stopped was a guess. If you had stopped first, $what."
}
