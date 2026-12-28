package com.heartlinmachado.sightline.core

/** A hidden stretch shorter than this counts as "in view": a blink, not a blind spot. */
const val MIN_HIDDEN_SECONDS = 0.5

enum class VerdictKind { HIDDEN_BY_CAR, HIDDEN_BY_STREET, BEHIND_YOU, IN_VIEW }

/**
 * What the replay shows about the driver's view, worked out from the frames alone.
 * The model that read the story never decides this.
 */
data class Verdict(
    val kind: VerdictKind,
    /** For HIDDEN_BY_CAR: which part. */
    val part: BlockerKind?,
    /** For HIDDEN_BY_STREET: what. */
    val objectType: StreetObjectType?,
    val longestHidden: Double,
    /** Seconds the driver could see them, out of [windowSeconds] replayed. */
    val secondsInView: Double,
    val windowSeconds: Double,
    /** The frame to pause on in the driver's seat for this verdict. */
    val momentIndex: Int,
    /** True only when a small lean from the seat would have shown them at that moment. */
    val offerLean: Boolean,
    val lean: LeanHint?,
    /** Other things that also hid them at some point, besides the main one. */
    val alsoHiddenBy: List<HiddenBy>,
)

/** For an in-view verdict, pause this many seconds before the meeting moment. */
const val IN_VIEW_PAUSE_BEFORE = 2.0

/**
 * The pause for a hidden stretch from [runStart] lasting [runLen] frames: the latest hidden frame
 * that still has about [MIN_HIDDEN_SECONDS] of hiding after it, so the person is close enough to
 * matter and still hidden. A stretch shorter than that pauses at its first frame.
 */
fun lateHiddenMoment(runStart: Int, runLen: Int, dt: Double): Int {
    val margin = kotlin.math.ceil(MIN_HIDDEN_SECONDS / dt - 1e-9).toInt()
    return (runStart + runLen - 1 - margin).coerceAtLeast(runStart)
}

/**
 * The pause for an in-view verdict: about [before] seconds before the meeting moment [meetT],
 * if they're visible then; if not, the first frame after that when they are. Falls back to the
 * first visible frame, or 0.
 */
fun inViewMoment(visible: List<Boolean>, dt: Double, meetT: Double, before: Double = IN_VIEW_PAUSE_BEFORE): Int {
    val target = kotlin.math.round((meetT - before) / dt).toInt().coerceIn(0, visible.lastIndex)
    val later = (target..visible.lastIndex).firstOrNull { visible[it] }
    return later ?: visible.indexOfFirst { it }.coerceAtLeast(0)
}

fun Replay.verdict(): Verdict {
    val visible = { f: Frame -> f.driverSees >= Replay.HIDDEN_BELOW }
    val secondsInView = frames.count(visible) * dt
    val window = frames.size * dt

    // Longest run of hidden frames.
    var bestStart = -1; var bestLen = 0; var start = -1
    for ((i, f) in frames.withIndex()) {
        if (!visible(f)) {
            if (start < 0) start = i
            if (i - start + 1 > bestLen) { bestLen = i - start + 1; bestStart = start }
        } else start = -1
    }
    val longest = bestLen * dt
    val allCauses = frames.mapNotNull { it.hiddenBy }.groupingBy { it }.eachCount()

    if (bestLen == 0 || longest < MIN_HIDDEN_SECONDS - 1e-9) {
        val moment = inViewMoment(frames.map(visible), dt, frames.last().t + stopShortBy)
        return Verdict(VerdictKind.IN_VIEW, null, null, longest, secondsInView, window, moment, false, null,
            allCauses.keys.toList())
    }

    val stretch = frames.subList(bestStart, bestStart + bestLen)
    val main = stretch.mapNotNull { it.hiddenBy }.groupingBy { it }.eachCount().maxBy { it.value }.key
    val others = allCauses.keys.filter { it != main }
    return when (main) {
        HiddenBy.OutsideLookRange -> Verdict(VerdictKind.BEHIND_YOU, null, null, longest, secondsInView, window,
            bestStart + bestLen / 2, false, null, others)
        is HiddenBy.StreetObject -> Verdict(VerdictKind.HIDDEN_BY_STREET, null, main.type, longest, secondsInView, window,
            // Just before they come out from behind it.
            bestStart + bestLen - 1, false, null, others)
        is HiddenBy.Part -> {
            val moment = lateHiddenMoment(bestStart, bestLen, dt)
            val lean = leanToSee(scenario, frames[moment])
            Verdict(VerdictKind.HIDDEN_BY_CAR, main.kind, null, longest, secondsInView, window, moment,
                lean != null && lean.cm > 0, lean, others)
        }
    }
}

/** What the other road user had a clear view of. Whether they looked, the app can't know. */
data class OtherView(
    val secondsClear: Double,
    val windowSeconds: Double,
    /** True if the car was within a head turn of where they were heading for most of the clear time. */
    val facingCar: Boolean,
    val blockedBy: StreetObjectType?,
)

fun Replay.otherView(): OtherView {
    val clear = frames.filter { it.otherSees >= Replay.HIDDEN_BELOW }
    val facing = clear.count { kotlin.math.abs(it.otherBearingLeftDeg) <= scenario.driverLookLimitDeg }
    return OtherView(
        secondsClear = clear.size * dt,
        windowSeconds = frames.size * dt,
        facingCar = clear.isNotEmpty() && facing * 2 >= clear.size,
        blockedBy = if (clear.size < frames.size) scenario.streetObjects.firstOrNull()?.type else null,
    )
}

/** How the verdict holds up across likely speeds when some were guessed. */
data class Sweep(
    /** The verdict of the replay as shown (the documented defaults, never the most dramatic combination). */
    val replayed: VerdictKind,
    val counts: Map<VerdictKind, Int>,
    val total: Int,
    /** The car values tried: speeds in km/h, or pull-away in m/s² for a stopped car. */
    val carValues: List<Double>,
    val otherValues: List<Double>,
) {
    val changes: Boolean get() = counts.size > 1
}

/** How far either side of a guessed value the sweep goes. */
const val SWEEP_SPREAD = 0.25

/**
 * Replays the scene at the guessed values and at [SWEEP_SPREAD] either side, and counts the
 * verdicts. The car's speed is swept, or for a stopped car how hard it pulls away. Null when
 * nothing was guessed. Slow-ish (up to nine replays): run it off the UI thread.
 */
fun sweepVerdicts(sc: Scenario, guessCar: Boolean, guessOther: Boolean): Sweep? {
    if (!guessCar && !guessOther) return null
    val f = listOf(1 - SWEEP_SPREAD, 1.0, 1 + SWEEP_SPREAD)
    val stopped = sc.carStop == CarStop.STOPPED
    val carBase = if (stopped) sc.setOffAccel else sc.yourSpeedKmh
    val carValues = if (guessCar) f.map { it * carBase } else listOf(carBase)
    val otherValues = if (guessOther) f.map { it * sc.otherSpeedKmh } else listOf(sc.otherSpeedKmh)
    val counts = mutableMapOf<VerdictKind, Int>()
    for (c in carValues) for (o in otherValues) {
        val v = (if (stopped) sc.copy(setOffAccel = c, otherSpeedKmh = o) else sc.copy(yourSpeedKmh = c, otherSpeedKmh = o))
        val k = buildReplay(v)?.verdict()?.kind ?: continue
        counts[k] = (counts[k] ?: 0) + 1
    }
    val replayed = buildReplay(sc)?.verdict()?.kind ?: return null
    return Sweep(replayed, counts, counts.values.sum(), carValues, otherValues)
}
