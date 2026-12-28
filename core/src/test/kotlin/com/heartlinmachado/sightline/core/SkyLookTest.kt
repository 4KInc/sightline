package com.heartlinmachado.sightline.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyLookTest {
    private val pieces = skyLook()

    /** The smallest max(|x|, |z|) inside the box: how far out of the street's square it starts. */
    private fun StreetBox.minChebyshev(): Double {
        val dx = if (x0 <= 0 && x1 >= 0) 0.0 else min(abs(x0), abs(x1))
        val dz = if (z0 <= 0 && z1 >= 0) 0.0 else min(abs(z0), abs(z1))
        return max(dx, dz)
    }

    @Test fun everythingIsOutsideTheStreet() {
        assertTrue(pieces.isNotEmpty())
        for (p in pieces) assertTrue("$p reaches into the street", p.minChebyshev() >= STREET_FAR - 1e-9)
    }

    @Test fun tallPiecesAreBeyondEverySightLine() {
        for (p in pieces) if (p.y1 > STREET_LOW_MAX) assertTrue("$p", p.minManhattan() > STREET_TALL_CLEAR)
    }

    @Test fun onlyShownInTheSeats() {
        for (p in pieces) assertTrue("$p", p.far)
    }

    @Test fun skyRisesFarEnoughToFillTheWindows() {
        // Seen from the junction, every wall reaches at least 40 degrees up, even at its far corners.
        val walls = pieces.filter { it.part == StreetPart.SKY }
        assertTrue(walls.size >= 4)
        for (w in walls) {
            val near = max(if (w.x0 <= 0 && w.x1 >= 0) 0.0 else min(abs(w.x0), abs(w.x1)), if (w.z0 <= 0 && w.z1 >= 0) 0.0 else min(abs(w.z0), abs(w.z1)))
            val corner = near * kotlin.math.sqrt(2.0)
            assertTrue("$w", w.y1 >= kotlin.math.tan(Math.toRadians(40.0)) * corner)
        }
    }
}
