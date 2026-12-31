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

    @Test fun noSkyWallsAnyMore() {
        // The sky is a textured dome drawn by the app now; core only lays out the grass ring.
        assertTrue(pieces.all { it.part == StreetPart.GRASS })
    }

    @Test fun skyDomeIsFarBeyondEverySightLine() {
        // Everything the maths looks at is within STREET_TALL_CLEAR; the dome stands well beyond it.
        assertTrue(SKY_DOME_RADIUS > STREET_TALL_CLEAR)
        assertTrue(SKY_DOME_RADIUS > STREET_FAR)
    }

    @Test fun grassReachesPastTheDomeSoNoGapShowsAtTheHorizon() {
        // The grass square runs out to SKY_AT on every side, so it covers the ground inside the dome.
        assertTrue(SKY_DOME_RADIUS < SKY_AT)
        for (p in pieces) assertTrue("$p", maxOf(abs(p.x0), abs(p.x1), abs(p.z0), abs(p.z1)) >= SKY_AT - 1e-9)
    }
}
