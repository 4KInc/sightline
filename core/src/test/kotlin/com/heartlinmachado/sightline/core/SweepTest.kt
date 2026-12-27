package com.heartlinmachado.sightline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SweepTest {
    @Test fun noSweepWhenEverySpeedWasStated() {
        assertNull(sweepVerdicts(Scenario(), guessCar = false, guessOther = false))
    }

    @Test fun bothGuessedGivesNineCombinationsIncludingTheReplayed() {
        val sc = Scenario()
        val s = sweepVerdicts(sc, guessCar = true, guessOther = true)!!
        assertEquals(9, s.total)
        assertEquals(s.total, s.counts.values.sum())
        // The replayed combination is one of them, and the replay itself is unchanged.
        assertEquals(buildReplay(sc)!!.verdict().kind, s.replayed)
        assertTrue(s.counts.getValue(s.replayed) >= 1)
        assertEquals(36.0, sc.yourSpeedKmh, 0.0)
    }

    @Test fun oneGuessGivesThree() {
        assertEquals(3, sweepVerdicts(Scenario(), guessCar = false, guessOther = true)!!.total)
        assertEquals(3, sweepVerdicts(Scenario(), guessCar = true, guessOther = false)!!.total)
    }

    @Test fun aStoppedCarSweepsItsPullAwayNotItsSpeed() {
        val sc = Scenario(carStop = CarStop.STOPPED, yourSpeedKmh = 36.0)
        val s = sweepVerdicts(sc, guessCar = true, guessOther = false)!!
        assertEquals(listOf(0.75, 1.0, 1.25).map { it * DEFAULT_SETOFF_ACCEL }, s.carValues)
    }

    @Test fun thePillarCaseDependsOnTheSpeeds() {
        // At 36 and 15 km/h the pillar hides the cyclist; a quarter faster or slower moves the bearing off it.
        val s = sweepVerdicts(Scenario(), guessCar = true, guessOther = true)!!
        assertEquals(VerdictKind.HIDDEN_BY_CAR, s.replayed)
        assertTrue(s.counts.getValue(VerdictKind.HIDDEN_BY_CAR) in 1..9)
        assertEquals(s.counts.size > 1, s.changes)
    }
}
