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
        val first = frames.indexOfFirst(visible).coerceAtLeast(0)
        return Verdict(VerdictKind.IN_VIEW, null, null, longest, secondsInView, window, first, false, null,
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
            val moment = bestStart + bestLen / 2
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
