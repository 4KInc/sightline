package com.heartlinmachado.sightline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LeanTest {
    private val sc = Scenario()
    private val replay = buildReplay(sc)!!

    @Test fun theHiddenMomentIsInsideTheLongestHiddenStretch() {
        val i = replay.hiddenMomentIndex()
        assertNotNull(i)
        assertTrue(replay.frames[i!!].driverSees < Replay.HIDDEN_BELOW)
    }

    @Test fun noHiddenMomentWhenTheyWereAlwaysInView() {
        val seen = replay.copy(frames = replay.frames.map { it.copy(driverSees = 1.0) })
        assertNull(seen.hiddenMomentIndex())
    }

    @Test fun aSmallLeanWouldHaveShownTheCyclist() {
        val f = replay.frames[replay.hiddenMomentIndex()!!]
        val hint = leanToSee(sc, f)
        assertNotNull("no lean within 40 cm helps", hint)
        println("lean hint at t=${f.t}: $hint")
        assertTrue(hint!!.cm in 1..40)
        val seat = f.car.toLocal(f.driverEye)
        fun seesAt(cm: Int) = driverSeesFrom(sc, f.car, f.other,
            f.car.toWorld(seat + hint.direction.local * (cm / 100.0)))
        assertTrue(seesAt(hint.cm) >= Replay.HIDDEN_BELOW)
        // No smaller lean in any direction does it.
        for (cm in 1 until hint.cm) for (d in LeanDirection.entries) {
            val eye = f.car.toWorld(seat + d.local * (cm / 100.0))
            assertTrue(driverSeesFrom(sc, f.car, f.other, eye) < Replay.HIDDEN_BELOW)
        }
    }

    @Test fun noLeanNeededWhenAlreadyVisible() {
        val f = replay.frames.first { it.driverSees >= Replay.HIDDEN_BELOW }
        assertEquals(0, leanToSee(sc, f)!!.cm)
    }
}
