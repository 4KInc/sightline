package com.heartlinmachado.sightline.core

import kotlin.math.ceil

/** The newest gaps between frame callbacks, for median and 95th percentile frame times. */
class FrameGaps(private val capacity: Int = 3000) {
    private val ms = ArrayDeque<Double>()
    val count get() = ms.size

    fun addNanos(gap: Long) {
        ms.addLast(gap / 1e6)
        if (ms.size > capacity) ms.removeFirst()
    }

    /** Nearest-rank percentile, in milliseconds. */
    fun percentileMs(p: Double): Double {
        if (ms.isEmpty()) return Double.NaN
        val sorted = ms.sorted()
        val rank = ceil(p / 100.0 * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }

    fun clear() = ms.clear()
}
