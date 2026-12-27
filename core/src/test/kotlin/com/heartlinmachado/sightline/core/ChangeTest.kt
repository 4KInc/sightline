package com.heartlinmachado.sightline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangeTest {
    private val sc = Scenario()
    private val told = buildReplay(sc)!!
    private val hint = leanToSee(sc, told.frames[told.hiddenMomentIndex()!!])

    @Test fun asToldMatchesTheOrdinaryReplay() {
        assertEquals(told.frames.size, replayWith(sc, Change.AS_TOLD, hint)!!.frames.size)
        assertEquals(0.0, told.outcome().carShortByM, 1e-9)
    }

    @Test fun printOutcomes() {
        for (c in Change.entries) println("$c ${replayWith(sc, c, hint)?.outcome()}")
    }

    @Test fun leaningTheWholeWayHidesThemForLess() {
        val lean = replayWith(sc, Change.LEAN, hint)!!.outcome()
        assertTrue(lean.secondsHidden < told.outcome().secondsHidden)
    }

    @Test fun waitingASecondLeavesTheCarShortOfTheCrossing() {
        val w = replayWith(sc, Change.WAIT, hint, waitSeconds = 1.0)!!
        assertEquals(10.0, w.outcome().carShortByM, 1e-6) // 36 km/h for one second
        // At the end the car really is that far back from the crossing point.
        val gap = (w.conflict.point - w.frames.last().car.position).length
        val toldGap = (told.conflict.point - told.frames.last().car.position).length
        assertEquals(10.0, gap - toldGap, 0.3)
    }

    @Test fun inViewForCountsFromTheLastTimeTheyCameIntoView() {
        val o = told.outcome()
        assertNotNull(o.inViewFor)
        val meet = told.frames.last().t + told.stopShortBy
        val f = told.frames.last { it.driverSees < Replay.HIDDEN_BELOW }
        assertEquals(meet - (f.t + told.dt), o.inViewFor!!, 1e-6)
    }
}
